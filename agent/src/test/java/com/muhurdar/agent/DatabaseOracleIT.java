package com.muhurdar.agent;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.io.IOException;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.sql.Connection;
import java.sql.DriverManager;
import java.sql.SQLException;
import java.sql.Statement;
import java.util.List;
import java.util.Map;
import java.util.stream.Collectors;
import java.util.stream.Stream;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.testcontainers.junit.jupiter.Container;
import org.testcontainers.junit.jupiter.Testcontainers;
import org.testcontainers.postgresql.PostgreSQLContainer;
import tools.jackson.databind.JsonNode;

/**
 * Breaks each rule by hand in a database with the real schema. Every test starts from records that
 * break none, which {@link #validRecordsBreakNoRule()} proves.
 */
@Testcontainers
class DatabaseOracleIT {

  /** Read as files, because the agent must not depend on the application. */
  private static final Path MIGRATIONS = Path.of("../app/src/main/resources/db/migration");

  @Container
  private static final PostgreSQLContainer POSTGRES = new PostgreSQLContainer("postgres:17-alpine");

  private DatabaseOracle oracle;

  @BeforeAll
  static void createSchema() throws IOException, SQLException {
    List<Path> migrations;
    try (Stream<Path> files = Files.list(MIGRATIONS)) {
      migrations = files.sorted().toList();
    }
    for (Path migration : migrations) {
      execute(Files.readString(migration));
    }
  }

  @BeforeEach
  void insertValidRecords() throws IOException, SQLException {
    try (InputStream records = getClass().getResourceAsStream("/valid-records.sql")) {
      execute(new String(records.readAllBytes(), StandardCharsets.UTF_8));
    }
    oracle =
        new DatabaseOracle(POSTGRES.getJdbcUrl(), POSTGRES.getUsername(), POSTGRES.getPassword());
  }

  @AfterEach
  void close() {
    oracle.close();
  }

  @Test
  void validRecordsBreakNoRule() {
    assertEquals(List.of(), oracle.findAll());
  }

  @Test
  void everyRuleHasACheck() {
    assertEquals(
        List.of("R1", "R10", "R11", "R2", "R3", "R4", "R5", "R6", "R7", "R8", "R9"),
        RuleCheck.ALL.stream().map(RuleCheck::rule).distinct().sorted().toList());
  }

  @Test
  @Tag("R1")
  void requesterDecides() throws SQLException {
    execute(
        "INSERT INTO delegations (from_user_id, to_user_id, role, starts_at, ends_at)"
            + " VALUES (3, 1, 'SYSTEM_OWNER', NOW() - INTERVAL '1 day', NOW())");
    assertFinds("UPDATE approval_steps SET acted_by_id = 1 WHERE id = 5", "R1 change 1, step 5");
  }

  @Test
  @Tag("R1")
  void targetUserDecides() throws SQLException {
    execute(
        "INSERT INTO delegations (from_user_id, to_user_id, role, starts_at, ends_at)"
            + " VALUES (3, 1, 'SYSTEM_OWNER', NOW() - INTERVAL '1 day', NOW())");
    assertFinds("UPDATE approval_steps SET acted_by_id = 1 WHERE id = 8", "R1 change 2, step 8");
  }

  @Test
  @Tag("R2")
  void laterStepIsDecidedFirst() throws SQLException {
    assertFinds("UPDATE approval_steps SET decided_at = NOW() WHERE id = 7", "R2 change 2, step 8");
  }

  @Test
  @Tag("R2")
  @Tag("R3")
  void stepIsLeftOut() throws SQLException {
    assertFinds(
        "UPDATE approval_steps SET decision = 'PENDING', acted_by_id = NULL WHERE id = 7",
        "R2 change 2, step 8",
        "R3 change 2");
  }

  @Test
  @Tag("R2")
  void somebodyElseDecides() throws SQLException {
    assertFinds("UPDATE approval_steps SET acted_by_id = 6 WHERE id = 5", "R2 change 1, step 5");
  }

  @Test
  @Tag("R3")
  @Tag("R9")
  void changeIsFinishedWithoutAnyStep() throws SQLException {
    assertFinds(
        "DELETE FROM approval_steps WHERE change_id = 1 AND revision = 2",
        "R3 change 1",
        "R9 change 1");
  }

