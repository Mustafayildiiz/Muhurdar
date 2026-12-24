package com.muhurdar.api;

import static org.junit.jupiter.api.Assertions.assertAll;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.muhurdar.support.ChangeFixture;
import com.muhurdar.support.HttpTestClient;
import java.net.http.HttpResponse;
import java.time.LocalDate;
import java.time.ZoneId;
import java.util.List;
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

/** Raising the risk through the REST API, with the people of docs/14. */
@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT)
@ActiveProfiles("test")
@Testcontainers
class RiskRaiseApiIT {

  @Container @ServiceConnection
  static final PostgreSQLContainer POSTGRES = new PostgreSQLContainer("postgres:17-alpine");

  private static final JsonMapper JSON = JsonMapper.builder().build();
  private static final String PASSWORD = HttpTestClient.SEED_PASSWORD;
  private static final String CRM = "Müşteri Yönetimi (CRM)";
  private static final String ERP = "Muhasebe (ERP)";

  private final LocalDate today = LocalDate.now(ZoneId.of("Europe/Istanbul"));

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
  @Tag("R3")
  @Tag("R7")
  @Tag("R9")
  void highRiskNeedsAThirdPersonAndKeepsTheApprovals() throws Exception {
    Long id = submitted("emp1", CRM, "LOW");
    ok(approve(id, "mgr1", "Uygun"));

    JsonNode raised = ok(raise(id, "owner1", "HIGH", "Ödeme etkileniyor"));

    JsonNode added = raised.get("approvalSteps").get(2);
    assertAll(
        () -> assertEquals("PENDING_APPROVAL", raised.get("status").asString()),
        () -> assertEquals("HIGH", raised.get("riskLevel").asString()),
        () -> assertEquals("HIGH", raised.get("riskFloor").asString()),
        () -> assertEquals(1, raised.get("revision").asInt()),
        () -> assertEquals(List.of("APPROVED", "PENDING", "PENDING"), decisions(raised)),
        () -> assertEquals("Ödeme etkileniyor", commentOf(raised, 1)),
        () -> assertEquals("SECURITY", added.get("requiredRole").asString()),
        () -> assertEquals(3, added.get("stepOrder").asInt()),
        () -> assertTrue(added.get("addedByRiskRaise").asBoolean()),
        () -> assertFalse(raised.get("approvalSteps").get(1).get("addedByRiskRaise").asBoolean()),
        () -> assertEquals("[\"APPROVE\",\"REJECT\"]", raised.get("allowedActions").toString()),
        () ->
            assertEquals(
                List.of("CHANGE_SUBMITTED", "STEP_APPROVED", "RISK_RAISED", "STEP_ADDED"),
                auditActions()));

    JsonNode afterOwner = ok(approve(id, "owner1", "Uygun"));
    assertEquals("PENDING_APPROVAL", afterOwner.get("status").asString());
    assertEquals("Ödeme etkileniyor\nUygun", commentOf(afterOwner, 1));
    JsonNode afterSecurity = ok(approve(id, "sec1", null));
    assertEquals("APPROVED", afterSecurity.get("status").asString());
    assertEquals(
        3,
        jdbcTemplate.queryForObject(
            "SELECT count(DISTINCT acted_by_id) FROM approval_steps WHERE change_id = ?",
            Integer.class,
            id));
  }

  @Test
  void raisedRiskIsTheFloorOfLaterRevisions() throws Exception {
    Long id = submitted("emp1", CRM, "LOW");
    JsonNode raised = ok(raise(id, "mgr1", "MEDIUM", null));
    assertEquals(List.of("PENDING", "PENDING"), decisions(raised));
    assertEquals(
        "[\"APPROVE\",\"REJECT\",\"RAISE_RISK\"]", raised.get("allowedActions").toString());
    ok(act(id, "reject", "mgr1", "\"comment\": \"Plan eksik\""));

    assertRejected(422, "RISK_BELOW_FLOOR", edit(id, CRM, "LOW"));
    // A detour over a riskier system does not make the record forget.
    ok(edit(id, ERP, "HIGH"));
    assertRejected(422, "RISK_BELOW_FLOOR", edit(id, CRM, "LOW"));

    JsonNode edited = ok(edit(id, CRM, "MEDIUM"));
    assertEquals("MEDIUM", edited.get("riskFloor").asString());
    assertEquals(2, edited.get("revision").asInt());
    assertEquals("PENDING_APPROVAL", ok(act(id, "submit", "emp1", null)).get("status").asString());
  }

