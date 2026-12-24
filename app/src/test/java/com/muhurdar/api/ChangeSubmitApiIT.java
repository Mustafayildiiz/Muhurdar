package com.muhurdar.api;

import static org.junit.jupiter.api.Assertions.assertAll;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.muhurdar.support.ChangeFixture;
import com.muhurdar.support.HttpTestClient;
import java.net.http.HttpResponse;
import java.util.List;
import java.util.Map;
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

/** Submitting drafts through the REST API, with the people of docs/14. */
@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT)
@ActiveProfiles("test")
@Testcontainers
class ChangeSubmitApiIT {

  @Container @ServiceConnection
  static final PostgreSQLContainer POSTGRES = new PostgreSQLContainer("postgres:17-alpine");

  private static final JsonMapper JSON = JsonMapper.builder().build();
  private static final String PASSWORD = HttpTestClient.SEED_PASSWORD;
  private static final String ERP = "Muhasebe (ERP)";
  private static final String CRM = "Müşteri Yönetimi (CRM)";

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
  @Tag("R5")
  @Tag("R7")
  void submittedDraftWaitsForItsFirstApprover() throws Exception {
    Long id = fixture.completeSystemChange("emp1", CRM, "MEDIUM");

    JsonNode submitted = submitted(id, "emp1");

    JsonNode first = submitted.get("approvalSteps").get(0);
    Map<String, Object> revision =
        jdbcTemplate.queryForMap("SELECT * FROM change_revisions WHERE change_id = ?", id);
    JsonNode snapshot = JSON.readTree(revision.get("snapshot").toString());
    Map<String, Object> audit =
        jdbcTemplate.queryForMap("SELECT * FROM audit_logs ORDER BY id DESC LIMIT 1");
    assertAll(
        () -> assertEquals("PENDING_APPROVAL", submitted.get("status").asString()),
        () -> assertEquals(versionOf(id), submitted.get("version").asLong()),
        () -> assertEquals("[\"CANCEL\"]", submitted.get("allowedActions").toString()),
        () -> assertEquals(1, first.get("stepOrder").asInt()),
        () -> assertEquals("MANAGER", first.get("requiredRole").asString()),
        () -> assertEquals("PENDING", first.get("decision").asString()),
        () -> assertEquals(1, revision.get("revision")),
        () -> assertEquals("Bakım", snapshot.get("title").asString()),
        () -> assertEquals(CRM, snapshot.get("targetSystem").asString()),
        () -> assertEquals("Yedekten dön", snapshot.get("backoutPlan").asString()),
        () -> assertEquals("[\"Yedek alındı\"]", snapshot.get("checklist").toString()),
        () -> assertTrue(snapshot.get("plannedAt").isNull()),
        () -> assertEquals("CHANGE_SUBMITTED", audit.get("action")),
        () -> assertEquals("CHANGE", audit.get("entity_type")),
        () -> assertEquals(id, audit.get("entity_id")),
        () -> assertEquals(userId("emp1"), audit.get("actor_id")),
        () ->
            assertEquals(
                JSON.readTree(
                    "{\"revision\": 1, \"approverIds\": [%d, %d]}"
                        .formatted(userId("mgr1"), userId("owner1"))),
                JSON.readTree(audit.get("new_value").toString())));
  }

  @Test
  @Tag("R1")
  @Tag("R9")
  void peopleOfTheRecordAreReplacedInTheChain() throws Exception {
    assertEquals(List.of("mgr1", "owner1", "sec1"), chainOf("emp1", ERP, "HIGH"));
    finishAllSteps();
    assertEquals(List.of("dir1", "owner1", "sec1"), chainOf("mgr1", ERP, "HIGH"));
    finishAllSteps();
    assertEquals(List.of("mgr1", "owner2", "sec1"), chainOf("owner1", ERP, "HIGH"));
    finishAllSteps();
    assertEquals(List.of("mgr2", "owner1", "sec2"), chainOf("sec1", ERP, "HIGH"));
  }