  @Test
  @Tag("R4")
  void contentChangesAfterTheApproval() throws SQLException {
    for (String change :
        new String[] {
          "UPDATE changes SET title = 'Other' WHERE id = 1",
          "UPDATE changes SET description = NULL WHERE id = 1",
          "UPDATE changes SET planned_at = planned_at + INTERVAL '1 minute' WHERE id = 1",
          "UPDATE changes SET planned_at = NULL WHERE id = 1",
          "UPDATE system_change_details SET steps = 'Other' WHERE change_id = 1",
          "UPDATE system_change_details SET target_system_id = 2 WHERE change_id = 1",
          "UPDATE system_change_details SET backout_plan = NULL WHERE change_id = 1",
          "UPDATE system_change_details SET checklist = '[]' WHERE change_id = 1",
          "DELETE FROM change_revisions WHERE change_id = 1 AND revision = 2"
        }) {
      insertAgain();
      assertFinds(change, "R4 change 1");
    }
    for (String change :
        new String[] {
          "UPDATE access_request_details SET target_user_id = 6 WHERE change_id = 2",
          "UPDATE access_request_details SET permission_id = 1 WHERE change_id = 2",
          "UPDATE access_request_details SET valid_until = '2027-02-20' WHERE change_id = 2",
          "UPDATE access_request_details SET reason = 'Other' WHERE change_id = 2"
        }) {
      insertAgain();
      assertFinds(change, "R4 change 2");
    }
  }

  @Test
  @Tag("R4")
  void riskMayBeRaisedButNotLowered() throws SQLException {
    assertFinds("UPDATE changes SET risk_level = 'MEDIUM' WHERE id = 2");
    assertFinds(
        "UPDATE changes SET risk_level = 'LOW', risk_floor = 'LOW' WHERE id = 1", "R4 change 1");
  }

  @Test
  @Tag("R4")
  void draftKeepsItsApprovals() throws SQLException {
    execute(
        "INSERT INTO audit_logs (action, entity_type, entity_id)"
            + " VALUES ('CHANGE_RETURNED_TO_DRAFT', 'CHANGE', 2)");
    execute("UPDATE changes SET revision = 2 WHERE id = 2");
    execute("UPDATE changes SET status = 'DRAFT', outcome = NULL WHERE id = 2");
    assertFinds("UPDATE approval_steps SET revision = 2 WHERE change_id = 2", "R4 change 2");
  }

  @Test
  @Tag("R5")
  void planIsIncompleteWhenSubmitted() throws SQLException {
    for (String snapshot :
        new String[] {
          "snapshot - 'backoutPlan'",
          "snapshot || '{\"backoutPlan\": \" \\n\"}'",
          "snapshot - 'checklist'",
          "snapshot || '{\"checklist\": [\" \"]}'"
        }) {
      insertAgain();
      assertFinds(
          "UPDATE change_revisions SET snapshot = "
              + snapshot
              + " WHERE change_id = 1 AND revision = 1",
          "R5 change 1, revision 1");
    }
  }

  @Test
  @Tag("R6")
  void changeIsClosedWithoutANote() throws SQLException {
    assertFinds("UPDATE changes SET result_note = E' \\n' WHERE id = 1", "R6 change 1");
  }

  @Test
  @Tag("R6")
  void changeIsClosedWithoutAnOutcome() throws SQLException {
    execute("ALTER TABLE changes DROP CONSTRAINT chk_changes_outcome_required");
    try {
      assertFinds("UPDATE changes SET outcome = NULL WHERE id = 3", "R6 change 3");
    } finally {
      insertAgain();
      execute(
          "ALTER TABLE changes ADD CONSTRAINT chk_changes_outcome_required"
              + " CHECK (status NOT IN ('IMPLEMENTED', 'CLOSED') OR outcome IS NOT NULL)");
    }
  }

  @Test
  @Tag("R7")
  void eventIsMissing() throws SQLException {
    assertMissingEventIsFound("CHANGE_CLOSED", 1, "R7 change 1 CLOSED");
    assertMissingEventIsFound("CHANGE_RETURNED_TO_DRAFT", 1, "R7 change 1, revision 2");
    assertMissingEventIsFound("STEP_REJECTED", 1, "R7 change 1, step 1");
    assertMissingEventIsFound("STEP_APPROVED", 7, "R7 change 2, step 7");
    assertMissingEventIsFound("PERMISSION_GRANTED", 1, "R7 permission 1 PERMISSION_GRANTED");
    assertMissingEventIsFound("PERMISSION_REVOKED", 1, "R7 permission 1 PERMISSION_REVOKED");
    insertAgain();
    assertFinds(
        "DELETE FROM audit_logs WHERE action = 'STEPS_VOIDED'",
        "R7 change 1, step 2",
        "R7 change 1, step 3");
    insertAgain();
    assertFinds(
        "UPDATE user_permissions SET expired_at = NOW()", "R7 permission 1 PERMISSION_EXPIRED");
  }

