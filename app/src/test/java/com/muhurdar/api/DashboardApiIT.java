package com.muhurdar.api;

import static org.junit.jupiter.api.Assertions.assertAll;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.muhurdar.model.ChangeStatus;
import com.muhurdar.support.ChangeFixture;
import com.muhurdar.support.HttpTestClient;
import java.net.http.HttpResponse;
import java.time.Instant;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.TreeSet;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.web.server.LocalServerPort;
import org.springframework.boot.testcontainers.service.connection.ServiceConnection;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.context.ActiveProfiles;
import org.testcontainers.junit.jupiter.Container;
import org.testcontainers.junit.jupiter.Testcontainers;
import org.testcontainers.postgresql.PostgreSQLContainer;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;

/** In the seed mgr2 stands in for mgr1, and a permission of emp2 ends within a week. */
@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT)
@ActiveProfiles("test")
@Testcontainers
class DashboardApiIT {

  @Container @ServiceConnection
  static final PostgreSQLContainer POSTGRES = new PostgreSQLContainer("postgres:17-alpine");

  private static final JsonMapper JSON = JsonMapper.builder().build();
  private static final String PASSWORD = HttpTestClient.SEED_PASSWORD;
  private static final String CRM = "Müşteri Yönetimi (CRM)";
  private static final String HR = "İnsan Kaynakları (İK)";
  private static final int MAX_ROWS = 5;

  @LocalServerPort private int port;

  @Autowired private JdbcTemplate jdbcTemplate;

  private HttpTestClient client;
  private ChangeFixture fixture;

  @BeforeEach
  void resetData() throws Exception {
    client = new HttpTestClient(port);
    assertEquals(204, client.api("POST", "/api/test/reset", null, null).statusCode());
    fixture = new ChangeFixture(jdbcTemplate);
  }

  @ParameterizedTest
  @ValueSource(strings = {"emp1", "emp2", "mgr1", "mgr2", "owner1", "sec1", "auditor1"})
  void numbersAreTheOnesOfTheLists(String user) throws Exception {
    createRecords();

    JsonNode dashboard = dashboard(user);

    for (ChangeStatus status : ChangeStatus.values()) {
      assertEquals(
          total("/api/changes?status=" + status, user),
          dashboard.get("byStatus").get(status.name()).asLong(),
          status.name());
    }
    if (dashboard.has("pendingApprovals")) {
      JsonNode inbox = get("/api/approvals/pending?size=" + MAX_ROWS, user);
      assertEquals(inbox, dashboard.get("pendingApprovals"));
      assertEquals(
          get("/api/delegations?scope=received&status=active", user), dashboard.get("proxies"));
    }
    if (dashboard.has("openRecords")) {
      long open = 0;
      for (ChangeStatus status : ChangeStatus.values()) {
        if (status != ChangeStatus.CLOSED && status != ChangeStatus.CANCELLED) {
          open += total("/api/changes?mine=true&status=" + status, user);
        }
      }
      assertEquals(open, dashboard.get("openRecords").get("totalElements").asLong());
      assertEquals(Math.min(open, MAX_ROWS), dashboard.get("openRecords").get("content").size());
    }
    if (dashboard.has("expiringPermissions")) {
      long id = get("/api/users/me", user).get("id").asLong();
      List<JsonNode> soon =
          get("/api/users/" + id + "/permissions?active=true", user)
              .valueStream()
              .filter(held -> held.get("expiresSoon").asBoolean())
              .toList();
      assertEquals(soon, dashboard.get("expiringPermissions").valueStream().toList());
    }
  }

  @ParameterizedTest
  @CsvSource({
    "emp1, openRecords expiringPermissions byStatus",
    "mgr1, pendingApprovals proxies openRecords expiringPermissions byStatus",
    "owner1, pendingApprovals proxies openRecords expiringPermissions byStatus",
    "sec1, pendingApprovals proxies openRecords expiringPermissions byStatus",
    "auditor1, byStatus outcomeCounts recentAudit",
    "admin1, expiringPermissions"
  })
  void everyRoleGetsItsSectionsOnly(String user, String sections) throws Exception {
    assertEquals(
        new TreeSet<>(Set.of(sections.split(" "))), new TreeSet<>(dashboard(user).propertyNames()));
  }

  @Test
  void userWithSeveralRolesGetsTheSectionsOfAll() throws Exception {
    jdbcTemplate.update(
        "INSERT INTO user_roles (user_id, role_id) SELECT u.id, r.id FROM users u, roles r"
            + " WHERE u.username = 'auditor1' AND r.name = 'EMPLOYEE'");

    JsonNode dashboard = dashboard("auditor1");

    assertTrue(dashboard.has("openRecords"));
    assertTrue(dashboard.has("recentAudit"));
    assertFalse(dashboard.has("pendingApprovals"));
  }

