package com.muhurdar.api;

import static org.junit.jupiter.api.Assertions.assertAll;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.muhurdar.support.HttpTestClient;
import com.muhurdar.support.RowLock;
import java.net.http.HttpResponse;
import java.time.LocalDate;
import java.time.OffsetDateTime;
import java.time.ZoneId;
import java.util.List;
import java.util.concurrent.Callable;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.stream.StreamSupport;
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
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;
import tools.jackson.databind.node.ObjectNode;

/** Requesting and granting permissions through the REST API, with the people of docs/14. */
@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT)
@ActiveProfiles("test")
@Testcontainers
class AccessRequestApiIT {

  @Container @ServiceConnection
  static final PostgreSQLContainer POSTGRES = new PostgreSQLContainer("postgres:17-alpine");

  private static final JsonMapper JSON = JsonMapper.builder().build();
  private static final String PASSWORD = HttpTestClient.SEED_PASSWORD;

  private final LocalDate today = LocalDate.now(ZoneId.of("Europe/Istanbul"));

  @LocalServerPort private int port;

  @Autowired private JdbcTemplate jdbcTemplate;

  private HttpTestClient client;

  @BeforeEach
  void resetData() throws Exception {
    client = new HttpTestClient(port);
    assertEquals(204, client.api("POST", "/api/test/reset", null, null).statusCode());
  }

  @Test
  @Tag("R3")
  @Tag("R7")
  @Tag("R8")
  @Tag("R10")
  void lastApprovalGrantsThePermissionAndClosesTheRecord() throws Exception {
    HttpResponse<String> created =
        client.postJson(
            "/api/access-requests",
            "emp1",
            PASSWORD,
            body("emp1", "ERP.REPORT_VIEW", 10, "LOW").toString());
    assertEquals(201, created.statusCode(), created.body());
    JsonNode draft = JSON.readTree(created.body());
    Long id = draft.get("id").asLong();
    assertAll(
        () ->
            assertEquals(
                "/api/changes/" + id, created.headers().firstValue("Location").orElseThrow()),
        () -> assertEquals("ACR-" + id, draft.get("displayNo").asString()),
        () -> assertEquals("ACCESS_REQUEST", draft.get("type").asString()),
        () -> assertEquals("DRAFT", draft.get("status").asString()),
        () -> assertEquals("LOW", draft.get("riskFloor").asString()),
        () -> assertEquals("Ay sonu", draft.get("accessRequest").get("reason").asString()),
        () ->
            assertEquals(
                "[\"EDIT\",\"SUBMIT\",\"CANCEL\"]", draft.get("allowedActions").toString()));

    ok(act(id, "submit", "emp1"));
    assertEquals("PENDING_APPROVAL", ok(act(id, "approve", "mgr1")).get("status").asString());
    assertEquals(0, grantsOf(id));

    JsonNode closed = ok(act(id, "approve", "owner1"));

    assertAll(
        () -> assertEquals("CLOSED", closed.get("status").asString()),
        () -> assertEquals("SUCCESS", closed.get("outcome").asString()),
        () ->
            assertEquals(
                "ERP.REPORT_VIEW yetkisi otomatik olarak tanımlandı.",
                closed.get("resultNote").asString()),
        () -> assertEquals("[\"REVOKE_PERMISSION\"]", closed.get("allowedActions").toString()),
        () ->
            assertEquals(
                List.of(
                    "CHANGE_CREATED",
                    "CHANGE_SUBMITTED",
                    "STEP_APPROVED",
                    "STEP_APPROVED",
                    "CHANGE_APPROVED",
                    "PERMISSION_GRANTED",
                    "RESULT_RECORDED",
                    "CHANGE_CLOSED"),
                jdbcTemplate.queryForList(
                    "SELECT action FROM audit_logs ORDER BY id", String.class)),
        () ->
            assertEquals(
                List.of("PERMISSION_GRANTED", "RESULT_RECORDED", "CHANGE_CLOSED"),
                jdbcTemplate.queryForList(
                    "SELECT action FROM audit_logs WHERE actor_id IS NULL ORDER BY id",
                    String.class),
                "done by the application"));

    JsonNode permission = permissionGrantedBy(id, "emp1");
    OffsetDateTime end = OffsetDateTime.parse(permission.get("validUntil").asString());
    assertAll(
        () -> assertEquals("ERP.REPORT_VIEW", permission.at("/permission/code").asString()),
        () -> assertEquals(today.plusDays(11), end.toLocalDate(), "the last day counts in full"),
        () -> assertTrue(end.toString().contains("T00:00")),
        () -> assertTrue(permission.get("revokedAt").isNull()),
        () -> assertFalse(permission.get("expiresSoon").asBoolean()));
  }

