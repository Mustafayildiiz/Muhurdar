package com.muhurdar.api;

import static org.junit.jupiter.api.Assertions.assertAll;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.muhurdar.support.ChangeFixture;
import com.muhurdar.support.HttpTestClient;
import com.muhurdar.support.RowLock;
import java.net.http.HttpResponse;
import java.util.HashSet;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.Callable;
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

/**
 * Decisions and the approval inbox through the REST API, with the people of docs/14: mgr2 stands in
 * for mgr1 at the moment, and sec2 stood in for sec1 until yesterday.
 */
@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT)
@ActiveProfiles("test")
@Testcontainers
class ChangeDecisionApiIT {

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
  @Tag("R1")
  @Tag("R2")
  @Tag("R7")
  @Tag("R9")
  void differentPeopleApproveInTurnUntilTheRecordIsApproved() throws Exception {
    Long id = submitted("emp1", CRM, "LOW");

    assertRejected(409, "NOT_YOUR_TURN", approve(id, "owner1"));
    JsonNode afterFirst = decided(approve(id, "mgr1", "Uygun"));
    JsonNode afterLast = decided(approve(id, "owner1"));

    JsonNode first = afterFirst.get("approvalSteps").get(0);
    assertAll(
        () -> assertEquals("PENDING_APPROVAL", afterFirst.get("status").asString()),
        () -> assertEquals("APPROVED", first.get("decision").asString()),
        () -> assertEquals("mgr1", first.get("actedBy").get("username").asString()),
        () -> assertFalse(first.get("actedAsDelegate").asBoolean()),
        () -> assertEquals("Uygun", first.get("comment").asString()),
        () -> assertFalse(first.get("decidedAt").isNull()),
        () -> assertEquals("[]", afterFirst.get("allowedActions").toString()),
        () -> assertTrue(afterLast.get("version").asLong() > afterFirst.get("version").asLong()),
        () -> assertEquals("APPROVED", afterLast.get("status").asString()),
        () ->
            assertEquals(
                List.of("CHANGE_SUBMITTED", "STEP_APPROVED", "STEP_APPROVED", "CHANGE_APPROVED"),
                auditActions()));
    assertRejected(409, "INVALID_STATE_TRANSITION", approve(id, "owner1"));
  }

  @Test
  @Tag("R2")
  void onlyTheApproverOfTheStepDecides() throws Exception {
    Long id = submitted("emp1", ERP, "HIGH");

    assertRejected(403, "NOT_STEP_APPROVER", approve(id, "sec2"));
    assertRejected(403, "NOT_STEP_APPROVER", reject(id, "auditor1", "Hayır"));
    assertRejected(404, "NOT_FOUND", approve(id, "emp2"));
    assertRejected(404, "NOT_FOUND", approve(id, "admin1"));
    assertRejected(400, "VALIDATION_FAILED", decide(id, "approve", "mgr1", "{}"));
    assertRejected(400, "VALIDATION_FAILED", reject(id, "mgr1", "a\\u0000b"));
    assertUndecided(id);
  }

  @Test
  @Tag("R1")
  void nobodyApprovesTheirOwnRecord() throws Exception {
    Long own = submitted("emp1", CRM, "LOW");
    assertRejected(403, "SELF_APPROVAL_FORBIDDEN", approve(own, "emp1"));
    assertRejected(403, "SELF_APPROVAL_FORBIDDEN", reject(own, "emp1", "Vazgeçtim"));

    // The step belongs to mgr1, whose delegate asked for the record.
    Long asDelegate = submit(fixture.accessRequest("mgr2", "emp1", "HR.EMPLOYEE_VIEW"), "mgr2");
    assertEquals("mgr1", approverOf(asDelegate, 1));
    assertRejected(403, "SELF_APPROVAL_FORBIDDEN", approve(asDelegate, "mgr2"));
    assertUndecided(asDelegate);

    decided(approve(asDelegate, "mgr1"));
  }

  @Test
  @Tag("R1")
  void nobodyApprovesTheirOwnPermission() throws Exception {
    Long id = submit(fixture.accessRequest("emp1", "mgr2", "HR.EMPLOYEE_VIEW"), "emp1");
    assertEquals("dir1", approverOf(id, 1));
    delegate("dir1", "mgr2", "MANAGER");

    assertRejected(403, "SELF_APPROVAL_FORBIDDEN", approve(id, "mgr2"));
    assertUndecided(id);

    decided(approve(id, "dir1"));
  }