  @Test
  @Tag("R7")
  void commentsOfOneStepAreKeptTogether() throws Exception {
    Long id = submitted("emp1", CRM, "LOW");
    String longest = "x".repeat(1000);
    ok(raise(id, "mgr1", "MEDIUM", longest));
    ok(raise(id, "mgr1", "HIGH", longest));

    JsonNode rejected = ok(act(id, "reject", "mgr1", quoted("Plan eksik")));

    assertEquals(longest + "\n" + longest + "\nPlan eksik", commentOf(rejected, 0));
    assertEquals(
        "Plan eksik",
        jdbcTemplate.queryForObject(
            "SELECT new_value ->> 'comment' FROM audit_logs WHERE action = 'STEP_REJECTED'",
            String.class),
        "the audit event holds the reason only");
  }

  @Test
  void floorFollowsTheSystemWhenNobodyRaisedTheRisk() throws Exception {
    Long id = fixture.completeSystemChange("emp1", ERP, "HIGH");

    assertEquals("LOW", ok(edit(id, CRM, "LOW")).get("riskFloor").asString());
  }

  @Test
  @Tag("R4")
  @Tag("R7")
  @Tag("R11")
  void tooLongAccessRequestStartsOver() throws Exception {
    Long id = accessRequest(today.plusDays(31));
    ok(approve(id, "mgr1", null));

    JsonNode returned = ok(raise(id, "owner1", "HIGH", "Kısa tutalım"));

    assertAll(
        () -> assertEquals("DRAFT", returned.get("status").asString()),
        () -> assertEquals(2, returned.get("revision").asInt()),
        () -> assertEquals("HIGH", returned.get("riskLevel").asString()),
        () -> assertEquals("HIGH", returned.get("riskFloor").asString()),
        () -> assertEquals(List.of("APPROVED", "VOID"), decisions(returned)),
        () ->
            assertEquals(
                List.of(
                    "CHANGE_SUBMITTED",
                    "STEP_APPROVED",
                    "RISK_RAISED",
                    "STEPS_VOIDED",
                    "CHANGE_RETURNED_TO_DRAFT"),
                auditActions()),
        () ->
            assertEquals(
                "RISK_RAISED_DURATION",
                jdbcTemplate.queryForObject(
                    "SELECT new_value ->> 'reason' FROM audit_logs"
                        + " WHERE action = 'CHANGE_RETURNED_TO_DRAFT'",
                    String.class)));

    jdbcTemplate.update(
        "UPDATE access_request_details SET valid_until = ? WHERE change_id = ?",
        today.plusDays(30),
        id);
    JsonNode again = ok(act(id, "submit", "emp1", null));
    assertEquals(
        List.of("APPROVED", "VOID", "PENDING", "PENDING", "PENDING"),
        decisions(again),
        "the approval of the first revision does not count");
    assertRejected(409, "NOT_YOUR_TURN", approve(id, "owner1", null));
    ok(approve(id, "mgr1", null));
  }

  @Test
  @Tag("R11")
  void thirtyDaysAreAllowedWithHighRisk() throws Exception {
    Long id = accessRequest(today.plusDays(30));

    JsonNode raised = ok(raise(id, "mgr1", "HIGH", null));

    assertEquals("PENDING_APPROVAL", raised.get("status").asString());
    assertEquals(List.of("PENDING", "PENDING", "PENDING"), decisions(raised));
  }