  @Test
  @Tag("R8")
  void conflictingPermissionIsNotSubmitted() throws Exception {
    // emp1 enters the invoices.
    Long id = draft("emp1", "emp1", "ERP.PAYMENT_APPROVE", 30, "HIGH");

    assertRejected(409, "SOD_CONFLICT", act(id, "submit", "emp1"));

    assertEquals("DRAFT", ok(get("/api/changes/" + id, "emp1")).get("status").asString());
    assertEquals(0, count("SELECT count(*) FROM approval_steps"));
    assertEquals(0, count("SELECT count(*) FROM change_revisions"));
    assertRejected(409, "SOD_CONFLICT", act(id, "submit", "emp1"));
  }

  @Test
  @Tag("R8")
  @Tag("R10")
  void endedPermissionConflictsWithNothing() throws Exception {
    Long afterExpiry = draft("emp1", "emp1", "ERP.PAYMENT_APPROVE", 30, "HIGH");
    Long afterRevocation = draft("emp1", "emp1", "ERP.PAYMENT_APPROVE", 20, "HIGH");

    jdbcTemplate.update("UPDATE user_permissions SET valid_until = NOW() - INTERVAL '1 second'");
    ok(act(afterExpiry, "submit", "emp1"));

    jdbcTemplate.update(
        "UPDATE user_permissions SET valid_until = NOW() + INTERVAL '9 days', revoked_at = NOW()");
    ok(act(afterRevocation, "submit", "emp1"));
  }

  @Test
  @Tag("R7")
  @Tag("R8")
  void conflictThatArisesDuringTheApprovalEndsWithoutThePermission() throws Exception {
    Long vendors = submitted("emp2", "emp2", "ERP.VENDOR_MANAGE", 30);
    Long payments = submitted("emp2", "emp2", "ERP.PAYMENT_APPROVE", 30);
    approveUpToTheLastStep(vendors, "mgr2");
    approveUpToTheLastStep(payments, "mgr2");
    assertEquals("SUCCESS", approveLastStep(vendors).get("outcome").asString());

    JsonNode failed = approveLastStep(payments);

    assertAll(
        () -> assertEquals("CLOSED", failed.get("status").asString()),
        () -> assertEquals("FAILED_ROLLED_BACK", failed.get("outcome").asString()),
        () ->
            assertTrue(
                failed.get("resultNote").asString().contains("görevler ayrılığı çakışması"),
                failed.get("resultNote").asString()),
        () -> assertEquals(1, grantsOf(vendors)),
        () -> assertEquals(0, grantsOf(payments)),
        () ->
            assertEquals(
                List.of("PERMISSION_GRANT_FAILED", "RESULT_RECORDED", "CHANGE_CLOSED"),
                jdbcTemplate.queryForList(
                    "SELECT action FROM (SELECT id, action FROM audit_logs"
                        + " ORDER BY id DESC LIMIT 3) AS latest ORDER BY id",
                    String.class)),
        () ->
            assertEquals(
                "ERP.VENDOR_MANAGE",
                jdbcTemplate.queryForObject(
                    "SELECT p.code FROM audit_logs a JOIN permissions p"
                        + " ON p.id = (a.new_value ->> 'conflictingPermissionId')::bigint"
                        + " WHERE a.action = 'PERMISSION_GRANT_FAILED'",
                    String.class)));
  }

