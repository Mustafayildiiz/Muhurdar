package com.muhurdar.api;

import static org.junit.jupiter.api.Assertions.assertAll;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.muhurdar.support.HttpTestClient;
import java.net.http.HttpResponse;
import java.util.List;
import java.util.Map;
import java.util.concurrent.Callable;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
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

/** Role assignment, target systems, permissions and SoD rules through the REST API. */
@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT)
@ActiveProfiles("test")
@Testcontainers
class AccessAdminApiIT {

  @Container @ServiceConnection
  static final PostgreSQLContainer POSTGRES = new PostgreSQLContainer("postgres:17-alpine");

  private static final JsonMapper JSON = JsonMapper.builder().build();
  private static final String PASSWORD = HttpTestClient.SEED_PASSWORD;
  private static final String SYSTEMS = "/api/systems";
  private static final String SOD_RULES = "/api/sod-rules";

  @LocalServerPort private int port;

  @Autowired private JdbcTemplate jdbcTemplate;

  private HttpTestClient client;

  @BeforeEach
  void resetData() throws Exception {
    client = new HttpTestClient(port);
    assertEquals(204, client.api("POST", "/api/test/reset", null, null).statusCode());
  }

  @Test
  @Tag("R7")
  void roleChangeTakesEffectAtOnceAndIsAudited() throws Exception {
    HttpResponse<String> response = setRoles("emp1", "\"SECURITY\", \"EMPLOYEE\"");

    assertEquals(200, response.statusCode(), response.body());
    assertEquals(
        "[\"EMPLOYEE\",\"SECURITY\"]", JSON.readTree(response.body()).get("roles").toString());
    assertEquals(200, client.api("GET", SOD_RULES, "emp1", PASSWORD).statusCode());
    assertAudit(
        "ROLES_CHANGED",
        "USER",
        userId("emp1"),
        "{\"roles\": [\"EMPLOYEE\"]}",
        "{\"roles\": [\"EMPLOYEE\", \"SECURITY\"]}");

    assertEquals(200, setRoles("emp1", "\"EMPLOYEE\", \"SECURITY\"").statusCode());
    assertEquals(1, count("audit_logs"), "an unchanged list is no change");
  }

  @ParameterizedTest
  @ValueSource(strings = {"MANAGER", "SYSTEM_OWNER", "SECURITY"})
  @Tag("R7")
  void adminCannotTakeAnApproverRole(String role) throws Exception {
    HttpResponse<String> response = setRoles("admin1", "\"ADMIN\", \"" + role + "\"");

    assertEquals(422, response.statusCode());
    assertEquals("ADMIN_SELF_APPROVER_ROLE", codeOf(response));
    assertEquals(
        List.of("ADMIN"),
        jdbcTemplate.queryForList(
            "SELECT r.name FROM user_roles ur JOIN roles r ON r.id = ur.role_id"
                + " WHERE ur.user_id = ?",
            String.class,
            userId("admin1")));
    assertEquals(0, count("audit_logs"));
  }

  @Test
  void adminMayTakeARoleThatApprovesNothing() throws Exception {
    assertEquals(200, setRoles("admin1", "\"ADMIN\", \"AUDITOR\"").statusCode());
  }

  @Test
  void invalidRoleListsAreRejected() throws Exception {
    for (String roles : List.of("", "null", "\"CEO\"")) {
      HttpResponse<String> response = setRoles("emp1", roles);
      assertEquals(400, response.statusCode(), roles);
      assertEquals("VALIDATION_FAILED", codeOf(response), roles);
    }
    jdbcTemplate.update("UPDATE users SET is_demo = TRUE WHERE username = 'emp1'");
    HttpResponse<String> demo = setRoles("emp1", "\"ADMIN\"");
    assertEquals(403, demo.statusCode());
    assertEquals("DEMO_ACCOUNT_LOCKED", codeOf(demo));
    assertEquals(404, post("/api/users/999999/roles", "{\"roles\": [\"ADMIN\"]}").statusCode());
    assertEquals(0, count("audit_logs"));
  }

