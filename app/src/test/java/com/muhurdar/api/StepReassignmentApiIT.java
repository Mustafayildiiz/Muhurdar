package com.muhurdar.api;

import static org.junit.jupiter.api.Assertions.assertAll;
import static org.junit.jupiter.api.Assertions.assertEquals;

import com.muhurdar.job.ReassignmentJob;
import com.muhurdar.support.ChangeFixture;
import com.muhurdar.support.HttpTestClient;
import java.net.http.HttpResponse;
import java.util.List;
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

/** What happens to the open steps of an approver whose account is deactivated (docs/02). */
@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT)
@ActiveProfiles("test")
@Testcontainers
class StepReassignmentApiIT {

  @Container @ServiceConnection
  static final PostgreSQLContainer POSTGRES = new PostgreSQLContainer("postgres:17-alpine");

  private static final String PASSWORD = HttpTestClient.SEED_PASSWORD;

  @LocalServerPort private int port;

  @Autowired private JdbcTemplate jdbcTemplate;
  @Autowired private ReassignmentJob job;

  private HttpTestClient client;

  /** A change of emp1 in the CRM: mgr1 has approved, and it is the turn of its owner owner1. */
  private Long id;

  @BeforeEach
  void prepareRecord() throws Exception {
    client = new HttpTestClient(port);
    assertEquals(204, client.api("POST", "/api/test/reset", null, null).statusCode());
    id =
        new ChangeFixture(jdbcTemplate)
            .completeSystemChange("emp1", "Müşteri Yönetimi (CRM)", "LOW");
    assertEquals(200, act("submit", "emp1", version()).statusCode());
  }

  @Test
  @Tag("R3")
  @Tag("R7")
  void openStepGoesToAnotherOwnerAndTheApprovalsStay() throws Exception {
    assertEquals(200, act("approve", "mgr1", version()).statusCode());
    assertEquals(List.of("mgr1 APPROVED", "owner1 PENDING"), chain());
    long version = version();

    deactivate("owner1");

    assertAll(
        () -> assertEquals(List.of("mgr1 APPROVED", "owner2 PENDING"), chain()),
        () -> assertEquals("PENDING_APPROVAL", status()),
        () ->
            assertEquals(
                "admin1 owner1 owner2 " + id,
                jdbcTemplate.queryForObject(
                    "SELECT a.username || ' ' || f.username || ' ' || t.username || ' '"
                        + " || (l.new_value ->> 'changeId') FROM audit_logs l"
                        + " JOIN users a ON a.id = l.actor_id"
                        + " JOIN users f ON f.id = (l.new_value ->> 'fromApproverId')::bigint"
                        + " JOIN users t ON t.id = (l.new_value ->> 'toApproverId')::bigint"
                        + " WHERE l.action = 'STEP_REASSIGNED'",
                    String.class)));
    assertEquals(200, act("approve", "owner2", version).statusCode());
    assertEquals("APPROVED", status());
  }

  @Test
  void managerStepGoesUpTheHierarchy() throws Exception {
    deactivate("mgr1");

    assertEquals(List.of("dir1 PENDING", "owner1 PENDING"), chain());
  }

  @Test
  void decidedStepsAndClosedChainsAreLeftAlone() throws Exception {
    assertEquals(200, act("approve", "mgr1", version()).statusCode());
    assertEquals(200, act("approve", "owner1", version()).statusCode());

    deactivate("owner1");
    deactivate("mgr1");

    assertEquals(List.of("mgr1 APPROVED", "owner1 APPROVED"), chain());
    assertEquals(0, reassignments());
  }

  @Test
  void stepWaitsWhenNobodyIsSuitable() throws Exception {
    deactivate("owner2");

    deactivate("owner1");

    assertEquals(List.of("mgr1 PENDING", "owner1 PENDING"), chain());
    assertEquals(0, reassignments());
    assertEquals("PENDING_APPROVAL", status());
  }

  @Test
  @Tag("R7")
  void jobFindsAnApproverAsSoonAsThereIsOne() throws Exception {
    deactivate("owner2");
    deactivate("owner1");
    assertEquals(1, notifications("admin1"));

    job.run();
    assertEquals(List.of("mgr1 PENDING", "owner1 PENDING"), chain());
    assertEquals(1, notifications("admin1"), "told once, not every hour");
    assertEquals(0, reassignments());

    setActive("owner2", true);
    job.run();
    job.run();

    assertEquals(List.of("mgr1 PENDING", "owner2 PENDING"), chain());
    assertEquals(1, reassignments());
    assertEquals(1, notifications("owner2"));
    assertEquals(
        1,
        jdbcTemplate.queryForObject(
            "SELECT count(*) FROM audit_logs WHERE action = 'STEP_REASSIGNED'"
                + " AND actor_id IS NULL AND (new_value ->> 'system')::boolean",
            Integer.class));
    assertEquals(200, act("approve", "mgr1", version()).statusCode());
    assertEquals(200, act("approve", "owner2", version()).statusCode());
    assertEquals("APPROVED", status());
  }

  @Test
  void jobLeavesCancelledRecordsAlone() throws Exception {
    deactivate("owner2");
    deactivate("owner1");
    assertEquals(200, act("cancel", "emp1", version()).statusCode());
    setActive("owner2", true);

    job.run();

    assertEquals(0, reassignments());
  }

  private int notifications(String username) {
    return jdbcTemplate.queryForObject(
        "SELECT count(*) FROM notifications n JOIN users u ON u.id = n.user_id"
            + " WHERE u.username = ?",
        Integer.class,
        username);
  }

  private void deactivate(String username) throws Exception {
    setActive(username, false);
  }

  private void setActive(String username, boolean active) throws Exception {
    Long user =
        jdbcTemplate.queryForObject(
            "SELECT id FROM users WHERE username = ?", Long.class, username);
    HttpResponse<String> response =
        client.patchJson("/api/users/" + user, "admin1", PASSWORD, "{\"active\": " + active + "}");
    assertEquals(200, response.statusCode(), response.body());
  }

  private HttpResponse<String> act(String action, String user, long version) throws Exception {
    return client.postJson(
        "/api/changes/" + id + "/" + action, user, PASSWORD, "{\"version\": " + version + "}");
  }

  private long version() {
    return jdbcTemplate.queryForObject("SELECT version FROM changes WHERE id = ?", Long.class, id);
  }

  private String status() {
    return jdbcTemplate.queryForObject("SELECT status FROM changes WHERE id = ?", String.class, id);
  }

  private List<String> chain() {
    return jdbcTemplate.queryForList(
        "SELECT u.username || ' ' || s.decision FROM approval_steps s"
            + " JOIN users u ON u.id = s.approver_id WHERE s.change_id = ? ORDER BY s.step_order",
        String.class,
        id);
  }

  private int reassignments() {
    return jdbcTemplate.queryForObject(
        "SELECT count(*) FROM audit_logs WHERE action = 'STEP_REASSIGNED'", Integer.class);
  }
}