  @Test
  @Tag("R7")
  void userDeactivatedDuringTheApprovalGetsNothing() throws Exception {
    Long id = submitted("emp1", "emp2", "ERP.REPORT_VIEW", 30);
    ok(act(id, "approve", approverOf(id, 1)));
    ok(client.patchJson("/api/users/" + idOf("emp2"), "admin1", PASSWORD, "{\"active\": false}"));

    JsonNode failed = ok(act(id, "approve", approverOf(id, 2)));

    assertEquals("CLOSED", failed.get("status").asString());
    assertEquals("FAILED_ROLLED_BACK", failed.get("outcome").asString());
    assertTrue(failed.get("resultNote").asString().contains("pasife alındı"));
    assertEquals(0, grantsOf(id));
    assertEquals(
        1, count("SELECT count(*) FROM audit_logs WHERE action = 'PERMISSION_GRANT_FAILED'"));
  }

  @Test
  @Tag("R8")
  void onlyOneOfTwoParallelGrantsThatExcludeEachOtherWins() throws Exception {
    Long targetUser =
        jdbcTemplate.queryForObject("SELECT id FROM users WHERE username = 'emp2'", Long.class);
    for (int round = 0; round < 3; round++) {
      jdbcTemplate.update("DELETE FROM user_permissions");
      Long vendors = submitted("emp2", "emp2", "ERP.VENDOR_MANAGE", 30);
      Long payments = submitted("emp2", "emp2", "ERP.PAYMENT_APPROVE", 30);
      approveUpToTheLastStep(vendors, "mgr2");
      approveUpToTheLastStep(payments, "mgr2");

      List<JsonNode> closed =
          RowLock.overlap(
              jdbcTemplate,
              "users",
              targetUser,
              List.of(() -> approveLastStep(vendors), () -> approveLastStep(payments)));

      assertEquals(
          List.of("FAILED_ROLLED_BACK", "SUCCESS"),
          closed.stream().map(change -> change.get("outcome").asString()).sorted().toList());
      assertEquals(1, count("SELECT count(*) FROM user_permissions"));
    }
  }

  @Test
  void ownersCanGrantEachOtherPermissionsAtTheSameTime() throws Exception {
    for (int round = 0; round < 4; round++) {
      Long forOwner2 = submitted("emp1", "owner2", "ERP.REPORT_VIEW", 30);
      Long forOwner1 = submitted("emp1", "owner1", "HR.EMPLOYEE_VIEW", 30);
      ok(act(forOwner2, "approve", approverOf(forOwner2, 1)));
      ok(act(forOwner1, "approve", approverOf(forOwner1, 1)));

      List<JsonNode> closed =
          inParallel(
              () -> ok(act(forOwner2, "approve", "owner1")),
              () -> ok(act(forOwner1, "approve", "owner2")));

      closed.forEach(change -> assertEquals("SUCCESS", change.get("outcome").asString()));
    }
  }

  @Test
  @Tag("R10")
  void requestedPeriodMayBeOverBeforeTheLastApproval() throws Exception {
    Long id = submitted("emp1", "emp1", "ERP.REPORT_VIEW", 10);
    ok(act(id, "approve", "mgr1"));
    jdbcTemplate.update(
        "UPDATE access_request_details SET valid_until = ? WHERE change_id = ?",
        today.minusDays(1),
        id);

    JsonNode closed = ok(act(id, "approve", "owner1"));

    assertEquals("FAILED_ROLLED_BACK", closed.get("outcome").asString());
    assertTrue(closed.get("resultNote").asString().contains("talep edilen süre"));
    assertEquals(0, grantsOf(id));
  }

  @Test
  @Tag("R1")
  void nobodyApprovesAPermissionForThemselves() throws Exception {
    // sec1 gets the permission, so the security step goes to sec2, who has sec1 as a delegate.
    Long id = submitted("emp1", "sec1", "ERP.VENDOR_MANAGE", 30);
    assertEquals("sec2", approverOf(id, 3));
    jdbcTemplate.update(
        "INSERT INTO delegations (from_user_id, to_user_id, role, starts_at, ends_at)"
            + " VALUES ((SELECT id FROM users WHERE username = 'sec2'),"
            + " (SELECT id FROM users WHERE username = 'sec1'), 'SECURITY',"
            + " NOW() - INTERVAL '1 hour', NOW() + INTERVAL '1 day')");
    ok(act(id, "approve", approverOf(id, 1)));
    ok(act(id, "approve", "owner1"));

    assertRejected(403, "SELF_APPROVAL_FORBIDDEN", act(id, "approve", "sec1"));
    assertEquals(0, grantsOf(id));

    assertEquals("SUCCESS", ok(act(id, "approve", "sec2")).get("outcome").asString());
    assertEquals(1, grantsOf(id));
  }