  @Test
  @Tag("R9")
  @Tag("R10")
  void onePersonDoesNotApproveTwoStepsEvenAsADelegate() throws Exception {
    jdbcTemplate.update(
        "INSERT INTO user_roles (user_id, role_id) VALUES ((SELECT id FROM users WHERE"
            + " username = 'mgr2'), (SELECT id FROM roles WHERE name = 'SYSTEM_OWNER'))");
    delegate("owner1", "mgr2", "SYSTEM_OWNER");
    Long id = submitted("emp1", CRM, "LOW");

    JsonNode first = decided(approve(id, "mgr2")).get("approvalSteps").get(0);

    assertAll(
        () -> assertEquals("mgr1", first.get("approver").get("username").asString()),
        () -> assertEquals("mgr2", first.get("actedBy").get("username").asString()),
        () -> assertTrue(first.get("actedAsDelegate").asBoolean()));
    assertRejected(409, "DUPLICATE_APPROVER", approve(id, "mgr2"));
    assertEquals("APPROVED", decided(approve(id, "owner1")).get("status").asString());
  }

  @Test
  @Tag("R2")
  @Tag("R10")
  void delegateWithoutTheRoleOfTheStepDecidesNothing() throws Exception {
    delegate("owner1", "mgr2", "SYSTEM_OWNER");
    Long id = submitted("emp1", CRM, "LOW");
    decided(approve(id, "mgr1"));

    assertRejected(403, "NOT_STEP_APPROVER", approve(id, "mgr2"));
    assertEquals(Set.of(), inboxIds("mgr2"));
  }

  @Test
  @Tag("R10")
  void endedDelegationNoLongerCounts() throws Exception {
    Long id = submitted("emp1", ERP, "HIGH");
    decided(approve(id, "mgr1"));
    decided(approve(id, "owner1"));
    assertEquals("sec1", approverOf(id, 3));

    assertRejected(403, "DELEGATION_EXPIRED", approve(id, "sec2"));

    delegate("sec1", "sec2", "SECURITY");
    assertEquals("APPROVED", decided(approve(id, "sec2")).get("status").asString());
  }

  @Test
  @Tag("R4")
  @Tag("R7")
  void rejectedRecordStartsOverAsANewRevision() throws Exception {
    Long id = submitted("emp1", ERP, "HIGH");
    decided(approve(id, "mgr1"));
    long version = versionOf(id);

    assertRejected(422, "REJECT_COMMENT_REQUIRED", reject(id, "owner1", " "));
    assertEquals(version, versionOf(id));
    JsonNode rejected = decided(reject(id, "owner1", "Plan eksik"));

    assertAll(
        () -> assertEquals("DRAFT", rejected.get("status").asString()),
        () -> assertEquals(2, rejected.get("revision").asInt()),
        () -> assertEquals(List.of("APPROVED", "REJECTED", "VOID"), decisions(rejected)),
        () ->
            assertEquals(
                "Plan eksik", rejected.get("approvalSteps").get(1).get("comment").asString()),
        () ->
            assertEquals(
                List.of(
                    "CHANGE_SUBMITTED",
                    "STEP_APPROVED",
                    "STEP_REJECTED",
                    "STEPS_VOIDED",
                    "CHANGE_RETURNED_TO_DRAFT"),
                auditActions()));

    submit(id, "emp1");

    assertRejected(409, "NOT_YOUR_TURN", approve(id, "owner1"));
    JsonNode again = decided(approve(id, "mgr1"));
    assertEquals(
        List.of("APPROVED", "REJECTED", "VOID", "APPROVED", "PENDING", "PENDING"),
        decisions(again));
  }

  @Test
  void secondDecisionHearsThatTheRecordHasChanged() throws Exception {
    Long id = submitted("emp1", CRM, "LOW");
    String stale = body(versionOf(id), null);
    decided(reject(id, "mgr1", "Plan eksik"));

    assertRejected(409, "CONCURRENT_MODIFICATION", decide(id, "approve", "mgr2", stale));
  }

