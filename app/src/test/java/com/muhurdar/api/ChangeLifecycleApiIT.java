package com.muhurdar.api;

import static org.junit.jupiter.api.Assertions.assertAll;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.muhurdar.support.ChangeFixture;
import com.muhurdar.support.HttpTestClient;
import java.net.http.HttpResponse;
import java.time.LocalDate;
import java.util.List;
import java.util.stream.StreamSupport;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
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

/** A record from its approval to its end, and its revisions, through the REST API. */
@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT)
@ActiveProfiles("test")
@Testcontainers
class ChangeLifecycleApiIT {

  @Container @ServiceConnection
  static final PostgreSQLContainer POSTGRES = new PostgreSQLContainer("postgres:17-alpine");

  private static final JsonMapper JSON = JsonMapper.builder().build();
  private static final String PASSWORD = HttpTestClient.SEED_PASSWORD;
  private static final String CRM = "Müşteri Yönetimi (CRM)";
  private static final String RESULT = "\"outcome\": \"SUCCESS\", \"resultNote\": \"Bitti\"";
  private static final String REASON = "\"comment\": \"Plan eksik\"";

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
  @Tag("R6")
  @Tag("R7")
  void approvedChangeIsImplementedAndClosed() throws Exception {
    Long id = approved();
    assertEquals("[\"EDIT\",\"CANCEL\",\"START\"]", actionsOf(id));

    JsonNode started = ok(act(id, "start", "emp1", null));
    assertEquals("IN_PROGRESS", started.get("status").asString());
    assertEquals("[\"RECORD_RESULT\"]", started.get("allowedActions").toString());

    JsonNode implemented =
        ok(act(id, "result", "emp1", "\"outcome\": \"PARTIAL\", \"resultNote\": \" Yarısı \""));
    assertAll(
        () -> assertEquals("IMPLEMENTED", implemented.get("status").asString()),
        () -> assertEquals("PARTIAL", implemented.get("outcome").asString()),
        () -> assertEquals("Yarısı", implemented.get("resultNote").asString()),
        () -> assertEquals("[\"CLOSE\"]", implemented.get("allowedActions").toString()));

    JsonNode closed = ok(act(id, "close", "emp1", null));
    assertAll(
        () -> assertEquals("CLOSED", closed.get("status").asString()),
        () -> assertEquals("[]", closed.get("allowedActions").toString()),
        () ->
            assertEquals(
                List.of(
                    "CHANGE_SUBMITTED",
                    "STEP_APPROVED",
                    "STEP_APPROVED",
                    "CHANGE_APPROVED",
                    "CHANGE_STARTED",
                    "RESULT_RECORDED",
                    "CHANGE_CLOSED"),
                auditActions()),
        () ->
            assertEquals(
                "{\"outcome\": \"PARTIAL\", \"resultNote\": \"Yarısı\"}",
                newValueOf("RESULT_RECORDED")));
  }

  @Test
  @Tag("R3")
  void nothingStartsBeforeTheLastApproval() throws Exception {
    Long id = submitted();
    assertRejected(409, "APPROVALS_INCOMPLETE", act(id, "start", "emp1", null));
    ok(act(id, "approve", "mgr1", null));
    assertRejected(409, "APPROVALS_INCOMPLETE", act(id, "start", "emp1", null));

    ok(act(id, "approve", "owner1", null));
    ok(act(id, "start", "emp1", null));
  }

  @Test
  @Tag("R4")
  @Tag("R7")
  void editingAnApprovedChangeNeedsNewApprovals() throws Exception {
    Long id = approved();

    JsonNode edited = ok(edit(id, "Yedekten dön, sonra sına"));

    assertAll(
        () -> assertEquals("DRAFT", edited.get("status").asString()),
        () -> assertEquals(2, edited.get("revision").asInt()),
        () -> assertEquals(List.of("1:APPROVED", "1:APPROVED"), decisions(edited)),
        () ->
            assertEquals(
                List.of("CHANGE_UPDATED", "CHANGE_RETURNED_TO_DRAFT"),
                auditActions().subList(4, 6)),
        () ->
            assertEquals(
                "{\"reason\": \"EDITED_AFTER_APPROVAL\", \"newRevision\": 2}",
                newValueOf("CHANGE_RETURNED_TO_DRAFT")));

    JsonNode resubmitted = ok(act(id, "submit", "emp1", null));
    assertEquals(
        List.of("1:APPROVED", "1:APPROVED", "2:PENDING", "2:PENDING"), decisions(resubmitted));
    assertRejected(409, "APPROVALS_INCOMPLETE", act(id, "start", "emp1", null));
    ok(act(id, "approve", "mgr1", null));
    ok(act(id, "approve", "owner1", null));
    assertEquals("IN_PROGRESS", ok(act(id, "start", "emp1", null)).get("status").asString());
  }