  @Test
  @Tag("R11")
  void periodIsLimitedByTheRisk() throws Exception {
    assertRejected(422, "DURATION_LIMIT_EXCEEDED", create("ERP.REPORT_VIEW", 91, "LOW"));
    assertRejected(422, "DURATION_LIMIT_EXCEEDED", create("ERP.REPORT_VIEW", 31, "HIGH"));
    assertRejected(422, "DURATION_LIMIT_EXCEEDED", create("ERP.PAYMENT_APPROVE", 31, "HIGH"));
    assertInvalid("validUntil", "NOT_IN_FUTURE", create("ERP.REPORT_VIEW", 0, "LOW"));
    assertEquals(0, count("SELECT count(*) FROM changes"));

    assertEquals(201, create("ERP.REPORT_VIEW", 90, "LOW").statusCode());
    assertEquals(201, create("ERP.REPORT_VIEW", 30, "HIGH").statusCode());
  }

  @Test
  @Tag("R11")
  void raisedRiskShortensThePeriod() throws Exception {
    Long id = submitted("emp1", "emp1", "ERP.INVOICE_CREATE", 60);
    ok(
        client.postJson(
            "/api/changes/" + id + "/raise-risk",
            "mgr1",
            PASSWORD,
            "{\"version\": " + versionOf(id) + ", \"riskLevel\": \"HIGH\"}"));

    assertRejected(422, "DURATION_LIMIT_EXCEEDED", act(id, "submit", "emp1"));
    ObjectNode shorter = body("emp1", "ERP.INVOICE_CREATE", 30, "MEDIUM");
    assertRejected(422, "RISK_BELOW_FLOOR", put(id, "emp1", shorter));
    JsonNode edited = ok(put(id, "emp1", shorter.put("riskLevel", "HIGH")));
    assertEquals("HIGH", edited.get("riskFloor").asString());
    assertEquals(3, stepsOfPresentRevision(ok(act(id, "submit", "emp1"))));
  }

  @Test
  void impossibleRequestsAreRefused() throws Exception {
    assertRejected(422, "RISK_BELOW_FLOOR", create("ERP.PAYMENT_APPROVE", 10, "MEDIUM"));
    assertRejected(
        422,
        "PERMISSION_NOT_FOUND",
        post("emp1", body("emp1", "ERP.REPORT_VIEW", 10, "LOW").put("permissionId", 99999)));
    assertInvalid(
        "targetUserId",
        "NOT_FOUND",
        post("emp1", body("emp1", "ERP.REPORT_VIEW", 10, "LOW").put("targetUserId", 99999)));
    jdbcTemplate.update("UPDATE users SET active = FALSE WHERE username = 'emp2'");
    assertInvalid(
        "targetUserId", "NOT_FOUND", post("emp1", body("emp2", "ERP.REPORT_VIEW", 10, "LOW")));
    for (String field :
        List.of("title", "targetUserId", "permissionId", "validUntil", "riskLevel", "reason")) {
      ObjectNode body = body("emp1", "ERP.REPORT_VIEW", 10, "LOW");
      body.remove(field);
      JsonNode error =
          assertRejected(400, "VALIDATION_FAILED", post("emp1", body)).get("errors").get(0);
      assertEquals(field, error.get("field").asString());
    }
    for (String user : List.of("auditor1", "admin1")) {
      assertRejected(403, "ACCESS_DENIED", post(user, body("emp1", "ERP.REPORT_VIEW", 10, "LOW")));
    }
  }

