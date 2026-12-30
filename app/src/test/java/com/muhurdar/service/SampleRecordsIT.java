package com.muhurdar.service;

import static org.junit.jupiter.api.Assertions.assertAll;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.muhurdar.support.HttpTestClient;
import com.muhurdar.support.MutableClock;
import java.net.http.HttpResponse;
import java.sql.Timestamp;
import java.time.Duration;
import java.time.Instant;
import java.util.List;
import java.util.Map;
import java.util.TreeMap;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.function.Executable;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.boot.test.web.server.LocalServerPort;
import org.springframework.boot.testcontainers.service.connection.ServiceConnection;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Import;
import org.springframework.context.annotation.Primary;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.test.context.ActiveProfiles;
import org.testcontainers.junit.jupiter.Container;
import org.testcontainers.junit.jupiter.Testcontainers;
import org.testcontainers.postgresql.PostgreSQLContainer;

/** The public demo: its sample records, their nightly reset and what visitors cannot do. */
@SpringBootTest(
    webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT,
    // The second one is what the profile prod sets for the proxy of the hosting service.
    properties = {"muhurdar.demo.password=DemoTest1234", "server.forward-headers-strategy=native"})
@ActiveProfiles("demo")
@Import(SampleRecordsIT.ClockTestConfig.class)
@Testcontainers
class SampleRecordsIT {

  private static final String PASSWORD = "DemoTest1234";
  private static final String WITHOUT_BACKOUT =
      "EXISTS (SELECT 1 FROM system_change_details d WHERE d.change_id = c.id"
          + " AND d.backout_plan IS NULL)";

  @Container @ServiceConnection
  static final PostgreSQLContainer POSTGRES = new PostgreSQLContainer("postgres:17-alpine");

  @LocalServerPort private int port;

  @Autowired private MutableClock clock;
  @Autowired private SeedService seedService;
  @Autowired private JdbcTemplate jdbcTemplate;

  private HttpTestClient client;

  @BeforeEach
  void startNewRateLimitWindow() {
    client = new HttpTestClient(port);
    clock.advance(Duration.ofMinutes(1));
  }

  @Test
  void recordsAreThoseOfTheDocument() {
    assertRecords();
    assertAll(
        () -> assertEquals(1, count("changes c WHERE status = 'DRAFT' AND " + WITHOUT_BACKOUT)),
        () -> assertEquals(1, count("changes WHERE status = 'DRAFT' AND type = 'ACCESS_REQUEST'")),
        () ->
            assertEquals(
                1,
                count(
                    "changes WHERE status = 'APPROVED' AND planned_at < '" + clock.instant() + "'"),
                "planned date has passed"),
        () ->
            assertEquals(
                1,
                count(
                    "approval_steps s JOIN changes c ON c.id = s.change_id"
                        + " WHERE s.acted_as_delegate AND c.status = 'PENDING_APPROVAL'")),
        () ->
            assertEquals(
                1,
                count(
                    "approval_steps s JOIN changes c ON c.id = s.change_id"
                        + " WHERE s.added_by_risk_raise AND s.decision = 'PENDING'"
                        + " AND c.status = 'PENDING_APPROVAL'")),
        () -> assertEquals(2, count("changes WHERE revision = 2")),
        () ->
            assertEquals(
                List.of(
                    "ACCESS_REQUEST FAILED_ROLLED_BACK",
                    "ACCESS_REQUEST SUCCESS",
                    "ACCESS_REQUEST SUCCESS",
                    "ACCESS_REVOKE SUCCESS",
                    "SYSTEM_CHANGE FAILED_ROLLED_BACK",
                    "SYSTEM_CHANGE SUCCESS"),
                jdbcTemplate.queryForList(
                    "SELECT type || ' ' || outcome FROM changes WHERE status = 'CLOSED' ORDER BY 1",
                    String.class)),
        () ->
            assertEquals(
                List.of("APPROVED", "PENDING_APPROVAL"),
                jdbcTemplate.queryForList(
                    "SELECT new_value ->> 'fromStatus' FROM audit_logs"
                        + " WHERE action = 'CHANGE_CANCELLED' ORDER BY 1",
                    String.class)));
  }