  @Test
  void theRiskOfTheRecordDecidesOnTheSecurityStep() throws Exception {
    assertEquals(2, chainOf("emp1", CRM, "LOW").size());
    assertEquals(2, chainOf("emp1", CRM, "MEDIUM").size());
    assertEquals(3, chainOf("emp1", CRM, "HIGH").size());
  }

  @Test
  @Tag("R1")
  void accessRequestGoesToTheManagerOfTheTargetUser() throws Exception {
    // emp2 reports to mgr2, who has opened the request; owner2 owns the system.
    Long id = fixture.accessRequest("mgr2", "emp2", "HR.PAYROLL_EDIT");

    assertEquals(List.of("dir1", "owner2", "sec1"), approvers(submitted(id, "mgr2")));
  }

  @Test
  void securityStepGoesToThePersonWithTheFewestPendingSteps() throws Exception {
    Long other = fixture.systemChange("emp2", ERP);
    fixture.approvalStep(other, 1, "SECURITY", "sec1");
    assertEquals(List.of("mgr1", "owner1", "sec2"), chainOf("emp1", ERP, "HIGH"));

    // Both have one pending step now, so the username decides.
    assertEquals(List.of("mgr1", "owner1", "sec1"), chainOf("emp1", ERP, "HIGH"));

    // Decided steps are no workload.
    jdbcTemplate.update(
        "UPDATE approval_steps SET decision = 'APPROVED' WHERE change_id = ?", other);
    jdbcTemplate.update("UPDATE users SET active = FALSE WHERE username = 'sec2'");
    assertEquals(List.of("mgr1", "owner1", "sec1"), chainOf("emp1", ERP, "HIGH"));
  }

  @Test
  @Tag("R5")
  void incompleteDraftIsRejected() throws Exception {
    Long id = fixture.systemChange("emp1", ERP);
    HttpResponse<String> response = submit(id, "emp1", 0);
    assertRejected(422, "BACKOUT_PLAN_REQUIRED", response);
    assertEquals("[]", JSON.readTree(response.body()).get("errors").toString());

    set(id, "backout_plan = 'Yedekten dön'");
    assertRejected(422, "CHECKLIST_REQUIRED", submit(id, "emp1", 0));

    set(id, "checklist = '[\"Yedek alındı\"]'");
    HttpResponse<String> withoutSteps = submit(id, "emp1", 0);
    assertRejected(400, "VALIDATION_FAILED", withoutSteps);
    assertEquals(
        JSON.readTree("[{\"field\": \"steps\", \"code\": \"NOT_BLANK\"}]"),
        JSON.readTree(withoutSteps.body()).get("errors"));
    assertNothingSubmitted(id);
  }

  @Test
  @Tag("R9")
  void withoutASuitableApproverNothingIsStored() throws Exception {
    Long id = fixture.completeSystemChange("dir1", CRM, "LOW");

    assertRejected(422, "APPROVER_NOT_FOUND", submit(id, "dir1", 0));

    assertNothingSubmitted(id);
  }

  @Test
  void systemThatBecameRiskierStopsTheSubmission() throws Exception {
    Long id = fixture.completeSystemChange("emp1", CRM, "LOW");
    jdbcTemplate.update("UPDATE target_systems SET risk_level = 'HIGH' WHERE name = ?", CRM);

    assertRejected(422, "RISK_BELOW_FLOOR", submit(id, "emp1", 0));

    assertNothingSubmitted(id);
  }

  @Test
  void onlyTheRequesterSubmitsAndOnlyWithTheCurrentVersion() throws Exception {
    Long id = fixture.completeSystemChange("emp1", CRM, "LOW");

    assertRejected(403, "ACCESS_DENIED", submit(id, "mgr1", 0));
    assertRejected(404, "NOT_FOUND", submit(id, "emp2", 0));
    assertRejected(409, "CONCURRENT_MODIFICATION", submit(id, "emp1", 1));
    assertRejected(400, "VALIDATION_FAILED", client.postJson(path(id), "emp1", PASSWORD, "{}"));
    assertNothingSubmitted(id);

    long version = submitted(id, "emp1").get("version").asLong();
    assertRejected(409, "INVALID_STATE_TRANSITION", submit(id, "emp1", version));
  }