  @Test
  @Tag("R7")
  void draftIsEditedWithTheBodyOfItsType() throws Exception {
    Long id = draft("emp1", "emp1", "ERP.REPORT_VIEW", 10, "LOW");
    ObjectNode body = body("emp2", "CRM.EXPORT", 20, "HIGH").put("title", "Dışa aktarma");

    JsonNode edited = ok(put(id, "emp1", body));

    assertAll(
        () -> assertEquals("Dışa aktarma", edited.get("title").asString()),
        () -> assertEquals("emp2", edited.at("/accessRequest/targetUser/username").asString()),
        () -> assertEquals("CRM.EXPORT", edited.at("/accessRequest/permission/code").asString()),
        () ->
            assertEquals(
                today.plusDays(20).toString(), edited.at("/accessRequest/validUntil").asString()),
        () ->
            assertEquals(
                "Yetki talebi",
                jdbcTemplate.queryForObject(
                    "SELECT old_value ->> 'title' FROM audit_logs WHERE action = 'CHANGE_UPDATED'",
                    String.class)));

    // The version of the first edit is out of date now.
    HttpResponse<String> outdated =
        client.putJson(
            "/api/changes/" + id,
            "emp1",
            PASSWORD,
            body.put("title", "Yine").put("version", 0).toString());
    assertRejected(409, "CONCURRENT_MODIFICATION", outdated);
    assertRejected(404, "NOT_FOUND", put(id, "owner2", body));
    assertRejected(403, "ACCESS_DENIED", put(id, "sec1", body));
    for (String invalid :
        List.of("null", "{", "[]", "\"text\"", "{\"validUntil\": \"yarın\"}", "{\"a\": {}}")) {
      assertRejected(
          400,
          "VALIDATION_FAILED",
          client.putJson("/api/changes/" + id, "emp1", PASSWORD, invalid));
    }
    ObjectNode systemChange =
        JSON.createObjectNode()
            .put("title", "Bakım")
            .put("description", "Yama")
            .put("targetSystemId", 1)
            .put("riskLevel", "LOW");
    JsonNode errors =
        assertRejected(400, "VALIDATION_FAILED", put(id, "emp1", systemChange)).get("errors");
    assertEquals(
        List.of("permissionId", "reason", "targetUserId", "validUntil"),
        StreamSupport.stream(errors.spliterator(), false)
            .map(error -> error.get("field").asString())
            .sorted()
            .toList());

    ok(act(id, "submit", "emp1"));
    assertRejected(409, "PENDING_EDIT_FORBIDDEN", put(id, "emp1", body));
  }

  @Test
  void permissionsAreListedForTheUserTheManagerAndTheOversight() throws Exception {
    Long emp1 = idOf("emp1");
    String path = "/api/users/" + emp1 + "/permissions";
    for (String user : List.of("emp1", "mgr1", "sec1", "auditor1", "admin1")) {
      assertEquals(2, ok(get(path, user)).size(), user);
    }
    for (String user : List.of("emp2", "mgr2", "owner1", "dir1")) {
      assertRejected(403, "ACCESS_DENIED", get(path, user));
    }
    assertRejected(404, "NOT_FOUND", get("/api/users/99999/permissions", "admin1"));
    assertRejected(400, "VALIDATION_FAILED", get(path + "?active=evet", "emp1"));

    JsonNode active = ok(get(path + "?active=true", "emp1"));
    assertEquals(1, active.size(), "the other one has expired");
    assertEquals("ERP.INVOICE_CREATE", active.get(0).at("/permission/code").asString());
    JsonNode soon = ok(get("/api/users/" + idOf("emp2") + "/permissions?active=true", "emp2"));
    assertEquals("CRM.CUSTOMER_VIEW", soon.get(0).at("/permission/code").asString());
    assertTrue(soon.get(0).get("expiresSoon").asBoolean(), "ends in 5 days");
  }

  private ObjectNode body(String targetUser, String permission, int days, String risk) {
    return JSON.createObjectNode()
        .put("title", "Yetki talebi")
        .put("targetUserId", idOf(targetUser))
        .put(
            "permissionId",
            jdbcTemplate.queryForObject(
                "SELECT id FROM permissions WHERE code = ?", Long.class, permission))
        .put("validUntil", today.plusDays(days).toString())
        .put("riskLevel", risk)
        .put("reason", "Ay sonu");
  }

  private HttpResponse<String> post(String user, ObjectNode body) throws Exception {
    return client.postJson("/api/access-requests", user, PASSWORD, body.toString());
  }

  private HttpResponse<String> create(String permission, int days, String risk) throws Exception {
    return post("emp1", body("emp1", permission, days, risk));
  }

