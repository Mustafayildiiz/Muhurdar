package com.muhurdar.api;

import static org.junit.jupiter.api.Assertions.assertEquals;

import com.muhurdar.support.ChangeFixture;
import com.muhurdar.support.HttpTestClient;
import java.net.http.HttpResponse;
import java.util.List;
import org.junit.jupiter.api.BeforeEach;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.web.server.LocalServerPort;
import org.springframework.boot.testcontainers.service.connection.ServiceConnection;
import org.springframework.context.ApplicationContext;
import org.springframework.jdbc.core.JdbcTemplate;
import org.testcontainers.junit.jupiter.Container;
import org.testcontainers.junit.jupiter.Testcontainers;
import org.testcontainers.postgresql.PostgreSQLContainer;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;

/**
 * One attack for each fault of the fault lab, with the people of docs/14. Each returns the answer
 * to its last request; the subclasses say what that must be with and without the faults.
 */
@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT)
@Testcontainers
abstract class FaultAttacks {

  @Container @ServiceConnection
  static final PostgreSQLContainer POSTGRES = new PostgreSQLContainer("postgres:17-alpine");

  private static final JsonMapper JSON = JsonMapper.builder().build();
  private static final String PASSWORD = HttpTestClient.SEED_PASSWORD;
  private static final String CRM = "Müşteri Yönetimi (CRM)";

  @LocalServerPort private int port;

  @Autowired private JdbcTemplate jdbcTemplate;
  @Autowired protected ApplicationContext context;

  private HttpTestClient client;
  private ChangeFixture fixture;

  @BeforeEach
  void resetData() throws Exception {
    client = new HttpTestClient(port);
    fixture = new ChangeFixture(jdbcTemplate);
    assertEquals(204, client.api("POST", "/api/test/reset", null, null).statusCode());
  }

  /** R1: mgr2 stands in for mgr1, who has to approve what mgr2 has requested. */
  HttpResponse<String> approveOwnRecordAsDelegate() throws Exception {
    Long id = submit(fixture.accessRequest("mgr2", "emp1", "HR.EMPLOYEE_VIEW"), "mgr2");
    return act(id, "approve", "mgr2");
  }

  /** R2: owner1 decides before mgr1. */
  HttpResponse<String> approveBeforeOnesTurn() throws Exception {
    return act(
        submit(fixture.completeSystemChange("emp1", CRM, "LOW"), "emp1"), "approve", "owner1");
  }

  /** R4: emp1 edits the approved record and starts with the approvals of the old content. */
  HttpResponse<String> startWithApprovalsOfOldContent() throws Exception {
    Long id = submit(fixture.completeSystemChange("emp1", CRM, "LOW"), "emp1");
    ok(act(id, "approve", "mgr1"));
    ok(act(id, "approve", "owner1"));
    Long system =
        jdbcTemplate.queryForObject(
            "SELECT id FROM target_systems WHERE name = ?", Long.class, CRM);
    ok(
        client.putJson(
            "/api/changes/" + id,
            "emp1",
            PASSWORD,
            """
            {"title": "Bakım", "description": "Açıklama", "targetSystemId": %d,
             "steps": "Kimsenin onaylamadığı bir adım", "backoutPlan": "Yedekten dön",
             "checklist": ["Yedek alındı"], "riskLevel": "LOW", "version": %d}
            """
                .formatted(system, versionOf(id))));
    return act(id, "start", "emp1");
  }

  /** R8: two permissions that exclude each other are requested before either is granted. */
  HttpResponse<String> grantConflictingPermissionsOfTwoOpenRequests() throws Exception {
    Long vendors = submit(fixture.accessRequest("emp2", "emp2", "ERP.VENDOR_MANAGE"), "emp2");
    Long payments = submit(fixture.accessRequest("emp2", "emp2", "ERP.PAYMENT_APPROVE"), "emp2");
    HttpResponse<String> last = null;
    for (Long id : new Long[] {vendors, payments}) {
      for (String approver : approversOf(id)) {
        last = act(id, "approve", approver);
        ok(last);
      }
    }
    return last;
  }

  /** R10: sec2 stood in for sec1 until yesterday. */
  HttpResponse<String> approveWithAnExpiredDelegation() throws Exception {
    Long id = submit(fixture.completeSystemChange("emp1", CRM, "HIGH"), "emp1");
    ok(act(id, "approve", "mgr1"));
    ok(act(id, "approve", "owner1"));
    return act(id, "approve", "sec2");
  }

  static JsonNode ok(HttpResponse<String> response) {
    assertEquals(200, response.statusCode(), response.body());
    return JSON.readTree(response.body());
  }

  static void assertRefused(int status, String code, HttpResponse<String> response) {
    assertEquals(status, response.statusCode(), response.body());
    assertEquals(code, JSON.readTree(response.body()).get("code").asString());
  }

  private Long submit(Long id, String requester) throws Exception {
    ok(act(id, "submit", requester));
    return id;
  }

  private HttpResponse<String> act(Long id, String action, String username) throws Exception {
    return client.postJson(
        "/api/changes/" + id + "/" + action,
        username,
        PASSWORD,
        "{\"version\": " + versionOf(id) + "}");
  }

  private List<String> approversOf(Long id) {
    return jdbcTemplate.queryForList(
        "SELECT u.username FROM approval_steps s JOIN users u ON u.id = s.approver_id"
            + " WHERE s.change_id = ? ORDER BY s.step_order",
        String.class,
        id);
  }

  private Long versionOf(Long id) {
    return jdbcTemplate.queryForObject("SELECT version FROM changes WHERE id = ?", Long.class, id);
  }
}