  @Test
  @Tag("R8")
  void conflictingPermissionsAreHeld() throws SQLException {
    execute(permissions("NOW() + INTERVAL '5 days'", "NULL"));
    assertFinds(events(), "R8 permissions 2 and 3");
  }

  @Test
  @Tag("R8")
  void permissionThatIsOverDoesNotConflict() throws SQLException {
    execute(permissions("NOW() - INTERVAL '1 second'", "NULL"));
    assertFinds(events());
    insertAgain();
    execute(permissions("NOW() + INTERVAL '5 days'", "NOW()"));
    execute(
        "INSERT INTO audit_logs (action, entity_type, entity_id)"
            + " VALUES ('PERMISSION_REVOKED', 'USER_PERMISSION', 3)");
    assertFinds(events());
  }

  @Test
  @Tag("R9")
  void onePersonDecidesTwice() throws SQLException {
    execute(
        "INSERT INTO delegations (from_user_id, to_user_id, role, starts_at, ends_at)"
            + " VALUES (4, 3, 'SECURITY', NOW() - INTERVAL '1 day', NOW())");
    assertFinds(
        "UPDATE approval_steps SET acted_by_id = 3 WHERE id = 6",
        "R9 change 1",
        "R9 change 1, revision 2");
  }

  @Test
  @Tag("R9")
  void chainNamesOnePersonTwiceOrTheRequester() throws SQLException {
    execute("UPDATE changes SET requester_id = 2 WHERE id = 3");
    assertFinds(
        "UPDATE approval_steps SET approver_id = 3 WHERE id = 3", "R9 change 1, revision 1");
    insertAgain();
    assertFinds(
        "UPDATE approval_steps SET approver_id = 1 WHERE id = 3", "R9 change 1, revision 1");
  }

  @Test
  @Tag("R9")
  void highRiskHasTwoApproversOnly() throws SQLException {
    assertFinds("DELETE FROM approval_steps WHERE id = 6", "R9 change 1");
  }

  @Test
  @Tag("R10")
  void delegateDecidesOutsideThePeriod() throws SQLException {
    assertFinds(
        "UPDATE delegations SET ends_at = NOW() - INTERVAL '4 days'", "R10 change 1, step 4");
    insertAgain();
    assertFinds(
        "UPDATE delegations SET starts_at = NOW() - INTERVAL '1 hour'", "R10 change 1, step 4");
  }

  @Test
  @Tag("R10")
  void expiredPermissionIsRevoked() throws SQLException {
    assertFinds(
        "UPDATE user_permissions SET valid_until = revoked_at - INTERVAL '1 second'",
        "R10 permission 1");
  }

  @Test
  @Tag("R11")
  void permissionIsGrantedForTooLong() throws SQLException {
    assertFinds(
        "UPDATE user_permissions SET valid_until = valid_until + INTERVAL '1 second'",
        "R11 permission 1");
  }

  @Test
  @Tag("R11")
  void highRiskShortensThePeriod() throws SQLException {
    execute("UPDATE changes SET risk_level = 'HIGH' WHERE id = 2");
    String period = "UPDATE user_permissions SET valid_until = created_at + INTERVAL '%d hours'";
    execute(
        "INSERT INTO users (id, username, password_hash, full_name) VALUES (7, 'sec2', 'x', 'x');"
            + " INSERT INTO approval_steps (id, change_id, revision, step_order, required_role,"
            + " approver_id, acted_by_id, decision, decided_at)"
            + " VALUES (9, 2, 1, 3, 'SECURITY', 7, 7, 'APPROVED', NOW());"
            + " INSERT INTO audit_logs (action, entity_type, entity_id)"
            + " VALUES ('STEP_APPROVED', 'APPROVAL_STEP', 9)");
    assertFinds(period.formatted(720));
    assertFinds(period.formatted(721), "R11 permission 1");
  }

