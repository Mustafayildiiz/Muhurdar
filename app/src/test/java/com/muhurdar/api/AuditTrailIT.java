package com.muhurdar.api;

import static org.junit.jupiter.api.Assertions.assertAll;
import static org.junit.jupiter.api.Assertions.assertEquals;

import com.muhurdar.support.ChangeFixture;
import com.muhurdar.support.HttpTestClient;
import java.net.http.HttpResponse;
import java.util.List;
import java.util.stream.Collectors;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.web.server.LocalServerPort;
import org.springframework.boot.testcontainers.service.connection.ServiceConnection;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.context.ActiveProfiles;
import org.testcontainers.junit.jupiter.Container;
import org.testcontainers.junit.jupiter.Testcontainers;
import org.testcontainers.postgresql.PostgreSQLContainer;
import tools.jackson.databind.json.JsonMapper;

/** The other side of R7: what has not happened is not in the audit log either. */
@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT)
@ActiveProfiles("test")
@Testcontainers
class AuditTrailIT {

  @Container @ServiceConnection
  static final PostgreSQLContainer POSTGRES = new PostgreSQLContainer("postgres:17-alpine");

  private static final JsonMapper JSON = JsonMapper.builder().build();
  private static final String PASSWORD = HttpTestClient.SEED_PASSWORD;
  private static final String CRM = "Müşteri Yönetimi (CRM)";

  /** Everything whose changes must be audited. */
  private static final List<String> AUDITED_TABLES =
      List.of(
          "changes",
          "approval_steps",
          "user_permissions",
          "delegations",
          "users",
          "user_roles",
          "target_systems",
          "permissions",
          "sod_rules");

  @LocalServerPort private int port;

  @Autowired private JdbcTemplate jdbcTemplate;

  private HttpTestClient client;
  private ChangeFixture fixture;

  @BeforeEach
  void resetData() throws Exception {
    client = new HttpTestClient(port);
    fixture = new ChangeFixture(jdbcTemplate);
    assertEquals(204, client.api("POST", "/api/test/reset", null, null).statusCode());
  }

  @Test
  @Tag("R7")
  void refusedActsOnARecordChangeNothingAndLeaveNoEvent() throws Exception {
    Long incomplete = fixture.systemChange("emp1", CRM);
    Long pending = fixture.completeSystemChange("emp1", CRM, "MEDIUM");
    assertEquals(200, act(pending, "submit", "emp1", "").statusCode());
    Long running = fixture.completeSystemChange("emp1", CRM, "LOW");
    for (String step : List.of("submit emp1", "approve mgr1", "approve owner1", "start emp1")) {
      String[] act = step.split(" ");
      assertEquals(200, act(running, act[0], act[1], "").statusCode(), step);
    }
    String before = state();

    assertAll(
        () -> refused(422, "BACKOUT_PLAN_REQUIRED", act(incomplete, "submit", "emp1", "")),
        () -> refused(403, "SELF_APPROVAL_FORBIDDEN", act(pending, "approve", "emp1", "")),
        () -> refused(409, "NOT_YOUR_TURN", act(pending, "approve", "owner1", "")),
        () -> refused(422, "REJECT_COMMENT_REQUIRED", act(pending, "reject", "mgr1", "")),
        () ->
            refused(
                422,
                "RISK_DOWNGRADE_FORBIDDEN",
                act(pending, "raise-risk", "mgr1", ", \"riskLevel\": \"LOW\"")),
        () -> refused(409, "APPROVALS_INCOMPLETE", act(pending, "start", "emp1", "")),
        () -> refused(409, "CONCURRENT_MODIFICATION", stale(pending)),
        () -> refused(422, "OUTCOME_REQUIRED", act(running, "close", "emp1", "")),
        () -> refused(409, "INVALID_STATE_TRANSITION", act(running, "cancel", "emp1", "")));
    assertEquals(before, state());
  }

  @Test
  @Tag("R7")
  void refusedChangesOfAccessChangeNothingAndLeaveNoEvent() throws Exception {
    Long held =
        jdbcTemplate.queryForObject(
            "SELECT p.id FROM user_permissions p JOIN users u ON u.id = p.user_id"
                + " WHERE u.username = 'emp2' ORDER BY p.id LIMIT 1",
            Long.class);
    Long admin = idOf("admin1");
    String revocation = "{\"userPermissionId\": " + held + ", \"reason\": \"Gerek yok\"}";
    String approver = "{\"roles\": [\"ADMIN\", \"MANAGER\"]}";
    String system = "{\"name\": \"Yeni\", \"ownerId\": " + admin + ", \"riskLevel\": \"LOW\"}";
    String before = state();

    assertAll(
        () -> refused(403, "REVOKE_FORBIDDEN", post("/api/access-revocations", "emp1", revocation)),
        () ->
            refused(
                422,
                "ADMIN_SELF_APPROVER_ROLE",
                post("/api/users/" + admin + "/roles", "admin1", approver)),
        () ->
            refused(403, "ACCESS_DENIED", post("/api/users/" + admin + "/roles", "sec1", approver)),
        () -> refused(400, "VALIDATION_FAILED", post("/api/systems", "admin1", system)),
        () -> refused(403, "ACCESS_DENIED", post("/api/systems", "sec1", system)));
    assertEquals(before, state());
  }

  /** Content of the audited tables and the number of events. */
  private String state() {
    return AUDITED_TABLES.stream()
            .map(
                table ->
                    table
                        + " "
                        + jdbcTemplate.queryForObject(
                            "SELECT md5(coalesce(string_agg(t::text, '|' ORDER BY t::text), ''))"
                                + " FROM "
                                + table
                                + " t",
                            String.class))
            .collect(Collectors.joining("\n"))
        + "\nevents "
        + jdbcTemplate.queryForObject("SELECT count(*) FROM audit_logs", Long.class);
  }

  private static void refused(int status, String code, HttpResponse<String> response) {
    assertEquals(status, response.statusCode(), response.body());
    assertEquals(code, JSON.readTree(response.body()).get("code").asString());
  }

  private HttpResponse<String> act(Long id, String action, String user, String more)
      throws Exception {
    Long version =
        jdbcTemplate.queryForObject("SELECT version FROM changes WHERE id = ?", Long.class, id);
    return post("/api/changes/" + id + "/" + action, user, "{\"version\": " + version + more + "}");
  }

  /** Decides on the version before the submission. */
  private HttpResponse<String> stale(Long id) throws Exception {
    return post("/api/changes/" + id + "/approve", "mgr1", "{\"version\": 0}");
  }

  private HttpResponse<String> post(String path, String user, String body) throws Exception {
    return client.postJson(path, user, PASSWORD, body);
  }

  private Long idOf(String username) {
    return jdbcTemplate.queryForObject(
        "SELECT id FROM users WHERE username = ?", Long.class, username);
  }
}