  /** Every query finds the violations of a rule, independently of the services. */
  @Test
  @Tag("R1")
  @Tag("R2")
  @Tag("R3")
  @Tag("R5")
  @Tag("R6")
  @Tag("R7")
  @Tag("R8")
  @Tag("R9")
  @Tag("R10")
  @Tag("R11")
  void recordsKeepTheRules() {
    String decided = "s.decision IN ('APPROVED', 'REJECTED')";
    assertAll(
        none(
            "R1",
            "approval_steps s JOIN changes c ON c.id = s.change_id"
                + " LEFT JOIN access_request_details a ON a.change_id = c.id"
                + " WHERE s.acted_by_id IN (c.requester_id, a.target_user_id)"),
        none(
            "R2",
            "approval_steps s JOIN approval_steps e ON e.change_id = s.change_id"
                + " AND e.revision = s.revision AND e.step_order < s.step_order WHERE "
                + decided
                + " AND (e.decision <> 'APPROVED' OR e.decided_at > s.decided_at)"),
        none(
            "R3",
            "changes c WHERE type <> 'ACCESS_REVOKE'"
                + " AND status IN ('APPROVED', 'IN_PROGRESS', 'IMPLEMENTED', 'CLOSED')"
                + " AND (SELECT COUNT(*) FILTER (WHERE s.decision = 'APPROVED') = 0"
                + " OR COUNT(*) FILTER (WHERE s.decision <> 'APPROVED') > 0"
                + " FROM approval_steps s WHERE s.change_id = c.id AND s.revision = c.revision)"),
        none("R5", "changes c WHERE status <> 'DRAFT' AND " + WITHOUT_BACKOUT),
        none(
            "R6",
            "changes WHERE status IN ('IMPLEMENTED', 'CLOSED') AND (outcome IS NULL"
                + " OR (result_note IS NULL AND type <> 'ACCESS_REVOKE'))"),
        none(
            "R7: creation",
            "changes c WHERE NOT EXISTS (SELECT 1 FROM audit_logs a WHERE a.entity_type = 'CHANGE'"
                + " AND a.entity_id = c.id AND a.action = 'CHANGE_CREATED'"
                + " AND a.actor_id = c.requester_id AND a.created_at = c.created_at)"),
        none(
            "R7: decision",
            "approval_steps s WHERE "
                + decided
                + " AND NOT EXISTS (SELECT 1 FROM audit_logs a"
                + " WHERE a.entity_type = 'APPROVAL_STEP' AND a.entity_id = s.id"
                + " AND a.action = 'STEP_' || s.decision AND a.actor_id = s.acted_by_id"
                + " AND a.created_at = s.decided_at)"),
        none(
            "R8",
            "sod_rules r JOIN user_permissions a ON a.permission_id = r.permission_a_id"
                + " JOIN user_permissions b ON b.permission_id = r.permission_b_id"
                + " AND b.user_id = a.user_id"),
        none(
            "R9",
            "approval_steps s JOIN approval_steps o ON o.change_id = s.change_id"
                + " AND o.revision = s.revision AND o.id <> s.id"
                + " AND o.acted_by_id = s.acted_by_id"),
        none(
            "R10",
            "approval_steps s WHERE s.acted_by_id <> s.approver_id AND NOT EXISTS (SELECT 1"
                + " FROM delegations d WHERE d.from_user_id = s.approver_id"
                + " AND d.to_user_id = s.acted_by_id AND d.role = s.required_role"
                + " AND d.starts_at <= s.decided_at AND d.ends_at > s.decided_at)"),
        none(
            "R11",
            "user_permissions p JOIN changes c ON c.id = p.granted_by_change_id"
                + " WHERE p.valid_until > p.created_at + CASE c.risk_level"
                + " WHEN 'HIGH' THEN INTERVAL '30 days' ELSE INTERVAL '90 days' END"));
  }

  @Test
  void everythingHappenedInTheLastSixtyDays() {
    Timestamp now = Timestamp.from(clock.instant());
    Timestamp start = Timestamp.from(clock.instant().minus(Duration.ofDays(60)));
    for (String table : List.of("changes", "audit_logs", "notifications", "change_revisions")) {
      String column = table.equals("change_revisions") ? "submitted_at" : "created_at";
      assertEquals(
          0L,
          jdbcTemplate.queryForObject(
              "SELECT COUNT(*) FROM %s WHERE %s NOT BETWEEN ? AND ?".formatted(table, column),
              Long.class,
              start,
              now),
          table);
    }
    assertTrue(count("notifications WHERE read_at IS NULL") > 0);
    assertTrue(count("notifications WHERE read_at IS NOT NULL") > 0);
    // Whoever has the present step was told so.
    assertEquals(
        0,
        count(
            "approval_steps s JOIN changes c ON c.id = s.change_id AND c.revision = s.revision"
                + " WHERE s.decision = 'PENDING' AND NOT EXISTS (SELECT 1 FROM approval_steps e"
                + " WHERE e.change_id = s.change_id AND e.revision = s.revision"
                + " AND e.decision = 'PENDING' AND e.step_order < s.step_order)"
                + " AND NOT EXISTS (SELECT 1 FROM notifications n"
                + " WHERE n.change_id = c.id AND n.user_id = s.approver_id)"));
    assertNull(SecurityContextHolder.getContext().getAuthentication());
  }