  @Test
  @Tag("R1")
  @Tag("R2")
  void onlyTheApproverWhoseTurnItIsRaisesTheRisk() throws Exception {
    Long id = submitted("emp1", CRM, "MEDIUM");
    long version = versionOf(id);

    assertRejected(409, "NOT_YOUR_TURN", raise(id, "owner1", "HIGH", null));
    assertRejected(403, "SELF_APPROVAL_FORBIDDEN", raise(id, "emp1", "HIGH", null));
    assertRejected(403, "NOT_STEP_APPROVER", raise(id, "sec1", "HIGH", null));
    assertRejected(404, "NOT_FOUND", raise(id, "emp2", "HIGH", null));
    assertRejected(422, "RISK_DOWNGRADE_FORBIDDEN", raise(id, "mgr1", "MEDIUM", null));
    assertRejected(422, "RISK_DOWNGRADE_FORBIDDEN", raise(id, "mgr1", "LOW", null));
    assertRejected(400, "VALIDATION_FAILED", act(id, "raise-risk", "mgr1", null));
    assertRejected(400, "VALIDATION_FAILED", raise(id, "mgr1", "EXTREME", null));
    assertRejected(400, "VALIDATION_FAILED", raise(id, "mgr1", "HIGH", "x".repeat(1001)));
    assertRejected(400, "VALIDATION_FAILED", raise(id, "mgr1", "HIGH", "a\\u0000b"));

    assertEquals(version, versionOf(id));
    assertEquals(List.of("CHANGE_SUBMITTED"), auditActions());

    ok(raise(id, "mgr1", "HIGH", null));
    assertRejected(
        409,
        "CONCURRENT_MODIFICATION",
        client.postJson(
            "/api/changes/" + id + "/raise-risk",
            "mgr1",
            PASSWORD,
            "{\"version\": " + version + ", \"riskLevel\": \"HIGH\"}"));
    assertRejected(422, "RISK_DOWNGRADE_FORBIDDEN", raise(id, "mgr1", "HIGH", null));
  }

  @Test
  @Tag("R10")
  void delegateRaisesTheRiskAndMayStillDecide() throws Exception {
    Long id = submitted("emp1", CRM, "LOW");

    ok(raise(id, "mgr2", "HIGH", null));
    JsonNode approved = ok(approve(id, "mgr2", null));

    JsonNode first = approved.get("approvalSteps").get(0);
    assertEquals("mgr2", first.get("actedBy").get("username").asString());
    assertEquals(List.of("APPROVED", "PENDING", "PENDING"), decisions(approved));
  }

  @Test
  @Tag("R9")
  void withoutAThirdPersonNothingChanges() throws Exception {
    Long id = submitted("emp1", CRM, "LOW");
    long version = versionOf(id);
    jdbcTemplate.update("UPDATE users SET active = false WHERE username IN ('sec1', 'sec2')");

    assertRejected(422, "APPROVER_NOT_FOUND", raise(id, "mgr1", "HIGH", "Etkisi büyük"));

    JsonNode change = ok(client.api("GET", "/api/changes/" + id, "mgr1", PASSWORD));
    assertAll(
        () -> assertEquals("LOW", change.get("riskLevel").asString()),
        () -> assertEquals(version, change.get("version").asLong()),
        () -> assertTrue(change.get("approvalSteps").get(0).get("comment").isNull()),
        () -> assertEquals(List.of("CHANGE_SUBMITTED"), auditActions()));
  }

  @Test
  void raisedRecordKeepsItsPlaceInTheInbox() throws Exception {
    Long older = submitted("emp1", CRM, "LOW");
    Long newer = submitted("emp1", CRM, "LOW");

    ok(raise(older, "mgr1", "MEDIUM", null));

    assertEquals(List.of(older, newer), inboxIds("mgr1"));
    // The next step waits since the decision before it, not since the submission.
    ok(approve(newer, "mgr1", null));
    ok(approve(older, "mgr1", null));
    assertEquals(List.of(newer, older), inboxIds("owner1"));
    ok(raise(newer, "owner1", "MEDIUM", null));
    assertEquals(List.of(newer, older), inboxIds("owner1"));
  }