  private Long draft(String requester, String target, String permission, int days, String risk)
      throws Exception {
    HttpResponse<String> response = post(requester, body(target, permission, days, risk));
    assertEquals(201, response.statusCode(), response.body());
    return JSON.readTree(response.body()).get("id").asLong();
  }

  /** A request with the risk of its permission that waits for its first approval. */
  private Long submitted(String requester, String target, String permission, int days)
      throws Exception {
    String risk =
        jdbcTemplate.queryForObject(
            "SELECT risk_level FROM permissions WHERE code = ?", String.class, permission);
    Long id = draft(requester, target, permission, days, risk);
    ok(act(id, "submit", requester));
    return id;
  }

  private void approveUpToTheLastStep(Long id, String manager) throws Exception {
    ok(act(id, "approve", manager));
    ok(act(id, "approve", "owner1"));
  }

  private JsonNode approveLastStep(Long id) throws Exception {
    return ok(act(id, "approve", approverOf(id, 3)));
  }

  private static List<JsonNode> inParallel(Callable<JsonNode> first, Callable<JsonNode> second)
      throws Exception {
    try (ExecutorService executor = Executors.newFixedThreadPool(2)) {
      return executor.invokeAll(List.of(first, second)).stream().map(Future::resultNow).toList();
    }
  }

  private HttpResponse<String> act(Long id, String action, String user) throws Exception {
    return client.postJson(
        "/api/changes/" + id + "/" + action,
        user,
        PASSWORD,
        "{\"version\": " + versionOf(id) + "}");
  }

  private HttpResponse<String> put(Long id, String user, ObjectNode body) throws Exception {
    return client.putJson(
        "/api/changes/" + id,
        user,
        PASSWORD,
        body.deepCopy().put("version", versionOf(id)).toString());
  }

  private HttpResponse<String> get(String path, String user) throws Exception {
    return client.api("GET", path, user, PASSWORD);
  }

  private static JsonNode ok(HttpResponse<String> response) {
    assertEquals(200, response.statusCode(), response.body());
    return JSON.readTree(response.body());
  }

  private static JsonNode assertRejected(int status, String code, HttpResponse<String> response) {
    assertEquals(status, response.statusCode(), response.body());
    JsonNode problem = JSON.readTree(response.body());
    assertEquals(code, problem.get("code").asString());
    return problem;
  }

  private static void assertInvalid(String field, String code, HttpResponse<String> response) {
    JsonNode error = assertRejected(400, "VALIDATION_FAILED", response).get("errors").get(0);
    assertEquals(field, error.get("field").asString());
    assertEquals(code, error.get("code").asString());
  }

  private JsonNode permissionGrantedBy(Long changeId, String user) throws Exception {
    JsonNode permissions = ok(get("/api/users/" + idOf(user) + "/permissions?active=true", user));
    return StreamSupport.stream(permissions.spliterator(), false)
        .filter(permission -> permission.get("grantedByChangeId").asLong(0) == changeId)
        .findFirst()
        .orElseThrow();
  }

  private static long stepsOfPresentRevision(JsonNode change) {
    return StreamSupport.stream(change.get("approvalSteps").spliterator(), false)
        .filter(step -> step.get("revision").asInt() == change.get("revision").asInt())
        .count();
  }

  private int grantsOf(Long changeId) {
    return jdbcTemplate.queryForObject(
        "SELECT count(*) FROM user_permissions WHERE granted_by_change_id = ?",
        Integer.class,
        changeId);
  }

  private String approverOf(Long id, int order) {
    return jdbcTemplate.queryForObject(
        "SELECT u.username FROM approval_steps s JOIN users u ON u.id = s.approver_id"
            + " WHERE s.change_id = ? AND s.step_order = ?",
        String.class,
        id,
        order);
  }

  private Long idOf(String username) {
    return jdbcTemplate.queryForObject(
        "SELECT id FROM users WHERE username = ?", Long.class, username);
  }

  private long versionOf(Long id) {
    return jdbcTemplate.queryForObject("SELECT version FROM changes WHERE id = ?", Long.class, id);
  }

  private int count(String sql) {
    return jdbcTemplate.queryForObject(sql, Integer.class);
  }
}