  @Test
  void recordsOfOthersAreNeitherShownNorCounted() throws Exception {
    fixture.systemChange("emp2", HR);

    JsonNode stranger = dashboard("emp1");
    JsonNode requester = dashboard("emp2");
    JsonNode manager = dashboard("mgr2");

    assertAll(
        () -> assertEquals(0, stranger.get("byStatus").get("DRAFT").asLong()),
        () -> assertEquals(0, stranger.get("openRecords").get("totalElements").asLong()),
        () -> assertEquals(1, requester.get("byStatus").get("DRAFT").asLong()),
        () -> assertEquals(1, requester.get("openRecords").get("totalElements").asLong()),
        // The manager sees the record, but it is not a record of the manager.
        () -> assertEquals(1, manager.get("byStatus").get("DRAFT").asLong()),
        () -> assertEquals(0, manager.get("openRecords").get("totalElements").asLong()));
  }

  @Test
  void approvalsAsADelegateAreIncluded() throws Exception {
    Long id = submitted("emp1");

    JsonNode pending = dashboard("mgr2").get("pendingApprovals");

    assertEquals(1, pending.get("totalElements").asLong());
    JsonNode only = pending.get("content").get(0);
    assertEquals(id, only.get("change").get("id").asLong());
    assertEquals("mgr1", only.get("asDelegateFor").get("username").asString());
    assertEquals(0, dashboard("owner1").get("pendingApprovals").get("totalElements").asLong());
  }

  /** A result counts from when it was recorded, not from when its record was last touched. */
  @Test
  void outcomesOfTheLastNinetyDaysAreCounted() throws Exception {
    Instant now = Instant.now();
    withResult("SUCCESS", now.minusSeconds(60));
    withResult("SUCCESS", now.minusSeconds(89 * 86_400L));
    withResult("FAILED_ROLLED_BACK", now.minusSeconds(86_400));
    withResult("PARTIAL", now.minusSeconds(91 * 86_400L));

    JsonNode counts = dashboard("auditor1").get("outcomeCounts");

    Map<String, Long> expected = Map.of("SUCCESS", 2L, "FAILED_ROLLED_BACK", 1L, "PARTIAL", 0L);
    assertEquals(3, counts.size());
    expected.forEach(
        (outcome, records) -> assertEquals(records, counts.get(outcome).asLong(), outcome));
  }

  @Test
  void latestAuditEventsAreTheFirstOnesOfTheAuditLog() throws Exception {
    createRecords();

    JsonNode latest = dashboard("auditor1").get("recentAudit");

    assertEquals(MAX_ROWS, latest.size());
    List<Long> ids = latest.valueStream().map(event -> event.get("id").asLong()).toList();
    assertEquals(
        jdbcTemplate.queryForList(
            "SELECT id FROM audit_logs ORDER BY created_at DESC, id DESC LIMIT 5", Long.class),
        ids);
  }

  @Test
  void signInIsRequired() throws Exception {
    assertEquals(401, client.api("GET", "/api/dashboard", null, null).statusCode());
  }

  /** More records than a section shows, in every status and for several people. */
  private void createRecords() throws Exception {
    for (ChangeStatus status : ChangeStatus.values()) {
      fixture.systemChange("emp1", CRM, "Bakım", status.name(), "LOW", Instant.now());
    }
    for (int i = 0; i < MAX_ROWS + 1; i++) {
      submitted("emp1");
    }
    fixture.systemChange("emp2", HR);
    fixture.systemChange("mgr1", HR);
    fixture.systemChange("sec2", CRM);
    submitted("emp2");
  }

  private Long submitted(String requester) throws Exception {
    Long id = fixture.completeSystemChange(requester, CRM, "LOW");
    HttpResponse<String> response =
        client.postJson("/api/changes/" + id + "/submit", requester, PASSWORD, "{\"version\": 0}");
    assertEquals(200, response.statusCode(), response.body());
    return id;
  }

  /** A closed record that was last updated now, whenever its result was recorded. */
  private void withResult(String outcome, Instant recorded) {
    Long id = fixture.systemChange("emp1", CRM, "Bakım", "CLOSED", "LOW", Instant.now());
    jdbcTemplate.update("UPDATE changes SET outcome = ? WHERE id = ?", outcome, id);
    jdbcTemplate.update(
        "INSERT INTO audit_logs (action, entity_type, entity_id, created_at)"
            + " VALUES ('RESULT_RECORDED', 'CHANGE', ?, ?::timestamptz)",
        id,
        recorded.toString());
  }

  private JsonNode dashboard(String user) throws Exception {
    return get("/api/dashboard", user);
  }

  private long total(String path, String user) throws Exception {
    return get(path, user).get("totalElements").asLong();
  }

  private JsonNode get(String path, String user) throws Exception {
    HttpResponse<String> response = client.api("GET", path, user, PASSWORD);
    assertEquals(200, response.statusCode(), path + ": " + response.body());
    return JSON.readTree(response.body());
  }
}