  @Test
  @Tag("R4")
  void savingAnApprovedChangeUnchangedKeepsTheApprovals() throws Exception {
    Long id = approved();
    long version = versionOf(id);

    JsonNode saved = ok(edit(id, "Yedekten dön"));

    assertEquals("APPROVED", saved.get("status").asString());
    assertEquals(1, saved.get("revision").asInt());
    assertEquals(version, saved.get("version").asLong());
    assertFalse(auditActions().contains("CHANGE_UPDATED"));
  }

  @Test
  @Tag("R6")
  void noResultAndNoClosingWithoutOutcomeAndNote() throws Exception {
    Long id = approved();
    ok(act(id, "start", "emp1", null));

    HttpResponse<String> missing = act(id, "result", "emp1", null);
    assertRejected(422, "OUTCOME_REQUIRED", missing);
    assertTrue(missing.body().contains("\"errors\":[]"), missing.body());
    assertRejected(422, "OUTCOME_REQUIRED", act(id, "result", "emp1", "\"outcome\": \"SUCCESS\""));
    assertRejected(422, "OUTCOME_REQUIRED", act(id, "result", "emp1", "\"resultNote\": \"Bitti\""));
    assertRejected(422, "OUTCOME_REQUIRED", act(id, "close", "emp1", null));

    assertRejected(
        400,
        "VALIDATION_FAILED",
        act(id, "result", "emp1", "\"outcome\": \"MAYBE\", \"resultNote\": \"Bitti\""));
    assertRejected(
        400,
        "VALIDATION_FAILED",
        act(id, "result", "emp1", "\"outcome\": \"SUCCESS\", \"resultNote\": \"a\\u0000b\""));
    assertRejected(
        400,
        "VALIDATION_FAILED",
        act(
            id,
            "result",
            "emp1",
            "\"outcome\": \"SUCCESS\", \"resultNote\": \"" + "x".repeat(4001) + "\""));
    assertEquals("[\"RECORD_RESULT\"]", actionsOf(id));
  }

  @Test
  @Tag("R7")
  void cancellingVoidsTheOpenSteps() throws Exception {
    Long id = submitted();
    ok(act(id, "approve", "mgr1", null));

    JsonNode cancelled = ok(act(id, "cancel", "emp1", "\"reason\": \"Gerek kalmadı\""));

    assertAll(
        () -> assertEquals("CANCELLED", cancelled.get("status").asString()),
        () -> assertFalse(cancelled.get("cancelledAt").isNull()),
        () -> assertEquals("[]", cancelled.get("allowedActions").toString()),
        () -> assertEquals(List.of("1:APPROVED", "1:VOID"), decisions(cancelled)),
        () ->
            assertEquals(
                List.of("CHANGE_SUBMITTED", "STEP_APPROVED", "STEPS_VOIDED", "CHANGE_CANCELLED"),
                auditActions()),
        () ->
            assertEquals(
                "{\"reason\": \"Gerek kalmadı\", \"fromStatus\": \"PENDING_APPROVAL\"}",
                newValueOf("CHANGE_CANCELLED")));
    assertRejected(409, "INVALID_STATE_TRANSITION", act(id, "approve", "owner1", null));
  }

  @Test
  void onlyTheRequesterActs() throws Exception {
    Long id = approved();

    for (String other : List.of("mgr1", "sec1", "auditor1")) {
      assertRejected(403, "CANCEL_FORBIDDEN", act(id, "cancel", other, null));
      assertRejected(403, "ACCESS_DENIED", act(id, "start", other, null));
      assertRejected(403, "ACCESS_DENIED", act(id, "result", other, RESULT));
      assertRejected(403, "ACCESS_DENIED", act(id, "close", other, null));
    }
    for (String stranger : List.of("emp2", "admin1")) {
      for (String action : List.of("cancel", "start", "result", "close")) {
        assertRejected(404, "NOT_FOUND", act(id, action, stranger, null));
      }
      assertRejected(404, "NOT_FOUND", get(id, "/revisions", stranger));
      assertRejected(404, "NOT_FOUND", get(id, "/revisions/diff?from=1&to=1", stranger));
    }
    assertEquals("[\"EDIT\",\"CANCEL\",\"START\"]", actionsOf(id));
  }