  @Test
  void everyoneReadsTheSystemsWithTheirPermissions() throws Exception {
    HttpResponse<String> response = client.api("GET", SYSTEMS, "emp1", PASSWORD);

    assertEquals(200, response.statusCode());
    JsonNode systems = JSON.readTree(response.body());
    assertEquals(5, systems.size());
    JsonNode erp =
        systems
            .valueStream()
            .filter(system -> system.get("name").asString().equals("Muhasebe (ERP)"))
            .findFirst()
            .orElseThrow();
    assertEquals(
        JSON.readTree(
            """
            {"id": %d, "name": "Muhasebe (ERP)", "riskLevel": "HIGH",
             "owner": {"id": %d, "username": "owner1", "fullName": "Murat Çelik"},
             "permissions": [
               {"id": %d, "code": "ERP.INVOICE_CREATE", "riskLevel": "MEDIUM"},
               {"id": %d, "code": "ERP.PAYMENT_APPROVE", "riskLevel": "HIGH"},
               {"id": %d, "code": "ERP.REPORT_VIEW", "riskLevel": "LOW"},
               {"id": %d, "code": "ERP.VENDOR_MANAGE", "riskLevel": "HIGH"}]}
            """
                .formatted(
                    systemId("Muhasebe (ERP)"),
                    userId("owner1"),
                    permissionId("ERP.INVOICE_CREATE"),
                    permissionId("ERP.PAYMENT_APPROVE"),
                    permissionId("ERP.REPORT_VIEW"),
                    permissionId("ERP.VENDOR_MANAGE"))),
        erp);
  }

  @Test
  @Tag("R7")
  void systemIsCreatedChangedAndAudited() throws Exception {
    HttpResponse<String> created =
        post(SYSTEMS, system("Ödeme Servisi", userId("owner1"), "\"LOW\""));
    assertEquals(201, created.statusCode(), created.body());
    JsonNode system = JSON.readTree(created.body());
    Long id = system.get("id").asLong();
    assertEquals("owner1", system.get("owner").get("username").asString());
    assertEquals(0, system.get("permissions").size());
    assertAudit(
        "SYSTEM_CREATED",
        "TARGET_SYSTEM",
        id,
        null,
        "{\"name\": \"Ödeme Servisi\", \"ownerId\": %d, \"riskLevel\": \"LOW\"}"
            .formatted(userId("owner1")));

    HttpResponse<String> changed = patch(SYSTEMS + "/" + id, "{\"riskLevel\": \"HIGH\"}");
    assertEquals(200, changed.statusCode(), changed.body());
    assertEquals("Ödeme Servisi", JSON.readTree(changed.body()).get("name").asString());
    assertAudit(
        "SYSTEM_UPDATED",
        "TARGET_SYSTEM",
        id,
        "{\"riskLevel\": \"LOW\"}",
        "{\"riskLevel\": \"HIGH\"}");
  }

  @Test
  void invalidSystemsAreRejected() throws Exception {
    Long owner = userId("owner1");
    String erp = SYSTEMS + "/" + systemId("Muhasebe (ERP)");

    assertAll(
        () ->
            assertInvalid(
                "name", "DUPLICATE", post(SYSTEMS, system("Veri Ambarı", owner, "\"LOW\""))),
        () -> assertInvalid("name", "DUPLICATE", patch(erp, "{\"name\": \"Veri Ambarı\"}")),
        () -> assertInvalid("name", "NOT_BLANK", post(SYSTEMS, system(" ", owner, "\"LOW\""))),
        () -> assertInvalid("name", "PATTERN", patch(erp, "{\"name\": \" \"}")),
        () -> assertInvalid("riskLevel", "NOT_NULL", post(SYSTEMS, system("X", owner, "null"))),
        () ->
            assertInvalid(
                "ownerId", "NOT_FOUND", post(SYSTEMS, system("X", userId("emp1"), "\"LOW\""))),
        () -> assertInvalid("ownerId", "NOT_FOUND", patch(erp, "{\"ownerId\": 999999}")));
    assertEquals(404, patch(SYSTEMS + "/999999", "{\"name\": \"X\"}").statusCode());
    assertEquals(5, count("target_systems"));
    assertEquals(0, count("audit_logs"));
  }

