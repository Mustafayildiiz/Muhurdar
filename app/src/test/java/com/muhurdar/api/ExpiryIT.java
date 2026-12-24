package com.muhurdar.api;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;

import com.muhurdar.job.ExpiryJob;
import com.muhurdar.support.ChangeFixture;
import com.muhurdar.support.HttpTestClient;
import com.muhurdar.support.MutableClock;
import java.net.http.HttpResponse;
import java.time.Duration;
import java.time.Instant;
import java.util.List;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.boot.test.web.server.LocalServerPort;
import org.springframework.boot.testcontainers.service.connection.ServiceConnection;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Import;
import org.springframework.context.annotation.Primary;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.context.ActiveProfiles;
import org.testcontainers.junit.jupiter.Container;
import org.testcontainers.junit.jupiter.Testcontainers;
import org.testcontainers.postgresql.PostgreSQLContainer;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;

/** Expired permissions and delegations: unusable at once, recorded by the hourly job (R10). */
@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT)
@ActiveProfiles("test")
@Import(ExpiryIT.ClockTestConfig.class)
@Testcontainers
class ExpiryIT {

  @Container @ServiceConnection
  static final PostgreSQLContainer POSTGRES = new PostgreSQLContainer("postgres:17-alpine");

  private static final JsonMapper JSON = JsonMapper.builder().build();
  private static final String PASSWORD = HttpTestClient.SEED_PASSWORD;

  @LocalServerPort private int port;

  @Autowired private JdbcTemplate jdbcTemplate;
  @Autowired private MutableClock clock;
  @Autowired private ExpiryJob job;

  private HttpTestClient client;

  @BeforeEach
  void resetData() throws Exception {
    client = new HttpTestClient(port);
    assertEquals(204, client.api("POST", "/api/test/reset", null, null).statusCode());
  }

  @Test
  @Tag("R10")
  void expiredPermissionIsUnusableBeforeTheJobHasRun() throws Exception {
    assertEquals(1, activePermissions("emp1").size());
    Long held =
        jdbcTemplate.queryForObject(
            "SELECT up.id FROM user_permissions up JOIN permissions p ON p.id = up.permission_id"
                + " WHERE p.code = 'ERP.INVOICE_CREATE'",
            Long.class);

    clock.advance(Duration.ofDays(61));

    assertEquals(0, activePermissions("emp1").size());
    HttpResponse<String> revoked =
        client.postJson(
            "/api/access-revocations",
            "emp1",
            PASSWORD,
            "{\"userPermissionId\": " + held + ", \"reason\": \"Görev değişti\"}");
    assertEquals(409, revoked.statusCode(), revoked.body());
    assertEquals("PERMISSION_ALREADY_REVOKED", codeOf(revoked));
    assertNull(
        jdbcTemplate.queryForObject(
            "SELECT expired_at FROM user_permissions WHERE id = ?", Object.class, held));
  }

  @Test
  @Tag("R10")
  void expiredDelegationIsUnusableBeforeTheJobHasRun() throws Exception {
    // mgr2 stands in for mgr1, the manager of emp1.
    Long inTime = submitted();
    Long tooLate = submitted();
    HttpResponse<String> approved = approve(inTime, "mgr2");
    assertEquals(200, approved.statusCode(), approved.body());

    clock.advance(Duration.ofDays(31));

    HttpResponse<String> refused = approve(tooLate, "mgr2");
    // Without the delegation the record is none of the business of mgr2 any more.
    assertEquals(404, refused.statusCode(), refused.body());
    assertEquals(200, approve(tooLate, "mgr1").statusCode());
  }

  @Test
  @Tag("R7")
  @Tag("R10")
  void jobRecordsEveryExpiryOnce() {
    job.run();
    // In the seed data a permission of emp1 and an earlier delegation are over already.
    assertEquals(List.of("PERMISSION_EXPIRED", "DELEGATION_EXPIRED"), events());

    clock.advance(Duration.ofDays(31));
    job.run();
    // The permission of emp2 and the delegation of mgr1; emp1 has one that is valid for 60 days.
    assertEquals(
        List.of(
            "PERMISSION_EXPIRED", "DELEGATION_EXPIRED", "PERMISSION_EXPIRED", "DELEGATION_EXPIRED"),
        events());

    clock.advance(Duration.ofHours(1));
    job.run();
    assertEquals(4, events().size());
    assertEquals(
        4,
        jdbcTemplate.queryForObject(
            "SELECT count(*) FROM audit_logs WHERE actor_id IS NULL"
                + " AND (new_value ->> 'system')::boolean",
            Integer.class));
  }

  @Test
  @Tag("R7")
  void whatWasEndedEarlyDoesNotExpire() throws Exception {
    job.run();
    int before = events().size();
    Long delegation =
        jdbcTemplate.queryForObject(
            "SELECT id FROM delegations WHERE closed_at IS NULL", Long.class);
    clock.advance(Duration.ofMinutes(1));
    HttpResponse<String> ended =
        client.api("DELETE", "/api/delegations/" + delegation, "mgr1", PASSWORD);
    assertEquals(204, ended.statusCode(), ended.body());
    jdbcTemplate.update("UPDATE user_permissions SET revoked_at = created_at");

    clock.advance(Duration.ofDays(91));
    job.run();

    assertEquals(List.of("DELEGATION_ENDED"), events().subList(before, events().size()));
  }

  private Long submitted() throws Exception {
    Long id =
        new ChangeFixture(jdbcTemplate)
            .completeSystemChange("emp1", "Müşteri Yönetimi (CRM)", "LOW");
    assertEquals(200, act(id, "submit", "emp1").statusCode());
    return id;
  }

  private HttpResponse<String> approve(Long id, String user) throws Exception {
    return act(id, "approve", user);
  }

  private HttpResponse<String> act(Long id, String action, String user) throws Exception {
    Long version =
        jdbcTemplate.queryForObject("SELECT version FROM changes WHERE id = ?", Long.class, id);
    return client.postJson(
        "/api/changes/" + id + "/" + action, user, PASSWORD, "{\"version\": " + version + "}");
  }

  private JsonNode activePermissions(String user) throws Exception {
    Long id =
        jdbcTemplate.queryForObject("SELECT id FROM users WHERE username = ?", Long.class, user);
    return JSON.readTree(
        client.api("GET", "/api/users/" + id + "/permissions?active=true", user, PASSWORD).body());
  }

  private static String codeOf(HttpResponse<String> response) {
    return JSON.readTree(response.body()).get("code").asString();
  }

  private List<String> events() {
    return jdbcTemplate.queryForList("SELECT action FROM audit_logs ORDER BY id", String.class);
  }

  @TestConfiguration
  static class ClockTestConfig {

    @Bean
    @Primary
    MutableClock mutableClock() {
      return new MutableClock(Instant.parse("2026-12-22T09:00:00Z"));
    }
  }
}