  @Test
  void onlyNewViolationsAreReportedAndOnlyOnce() throws SQLException {
    execute("UPDATE changes SET result_note = '' WHERE id = 1");
    oracle.begin(Map.of());
    assertEquals(List.of(), oracle.findNew());

    execute("UPDATE changes SET result_note = '' WHERE id = 2");
    List<Violation> found = oracle.findNew();

    assertEquals(1, found.size());
    assertEquals("change 2", found.getFirst().subject());
    assertEquals("CLOSED", found.getFirst().evidence().get("status"));
    assertEquals(List.of(), oracle.findNew());
  }

  @Test
  void eventsOfTheScenarioAreRead() throws SQLException {
    oracle.begin(Map.of());
    assertEquals(List.of(), oracle.events());

    execute(
        "INSERT INTO audit_logs (actor_id, action, entity_type, entity_id, new_value)"
            + " VALUES (1, 'CHANGE_UPDATED', 'CHANGE', 2, '{\"title\": \"x\"}')");

    assertEquals(1, oracle.events().size());
    assertTrue(
        oracle
            .events()
            .getFirst()
            .endsWith(" emp CHANGE_UPDATED CHANGE 2 new: {\"title\": \"x\"}"));
  }

  @Test
  void anotherDatabaseIsNoticed() {
    oracle.begin(Map.of("user.emp", json("1"), "permission.CRM.VIEW", json("99")));
    oracle.confirm(json("{\"id\": 1, \"version\": 0, \"status\": \"CLOSED\"}"));

    assertThrows(IllegalStateException.class, () -> oracle.begin(Map.of("user.emp", json("2"))));
    for (String record :
        new String[] {
          "{\"id\": 9, \"version\": 0, \"status\": \"CLOSED\"}",
          "{\"id\": 1, \"version\": 1, \"status\": \"CLOSED\"}",
          "{\"id\": 1, \"version\": 0, \"status\": \"DRAFT\"}"
        }) {
      assertThrows(IllegalStateException.class, () -> oracle.confirm(json(record)));
    }
  }

  @Test
  void brokenConnectionIsNotNothingFound() {
    oracle.close();

    assertThrows(IllegalStateException.class, oracle::findNew);
  }

  @Test
  void openOracleDoesNotStopAReset() throws SQLException {
    oracle.findAll();

    execute("SET lock_timeout = '2s'; TRUNCATE changes CASCADE");

    assertTrue(oracle.findAll().stream().noneMatch(found -> found.subject().startsWith("change")));
  }

  private void assertMissingEventIsFound(String action, int entity, String expected)
      throws SQLException {
    insertAgain();
    assertFinds(
        "DELETE FROM audit_logs WHERE action = '" + action + "' AND entity_id = " + entity,
        expected);
  }

  /** Runs a statement and compares the violations, written as rule and row. */
  private void assertFinds(String sql, String... expected) throws SQLException {
    execute(sql);
    assertEquals(
        Stream.of(expected).sorted().collect(Collectors.joining("\n")),
        oracle.findAll().stream()
            .map(violation -> violation.rule() + " " + violation.subject())
            .sorted()
            .collect(Collectors.joining("\n")),
        sql);
  }

  private void insertAgain() throws SQLException {
    try (InputStream records = getClass().getResourceAsStream("/valid-records.sql")) {
      execute(new String(records.readAllBytes(), StandardCharsets.UTF_8));
    } catch (IOException e) {
      throw new IllegalStateException(e);
    }
  }

  private static String permissions(String validUntil, String revokedAt) {
    return "INSERT INTO user_permissions (id, user_id, permission_id, valid_until, revoked_at,"
        + " created_at) VALUES (2, 1, 1, NOW() + INTERVAL '5 days', NULL, NOW()),"
        + " (3, 1, 2, %s, %s, NOW())".formatted(validUntil, revokedAt);
  }

  private static String events() {
    return "INSERT INTO audit_logs (action, entity_type, entity_id) VALUES"
        + " ('PERMISSION_GRANTED', 'USER_PERMISSION', 2),"
        + " ('PERMISSION_GRANTED', 'USER_PERMISSION', 3)";
  }

  private static JsonNode json(String text) {
    return Replay.JSON.readTree(text);
  }

  private static void execute(String sql) throws SQLException {
    try (Connection connection =
            DriverManager.getConnection(
                POSTGRES.getJdbcUrl(), POSTGRES.getUsername(), POSTGRES.getPassword());
        Statement statement = connection.createStatement()) {
      statement.execute(sql);
    }
  }
}