  @Test
  @Tag("R7")
  void permissionIsDefinedOnceAndAudited() throws Exception {
    Long erp = systemId("Muhasebe (ERP)");
    String url = SYSTEMS + "/" + erp + "/permissions";
    String body = "{\"code\": \"ERP.BUDGET_EDIT\", \"riskLevel\": \"MEDIUM\"}";

    HttpResponse<String> created = post(url, body);

    assertEquals(201, created.statusCode(), created.body());
    JsonNode permission = JSON.readTree(created.body());
    assertEquals("ERP.BUDGET_EDIT", permission.get("code").asString());
    assertAudit(
        "PERMISSION_DEFINED",
        "PERMISSION",
        permission.get("id").asLong(),
        null,
        "{\"systemId\": %d, \"code\": \"ERP.BUDGET_EDIT\", \"riskLevel\": \"MEDIUM\"}"
            .formatted(erp));

    assertInvalid("code", "DUPLICATE", post(url, body));
    assertInvalid(
        "code", "PATTERN", post(url, "{\"code\": \"erp budget\", \"riskLevel\": \"LOW\"}"));
    assertEquals(404, post(SYSTEMS + "/999999/permissions", body).statusCode());
    assertEquals(1, count("audit_logs"));
  }

  @Test
  @Tag("R7")
  void samePairCannotBeAddedTwiceInAnyOrder() throws Exception {
    Long invoice = permissionId("ERP.INVOICE_CREATE");
    Long payment = permissionId("ERP.PAYMENT_APPROVE");

    assertInvalid("permissionBId", "DUPLICATE", post(SOD_RULES, rule(invoice, payment)));
    assertInvalid("permissionBId", "DUPLICATE", post(SOD_RULES, rule(payment, invoice)));
    assertInvalid("permissionBId", "SAME_PERMISSION", post(SOD_RULES, rule(payment, payment)));
    HttpResponse<String> unknown = post(SOD_RULES, rule(payment, 999999L));
    assertEquals(422, unknown.statusCode());
    assertEquals("PERMISSION_NOT_FOUND", codeOf(unknown));
    assertEquals(4, count("sod_rules"));
    assertEquals(0, count("audit_logs"));
  }

  @Test
  void parallelRequestsStoreAPairOnlyOnce() throws Exception {
    Long view = permissionId("CRM.CUSTOMER_VIEW");
    Long edit = permissionId("CRM.CUSTOMER_EDIT");

    for (int round = 0; round < 5; round++) {
      jdbcTemplate.update("DELETE FROM sod_rules WHERE permission_a_id IN (?, ?)", view, edit);

      List<Integer> statuses =
          inParallel(
              List.of(
                  () -> post(SOD_RULES, rule(view, edit)).statusCode(),
                  () -> post(SOD_RULES, rule(edit, view)).statusCode()));

      assertEquals(List.of(201, 400), statuses.stream().sorted().toList());
    }
  }