  @Test
  void onlyOneOfTwoParallelSubmissionsWins() throws Exception {
    for (int round = 0; round < 5; round++) {
      Long id = fixture.completeSystemChange("emp1", ERP, "HIGH");
      Callable<Integer> submission = () -> submit(id, "emp1", 0).statusCode();

      try (ExecutorService executor = Executors.newFixedThreadPool(2)) {
        List<Integer> statuses =
            executor.invokeAll(List.of(submission, submission)).stream()
                .map(Future::resultNow)
                .sorted()
                .toList();
        assertEquals(List.of(200, 409), statuses);
      }
      assertEquals(3, count("approval_steps", id));
      assertEquals(1, count("change_revisions", id));
    }
  }

  @Test
  void everyRevisionGetsItsOwnStepsAndSnapshot() throws Exception {
    Long id = fixture.completeSystemChange("emp1", CRM, "LOW");
    submitted(id, "emp1");
    // What a rejection does (#12).
    jdbcTemplate.update("UPDATE approval_steps SET decision = 'VOID' WHERE change_id = ?", id);
    jdbcTemplate.update("UPDATE changes SET status = 'DRAFT', revision = 2 WHERE id = ?", id);

    JsonNode again = submitted(id, "emp1");

    assertEquals(4, again.get("approvalSteps").size());
    assertEquals(2, again.get("approvalSteps").get(2).get("revision").asInt());
    assertEquals(2, count("change_revisions", id));
  }

  /** Takes the workload away, so that the username alone decides between equal people. */
  private void finishAllSteps() {
    jdbcTemplate.update("UPDATE approval_steps SET decision = 'APPROVED'");
  }

  private List<String> chainOf(String requester, String system, String risk) throws Exception {
    return approvers(submitted(fixture.completeSystemChange(requester, system, risk), requester));
  }

  private static List<String> approvers(JsonNode change) {
    return StreamSupport.stream(change.get("approvalSteps").spliterator(), false)
        .map(step -> step.get("approver").get("username").asString())
        .toList();
  }

  private JsonNode submitted(Long id, String user) throws Exception {
    HttpResponse<String> response = submit(id, user, versionOf(id));
    assertEquals(200, response.statusCode(), response.body());
    return JSON.readTree(response.body());
  }

  private HttpResponse<String> submit(Long id, String user, long version) throws Exception {
    return client.postJson(path(id), user, PASSWORD, "{\"version\": " + version + "}");
  }

  private static String path(Long id) {
    return "/api/changes/" + id + "/submit";
  }

  private void assertNothingSubmitted(Long id) {
    assertAll(
        () ->
            assertEquals(
                "DRAFT",
                jdbcTemplate.queryForObject(
                    "SELECT status FROM changes WHERE id = ?", String.class, id)),
        () -> assertEquals(0L, versionOf(id)),
        () -> assertEquals(0, count("approval_steps", id)),
        () -> assertEquals(0, count("change_revisions", id)),
        () ->
            assertEquals(
                0,
                jdbcTemplate.queryForObject(
                    "SELECT count(*) FROM audit_logs WHERE entity_type = 'CHANGE' "
                        + "AND entity_id = ?",
                    Integer.class,
                    id)));
  }

  private static void assertRejected(int status, String code, HttpResponse<String> response) {
    assertEquals(status, response.statusCode(), response.body());
    assertEquals(code, JSON.readTree(response.body()).get("code").asString());
  }

  private void set(Long id, String assignment) {
    jdbcTemplate.update(
        "UPDATE system_change_details SET " + assignment + " WHERE change_id = ?", id);
  }

  private Integer count(String table, Long changeId) {
    return jdbcTemplate.queryForObject(
        "SELECT count(*) FROM " + table + " WHERE change_id = ?", Integer.class, changeId);
  }

  private Long versionOf(Long id) {
    return jdbcTemplate.queryForObject("SELECT version FROM changes WHERE id = ?", Long.class, id);
  }

  private Long userId(String username) {
    return jdbcTemplate.queryForObject(
        "SELECT id FROM users WHERE username = ?", Long.class, username);
  }
}