  @Test
  @Tag("R7")
  @Tag("R10")
  void onlyOneOfTwoParallelDecisionsWins() throws Exception {
    for (int round = 0; round < 3; round++) {
      Long id = submitted("emp1", CRM, "LOW");
      long version = versionOf(id);
      Callable<HttpResponse<String>> approval =
          () -> decide(id, "approve", "mgr1", body(version, null));
      Callable<HttpResponse<String>> rejection =
          () -> decide(id, "reject", "mgr2", body(version, "Plan eksik"));

      List<HttpResponse<String>> responses =
          RowLock.overlap(jdbcTemplate, "changes", id, List.of(approval, rejection)).stream()
              .sorted((a, b) -> Integer.compare(a.statusCode(), b.statusCode()))
              .toList();

      assertEquals(200, responses.getFirst().statusCode());
      assertRejected(409, "CONCURRENT_MODIFICATION", responses.getLast());
      assertEquals(
          1,
          jdbcTemplate.queryForObject(
              "SELECT count(*) FROM audit_logs l JOIN approval_steps s ON s.id = l.entity_id"
                  + " WHERE l.action IN ('STEP_APPROVED', 'STEP_REJECTED') AND s.change_id = ?",
              Integer.class,
              id));
      assertEquals(
          1,
          jdbcTemplate.queryForObject(
              "SELECT count(*) FROM approval_steps WHERE change_id = ? AND acted_by_id IS NOT NULL",
              Integer.class,
              id));
    }
  }

  @Test
  void inboxHasTheShapeOfTheContract() throws Exception {
    Long id = submitted("emp1", CRM, "LOW");

    JsonNode own = inbox("mgr1").get("content").get(0);
    JsonNode delegated = inbox("mgr2").get("content").get(0);

    assertAll(
        () -> assertEquals(Set.of("change", "step", "asDelegateFor"), names(own)),
        () -> assertEquals(id, own.get("change").get("id").asLong()),
        () -> assertEquals(1, own.get("step").get("stepOrder").asInt()),
        () -> assertTrue(own.get("asDelegateFor").isNull()),
        () -> assertEquals("mgr1", delegated.get("asDelegateFor").get("username").asString()));
  }

  @Test
  void longestWaitingRecordComesFirst() throws Exception {
    Long older = submitted("emp1", CRM, "LOW");
    Long newer = submitted("emp1", CRM, "LOW");
    assertEquals(List.of(older, newer), List.copyOf(inboxIds("mgr1")));

    JsonNode page =
        JSON.readTree(
            client.api("GET", "/api/approvals/pending?page=1&size=1", "mgr1", PASSWORD).body());

    assertEquals(newer, page.get("content").get(0).get("change").get("id").asLong());
    assertEquals(2, page.get("totalElements").asInt());
  }

  /** The inbox is a query and the offered actions are code, so this keeps the two rules equal. */
  @Test
  @Tag("R1")
  @Tag("R2")
  @Tag("R9")
  @Tag("R10")
  void inboxHoldsExactlyTheRecordsThatOfferAnApproval() throws Exception {
    jdbcTemplate.update(
        "INSERT INTO user_roles (user_id, role_id) VALUES ((SELECT id FROM users WHERE"
            + " username = 'mgr2'), (SELECT id FROM roles WHERE name = 'SYSTEM_OWNER'))");
    delegate("owner1", "mgr2", "SYSTEM_OWNER");
    delegate("dir1", "mgr2", "MANAGER");
    Long decidedByDelegate = submitted("emp1", CRM, "LOW");
    decided(approve(decidedByDelegate, "mgr2"));
    // Goes to sec1, for whom sec2 no longer stands in.
    Long atSecurity = submitted("emp1", ERP, "HIGH");
    decided(approve(atSecurity, "mgr1"));
    decided(approve(atSecurity, "owner1"));
    Long fresh = submitted("emp1", ERP, "HIGH");
    Long rejected = submitted("emp1", CRM, "LOW");
    decided(reject(rejected, "mgr1", "Plan eksik"));
    Long secondRevision = submitted("emp1", CRM, "LOW");
    decided(approve(secondRevision, "mgr1"));
    decided(reject(secondRevision, "owner1", "Plan eksik"));
    submit(secondRevision, "emp1");
    Long byDelegate = submit(fixture.accessRequest("mgr2", "emp1", "HR.EMPLOYEE_VIEW"), "mgr2");
    Long forDelegate = submit(fixture.accessRequest("emp1", "mgr2", "HR.EMPLOYEE_VIEW"), "emp1");
    List<Long> ids =
        List.of(
            fresh,
            decidedByDelegate,
            atSecurity,
            rejected,
            secondRevision,
            byDelegate,
            forDelegate);

    for (String user : List.of("dir1", "mgr1", "mgr2", "owner1", "owner2", "sec1", "sec2")) {
      Set<Long> offered = new HashSet<>();
      for (Long id : ids) {
        HttpResponse<String> detail = client.api("GET", "/api/changes/" + id, user, PASSWORD);
        if (detail.statusCode() == 200
            && detail.body().contains("\"allowedActions\":[\"APPROVE\",\"REJECT\"")) {
          offered.add(id);
        }
      }
      assertEquals(offered, inboxIds(user), user);
    }
    assertEquals(Set.of(fresh, secondRevision), inboxIds("mgr2"));
    assertEquals(Set.of(fresh, secondRevision, byDelegate), inboxIds("mgr1"));
    assertEquals(Set.of(decidedByDelegate), inboxIds("owner1"));
    assertEquals(Set.of(forDelegate), inboxIds("dir1"));
    assertEquals(Set.of(atSecurity), inboxIds("sec1"));
    assertEquals(Set.of(), inboxIds("sec2"));
  }