  /** A MEDIUM request of emp1 for a permission of the ERP, which belongs to owner1. */
  private Long accessRequest(LocalDate validUntil) throws Exception {
    Long id = fixture.accessRequest("emp1", "emp1", "ERP.INVOICE_CREATE", "MEDIUM", validUntil);
    ok(act(id, "submit", "emp1", null));
    return id;
  }

  private Long submitted(String requester, String system, String risk) throws Exception {
    Long id = fixture.completeSystemChange(requester, system, risk);
    ok(act(id, "submit", requester, null));
    return id;
  }

  private HttpResponse<String> raise(Long id, String user, String riskLevel, String comment)
      throws Exception {
    return act(
        id,
        "raise-risk",
        user,
        "\"riskLevel\": \"" + riskLevel + "\"" + (comment == null ? "" : ", " + quoted(comment)));
  }

  private HttpResponse<String> approve(Long id, String user, String comment) throws Exception {
    return act(id, "approve", user, comment == null ? null : quoted(comment));
  }

  private static String quoted(String comment) {
    return "\"comment\": \"" + comment + "\"";
  }

  /** Acts on the present version of the record. */
  private HttpResponse<String> act(Long id, String action, String user, String fields)
      throws Exception {
    return client.postJson(
        "/api/changes/" + id + "/" + action,
        user,
        PASSWORD,
        "{\"version\": " + versionOf(id) + (fields == null ? "" : ", " + fields) + "}");
  }

  private HttpResponse<String> edit(Long id, String system, String risk) throws Exception {
    return client.putJson(
        "/api/changes/" + id,
        "emp1",
        PASSWORD,
        JSON.createObjectNode()
            .put("title", "Bakım")
            .put("description", "Güvenlik yamaları")
            .put("steps", "Yükselt")
            .put("backoutPlan", "Yedekten dön")
            .put(
                "targetSystemId",
                jdbcTemplate.queryForObject(
                    "SELECT id FROM target_systems WHERE name = ?", Long.class, system))
            .put("riskLevel", risk)
            .put("version", versionOf(id))
            .set("checklist", JSON.createArrayNode().add("Yedek alındı"))
            .toString());
  }

  private List<Long> inboxIds(String user) throws Exception {
    JsonNode inbox = ok(client.api("GET", "/api/approvals/pending", user, PASSWORD));
    return StreamSupport.stream(inbox.get("content").spliterator(), false)
        .map(row -> row.get("change").get("id").asLong())
        .toList();
  }

  private static JsonNode ok(HttpResponse<String> response) {
    assertEquals(200, response.statusCode(), response.body());
    return JSON.readTree(response.body());
  }

  private static void assertRejected(int status, String code, HttpResponse<String> response) {
    assertEquals(status, response.statusCode(), response.body());
    assertEquals(code, JSON.readTree(response.body()).get("code").asString());
  }

  private static List<String> decisions(JsonNode change) {
    return StreamSupport.stream(change.get("approvalSteps").spliterator(), false)
        .map(step -> step.get("decision").asString())
        .toList();
  }

  private static String commentOf(JsonNode change, int step) {
    return change.get("approvalSteps").get(step).get("comment").asString();
  }

  private List<String> auditActions() {
    return jdbcTemplate.queryForList(
        "SELECT action FROM audit_logs WHERE entity_type IN ('CHANGE', 'APPROVAL_STEP')"
            + " ORDER BY id",
        String.class);
  }

  private long versionOf(Long id) {
    return jdbcTemplate.queryForObject("SELECT version FROM changes WHERE id = ?", Long.class, id);
  }
}