  /**
   * Every arrow of the state diagram that a requester may ask for, and every one that is missing.
   */
  @ParameterizedTest(name = "{0}")
  @CsvSource({
    // status, edit, submit, cancel, start, result, close; empty: allowed
    "DRAFT, , , , APPROVALS_INCOMPLETE, INVALID, INVALID",
    "PENDING_APPROVAL, PENDING_EDIT_FORBIDDEN, INVALID, , APPROVALS_INCOMPLETE, INVALID, INVALID",
    "APPROVED, , INVALID, , , INVALID, INVALID",
    "IN_PROGRESS, INVALID, INVALID, INVALID, INVALID, , OUTCOME_REQUIRED",
    "IMPLEMENTED, INVALID, INVALID, INVALID, INVALID, INVALID, ",
    "CLOSED, INVALID, INVALID, INVALID, INVALID, INVALID, INVALID",
    "CANCELLED, INVALID, INVALID, INVALID, INVALID, INVALID, INVALID"
  })
  void onlyTheTransitionsOfTheDiagramArePossible(
      String status,
      String edit,
      String submit,
      String cancel,
      String start,
      String result,
      String close)
      throws Exception {
    assertTransition(edit, edit(inStatus(status), "Yeni plan"));
    assertTransition(submit, act(inStatus(status), "submit", "emp1", null));
    assertTransition(cancel, act(inStatus(status), "cancel", "emp1", null));
    assertTransition(start, act(inStatus(status), "start", "emp1", null));
    assertTransition(result, act(inStatus(status), "result", "emp1", RESULT));
    assertTransition(close, act(inStatus(status), "close", "emp1", null));
  }

  @Test
  void actionsNeedTheVersionTheUserHasSeen() throws Exception {
    Long id = approved();
    long old = versionOf(id) - 1;

    for (String action : List.of("cancel", "start")) {
      assertRejected(
          409, "CONCURRENT_MODIFICATION", post(id, action, "{\"version\": " + old + "}"));
    }
    for (String action : List.of("cancel", "start", "result", "close")) {
      assertRejected(400, "VALIDATION_FAILED", post(id, action, "{}"));
    }
    assertRejected(
        400, "VALIDATION_FAILED", act(id, "cancel", "emp1", "\"reason\": \"a\\u0000b\""));
  }

  @Test
  void accessRequestIsCancelledButNeverStarted() throws Exception {
    Long id =
        fixture.accessRequest(
            "emp1", "emp1", "ERP.INVOICE_CREATE", "MEDIUM", LocalDate.now().plusDays(20));
    ok(act(id, "submit", "emp1", null));

    assertRejected(409, "INVALID_STATE_TRANSITION", act(id, "start", "emp1", null));
    JsonNode revisions = ok(get(id, "/revisions", "emp1"));
    assertEquals(
        "ERP.INVOICE_CREATE", revisions.get(0).get("snapshot").get("permission").asString());
    assertEquals("CANCELLED", ok(act(id, "cancel", "emp1", null)).get("status").asString());
  }

  @Test
  @Tag("R4")
  void revisionsKeepWhatWasSubmittedAndTellTheDifference() throws Exception {
    Long id = submitted();
    ok(act(id, "reject", "mgr1", REASON));
    ok(edit(id, "Yedekten dön, sonra sına"));
    assertEquals(1, ok(get(id, "/revisions", "emp1")).size(), "a draft is no revision yet");
    assertRejected(404, "NOT_FOUND", get(id, "/revisions/diff?from=1&to=2", "emp1"));
    ok(act(id, "submit", "emp1", null));

    JsonNode revisions = ok(get(id, "/revisions", "auditor1"));
    assertAll(
        () -> assertEquals(2, revisions.size()),
        () -> assertEquals(1, revisions.get(0).get("revision").asInt()),
        () -> assertTrue(revisions.get(0).get("submittedAt").asString().endsWith("+03:00")),
        () ->
            assertEquals(
                "Yedekten dön", revisions.get(0).get("snapshot").get("backoutPlan").asString()));

    JsonNode diff = ok(get(id, "/revisions/diff?from=1&to=2", "mgr1"));
    assertEquals(
        "[{\"field\":\"backoutPlan\",\"before\":\"Yedekten dön\","
            + "\"after\":\"Yedekten dön, sonra sına\"}]",
        diff.toString());
    assertRejected(400, "VALIDATION_FAILED", get(id, "/revisions/diff?from=1", "emp1"));
    assertRejected(400, "VALIDATION_FAILED", get(id, "/revisions/diff?from=1&to=x", "emp1"));
  }