  @Test
  @Tag("R7")
  void ruleIsListedDeletedAndAudited() throws Exception {
    Long view = permissionId("CRM.CUSTOMER_VIEW");
    Long export = permissionId("CRM.EXPORT");
    HttpResponse<String> created = post(SOD_RULES, rule(view, export));
    assertEquals(201, created.statusCode(), created.body());
    JsonNode rule = JSON.readTree(created.body());
    Long id = rule.get("id").asLong();
    String content =
        "{\"permissionAId\": %d, \"permissionBId\": %d, \"description\": \"Dört göz\"}"
            .formatted(view, export);
    assertAudit("SOD_RULE_CREATED", "SOD_RULE", id, null, content);

    HttpResponse<String> list = client.api("GET", SOD_RULES, "auditor1", PASSWORD);
    assertEquals(200, list.statusCode());
    JsonNode rules = JSON.readTree(list.body());
    assertEquals(5, rules.size());
    assertEquals(rule, rules.get(0));

    String url = SOD_RULES + "/" + id;
    assertEquals(204, client.api("DELETE", url, "admin1", PASSWORD).statusCode());
    assertAudit("SOD_RULE_DELETED", "SOD_RULE", id, content, null);
    assertEquals(404, client.api("DELETE", url, "admin1", PASSWORD).statusCode());
  }

  private void assertInvalid(String field, String code, HttpResponse<String> response) {
    assertEquals(400, response.statusCode(), response.body());
    assertEquals("VALIDATION_FAILED", codeOf(response));
    assertEquals(
        JSON.readTree("[{\"field\": \"%s\", \"code\": \"%s\"}]".formatted(field, code)),
        JSON.readTree(response.body()).get("errors"));
  }

  /** Checks the latest audit event; the values are compared as JSON. */
  private void assertAudit(
      String action, String entityType, Long entityId, String oldValue, String newValue) {
    Map<String, Object> audit =
        jdbcTemplate.queryForMap("SELECT * FROM audit_logs ORDER BY id DESC LIMIT 1");
    assertAll(
        () -> assertEquals(action, audit.get("action")),
        () -> assertEquals(entityType, audit.get("entity_type")),
        () -> assertEquals(entityId, audit.get("entity_id")),
        () -> assertEquals(userId("admin1"), audit.get("actor_id")),
        () -> assertEquals(json(oldValue), json(audit.get("old_value"))),
        () -> assertEquals(json(newValue), json(audit.get("new_value"))));
  }

  private static JsonNode json(Object value) {
    return value == null ? null : JSON.readTree(value.toString());
  }

  private static String codeOf(HttpResponse<String> response) {
    return JSON.readTree(response.body()).get("code").asString();
  }

  private static String system(String name, Long ownerId, String risk) {
    return "{\"name\": \"%s\", \"ownerId\": %d, \"riskLevel\": %s}".formatted(name, ownerId, risk);
  }

  private static String rule(Long first, Long second) {
    return "{\"permissionAId\": %d, \"permissionBId\": %d, \"description\": \"Dört göz\"}"
        .formatted(first, second);
  }

  private HttpResponse<String> setRoles(String username, String roles) throws Exception {
    return post("/api/users/" + userId(username) + "/roles", "{\"roles\": [" + roles + "]}");
  }

  private HttpResponse<String> post(String path, String json) throws Exception {
    return client.postJson(path, "admin1", PASSWORD, json);
  }

  private HttpResponse<String> patch(String path, String json) throws Exception {
    return client.patchJson(path, "admin1", PASSWORD, json);
  }

  private static <T> List<T> inParallel(List<Callable<T>> calls) throws Exception {
    try (ExecutorService executor = Executors.newFixedThreadPool(calls.size())) {
      List<Future<T>> futures = executor.invokeAll(calls);
      assertTrue(futures.stream().allMatch(Future::isDone));
      return futures.stream().map(Future::resultNow).toList();
    }
  }

  private Integer count(String table) {
    return jdbcTemplate.queryForObject("SELECT count(*) FROM " + table, Integer.class);
  }

  private Long userId(String username) {
    return jdbcTemplate.queryForObject(
        "SELECT id FROM users WHERE username = ?", Long.class, username);
  }

  private Long systemId(String name) {
    return jdbcTemplate.queryForObject(
        "SELECT id FROM target_systems WHERE name = ?", Long.class, name);
  }

  private Long permissionId(String code) {
    return jdbcTemplate.queryForObject(
        "SELECT id FROM permissions WHERE code = ?", Long.class, code);
  }
}