  private Long submitted(String requester, String system, String risk) throws Exception {
    return submit(fixture.completeSystemChange(requester, system, risk), requester);
  }

  private Long submit(Long id, String requester) throws Exception {
    decided(decide(id, "submit", requester, body(versionOf(id), null)));
    return id;
  }

  private HttpResponse<String> approve(Long id, String user) throws Exception {
    return approve(id, user, null);
  }

  private HttpResponse<String> approve(Long id, String user, String comment) throws Exception {
    return decide(id, "approve", user, body(versionOf(id), comment));
  }

  private HttpResponse<String> reject(Long id, String user, String comment) throws Exception {
    return decide(id, "reject", user, body(versionOf(id), comment));
  }

  private HttpResponse<String> decide(Long id, String action, String user, String body)
      throws Exception {
    return client.postJson("/api/changes/" + id + "/" + action, user, PASSWORD, body);
  }

  private static String body(long version, String comment) {
    return comment == null
        ? "{\"version\": " + version + "}"
        : "{\"version\": " + version + ", \"comment\": \"" + comment + "\"}";
  }

  private static JsonNode decided(HttpResponse<String> response) {
    assertEquals(200, response.statusCode(), response.body());
    return JSON.readTree(response.body());
  }

  private static void assertRejected(int status, String code, HttpResponse<String> response) {
    assertEquals(status, response.statusCode(), response.body());
    assertEquals(code, JSON.readTree(response.body()).get("code").asString());
  }

  private void assertUndecided(Long id) {
    assertEquals(
        0,
        jdbcTemplate.queryForObject(
            "SELECT count(*) FROM approval_steps WHERE change_id = ? AND decision <> 'PENDING'",
            Integer.class,
            id));
  }

  private JsonNode inbox(String user) throws Exception {
    return decided(client.api("GET", "/api/approvals/pending", user, PASSWORD));
  }

  /** Record numbers of the inbox in their order. */
  private Set<Long> inboxIds(String user) throws Exception {
    Set<Long> ids = new LinkedHashSet<>();
    inbox(user).get("content").forEach(row -> ids.add(row.get("change").get("id").asLong()));
    return ids;
  }

  private void delegate(String from, String to, String role) {
    jdbcTemplate.update(
        "INSERT INTO delegations (from_user_id, to_user_id, role, starts_at, ends_at)"
            + " VALUES ((SELECT id FROM users WHERE username = ?),"
            + " (SELECT id FROM users WHERE username = ?), ?,"
            + " NOW() - INTERVAL '1 hour', NOW() + INTERVAL '1 day')",
        from,
        to,
        role);
  }

  private String approverOf(Long id, int stepOrder) {
    return jdbcTemplate.queryForObject(
        "SELECT u.username FROM approval_steps s JOIN users u ON u.id = s.approver_id"
            + " WHERE s.change_id = ? AND s.step_order = ?",
        String.class,
        id,
        stepOrder);
  }

  private static List<String> decisions(JsonNode change) {
    return StreamSupport.stream(change.get("approvalSteps").spliterator(), false)
        .map(step -> step.get("decision").asString())
        .toList();
  }

  private static Set<String> names(JsonNode node) {
    return Set.copyOf(node.properties().stream().map(Map.Entry::getKey).toList());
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