  private void assertTransition(String refusal, HttpResponse<String> response) {
    if (refusal == null) {
      ok(response);
    } else if ("INVALID".equals(refusal)) {
      assertRejected(409, "INVALID_STATE_TRANSITION", response);
    } else {
      assertRejected("OUTCOME_REQUIRED".equals(refusal) ? 422 : 409, refusal, response);
    }
  }

  /** A complete record of emp1 that was put into the status directly. */
  private Long inStatus(String status) {
    Long id = fixture.completeSystemChange("emp1", CRM, "LOW");
    fixture.approvalStep(id, 1, "MANAGER", "mgr1");
    boolean pending = "PENDING_APPROVAL".equals(status) || "DRAFT".equals(status);
    jdbcTemplate.update(
        "UPDATE approval_steps SET decision = ? WHERE change_id = ?",
        pending ? "PENDING" : "APPROVED",
        id);
    if ("DRAFT".equals(status)) {
      jdbcTemplate.update("DELETE FROM approval_steps WHERE change_id = ?", id);
    }
    boolean finished = "IMPLEMENTED".equals(status) || "CLOSED".equals(status);
    jdbcTemplate.update(
        "UPDATE changes SET status = ?, outcome = ?, result_note = ? WHERE id = ?",
        status,
        finished ? "SUCCESS" : null,
        finished ? "Bitti" : null,
        id);
    return id;
  }

  /** A record of emp1 that waits for mgr1 and then for owner1. */
  private Long submitted() throws Exception {
    Long id = fixture.completeSystemChange("emp1", CRM, "LOW");
    ok(act(id, "submit", "emp1", null));
    return id;
  }

  private Long approved() throws Exception {
    Long id = submitted();
    ok(act(id, "approve", "mgr1", null));
    ok(act(id, "approve", "owner1", null));
    return id;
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

  private HttpResponse<String> post(Long id, String action, String body) throws Exception {
    return client.postJson("/api/changes/" + id + "/" + action, "emp1", PASSWORD, body);
  }

  private HttpResponse<String> get(Long id, String path, String user) throws Exception {
    return client.api("GET", "/api/changes/" + id + path, user, PASSWORD);
  }

  /** Saves the record of the fixture with another backout plan. */
  private HttpResponse<String> edit(Long id, String backoutPlan) throws Exception {
    ObjectNode body =
        JSON.createObjectNode()
            .put("title", "Bakım")
            .put("description", "Açıklama")
            .put("steps", "Yükselt")
            .put("backoutPlan", backoutPlan)
            .put("riskLevel", "LOW")
            .put(
                "targetSystemId",
                jdbcTemplate.queryForObject(
                    "SELECT id FROM target_systems WHERE name = ?", Long.class, CRM))
            .put("version", versionOf(id));
    body.putArray("checklist").add("Yedek alındı");
    return client.putJson("/api/changes/" + id, "emp1", PASSWORD, body.toString());
  }

  private String actionsOf(Long id) throws Exception {
    return ok(get(id, "", "emp1")).get("allowedActions").toString();
  }

  private long versionOf(Long id) {
    return jdbcTemplate.queryForObject("SELECT version FROM changes WHERE id = ?", Long.class, id);
  }

  private List<String> auditActions() {
    return jdbcTemplate.queryForList(
        "SELECT action FROM audit_logs WHERE action ~ '^(CHANGE|STEP|RESULT|RISK)' ORDER BY id",
        String.class);
  }

  private String newValueOf(String action) {
    return jdbcTemplate.queryForObject(
        "SELECT new_value::text FROM audit_logs WHERE action = ?", String.class, action);
  }

  private static List<String> decisions(JsonNode change) {
    return StreamSupport.stream(change.get("approvalSteps").spliterator(), false)
        .map(step -> step.get("revision").asInt() + ":" + step.get("decision").asString())
        .toList();
  }

  private static JsonNode ok(HttpResponse<String> response) {
    assertEquals(200, response.statusCode(), response.body());
    return JSON.readTree(response.body());
  }

  private static void assertRejected(int status, String code, HttpResponse<String> response) {
    assertEquals(status, response.statusCode(), response.body());
    assertTrue(response.body().contains("\"code\":\"" + code + "\""), response.body());
  }
}