  /** The reset runs at 03:00 in Istanbul; a visitor may start the application at any time. */
  @ParameterizedTest
  @ValueSource(
      strings = {
        "2027-01-01T00:00:00Z",
        "2027-02-28T20:59:59Z",
        "2027-02-28T21:00:00Z",
        "2028-03-01T09:00:00Z"
      })
  void resetWorksAtAnyTime(Instant moment) {
    clock.advance(Duration.between(clock.instant(), moment));

    seedService.resetAndSeed();

    assertRecords();
    assertEquals(0, count("audit_logs WHERE created_at > '" + moment + "'"));
  }

  @ParameterizedTest
  @CsvSource({"mgr1, false", "owner1, false", "sec1, false", "mgr2, true", "dir1, false"})
  void somethingWaitsForTheApproversOfTheDemo(String username, boolean asDelegate)
      throws Exception {
    HttpResponse<String> inbox = client.api("GET", "/api/approvals/pending", username, PASSWORD);

    assertEquals(200, inbox.statusCode());
    assertEquals(
        !username.equals("dir1"), !inbox.body().contains("\"totalElements\":0"), inbox.body());
    assertEquals(asDelegate, inbox.body().contains("\"asDelegateFor\":{"), inbox.body());
  }

  @Test
  void visitorsCannotChangeTheAccounts() throws Exception {
    Long emp1 =
        jdbcTemplate.queryForObject("SELECT id FROM users WHERE username = 'emp1'", Long.class);
    String user = "/api/users/" + emp1;

    for (HttpResponse<String> refused :
        List.of(
            client.patchJson(user, "admin1", PASSWORD, "{\"password\": \"NewPass12345\"}"),
            client.patchJson(user, "admin1", PASSWORD, "{\"fullName\": \"Başka Ad\"}"),
            client.patchJson(user, "admin1", PASSWORD, "{\"active\": false}"),
            client.postJson(user + "/roles", "admin1", PASSWORD, "{\"roles\": [\"ADMIN\"]}"))) {
      assertEquals(403, refused.statusCode(), refused.body());
      assertTrue(refused.body().contains("\"DEMO_ACCOUNT_LOCKED\""), refused.body());
    }
    assertEquals(200, client.api("GET", "/api/users/me", "emp1", PASSWORD).statusCode());
  }

  @Test
  void loginsAreCountedForEachVisitorBehindTheProxy() throws Exception {
    for (int i = 0; i < 20; i++) {
      assertEquals(200, loginFrom("203.0.113.7"));
    }

    assertEquals(429, loginFrom("203.0.113.7"));
    assertEquals(200, loginFrom("203.0.113.8"));
  }

  private int loginFrom(String address) throws Exception {
    return client
        .api("GET", "/api/users/me", "emp1", PASSWORD, "X-Forwarded-For", address)
        .statusCode();
  }

  private void assertRecords() {
    Map<String, Long> records = new TreeMap<>();
    jdbcTemplate.query(
        "SELECT status, COUNT(*) FROM changes GROUP BY status",
        row -> {
          records.put(row.getString(1), row.getLong(2));
        });
    assertEquals(
        Map.of(
            "DRAFT", 3L,
            "PENDING_APPROVAL", 5L,
            "APPROVED", 3L,
            "IN_PROGRESS", 2L,
            "IMPLEMENTED", 2L,
            "CLOSED", 6L,
            "CANCELLED", 2L),
        records);
  }

  private Executable none(String rule, String violations) {
    return () -> assertEquals(0, count(violations), rule);
  }

  private long count(String from) {
    return jdbcTemplate.queryForObject("SELECT COUNT(*) FROM " + from, Long.class);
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
