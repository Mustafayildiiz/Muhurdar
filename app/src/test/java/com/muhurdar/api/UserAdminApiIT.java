package com.muhurdar.api;

import static org.junit.jupiter.api.Assertions.assertAll;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.muhurdar.support.HttpTestClient;
import java.io.IOException;
import java.net.URLEncoder;
import java.net.http.HttpResponse;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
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

/** User management through the REST API against the seeded hierarchy (docs/14-seed-data.md). */
@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT)
@ActiveProfiles("test")
@Testcontainers
class UserAdminApiIT {

  @Container @ServiceConnection
  static final PostgreSQLContainer POSTGRES = new PostgreSQLContainer("postgres:17-alpine");

  private static final JsonMapper JSON = JsonMapper.builder().build();
  private static final String PASSWORD = HttpTestClient.SEED_PASSWORD;
  private static final String NEW_PASSWORD = "Yeniparola1";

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
  void adminCreatesAUserWhoCanSignIn() throws Exception {
    HttpResponse<String> response = create("ece.yildirim", idOf("mgr1"));

    assertEquals(201, response.statusCode(), response.body());
    JsonNode user = JSON.readTree(response.body());
    assertAll(
        () -> assertEquals("ece.yildirim", user.get("username").asString()),
        () -> assertEquals("Ece Yıldırım", user.get("fullName").asString()),
        () -> assertEquals("mgr1", user.get("manager").get("username").asString()),
        () -> assertEquals("[\"EMPLOYEE\"]", user.get("roles").toString()),
        () -> assertTrue(user.get("active").asBoolean()),
        () -> assertFalse(user.get("isDemo").asBoolean()),
        () -> assertFalse(response.body().contains("assword")));
    assertEquals(
        200, client.api("GET", "/api/users/me", "ece.yildirim", NEW_PASSWORD).statusCode());

    Map<String, Object> audit = lastAudit();
    assertEquals("USER_CREATED", audit.get("action"));
    assertEquals(user.get("id").asLong(), audit.get("entity_id"));
    assertEquals(idOf("admin1"), audit.get("actor_id"));
    assertEquals(
        JSON.readTree(
            """
            {"username": "ece.yildirim", "fullName": "Ece Yıldırım", "managerId": %d,
             "roles": ["EMPLOYEE"], "locale": "en", "active": true}
            """
                .formatted(idOf("mgr1"))),
        JSON.readTree(audit.get("new_value").toString()));
  }

  @ParameterizedTest(name = "{0} {1}")
  @CsvSource({
    "emp1, 403, 403",
    "mgr1, 403, 403",
    "owner1, 403, 403",
    "sec1, 200, 403",
    "auditor1, 200, 403"
  })
  @Tag("R7")
  void othersCannotManageUsersAndOnlyOversightRolesSeeTheList(
      String username, int listStatus, int writeStatus) throws Exception {
    Long emp2 = idOf("emp2");

    assertEquals(listStatus, client.api("GET", "/api/users", username, PASSWORD).statusCode());
    assertEquals(
        writeStatus,
        client.postJson("/api/users", username, PASSWORD, newUser("yeni", null)).statusCode());
    HttpResponse<String> patch =
        client.patchJson("/api/users/" + emp2, username, PASSWORD, "{\"active\": false}");
    assertEquals(writeStatus, patch.statusCode());
    assertEquals("ACCESS_DENIED", codeOf(patch));
    assertEquals(0, count("SELECT count(*) FROM audit_logs"));
    assertEquals(1, count("SELECT count(*) FROM users WHERE username = 'emp2' AND active"));
  }

  @ParameterizedTest(name = "{0} under {1}")
  @CsvSource({"mgr1, mgr1", "mgr1, emp1", "dir1, emp1", "dir1, mgr2"})
  void cyclicHierarchyIsRejected(String username, String newManager) throws Exception {
    Object managerBefore = managerOf(username);

    HttpResponse<String> response = setManager(username, idOf(newManager));

    assertEquals(422, response.statusCode());
    assertEquals("MANAGER_CYCLE", codeOf(response));
    assertEquals(managerBefore, managerOf(username));
    assertEquals(0, count("SELECT count(*) FROM audit_logs"));
  }

  @Test
  void parallelManagerChangesCannotBuildACycleTogether() throws Exception {
    for (int round = 0; round < 10; round++) {
      jdbcTemplate.update(
          "UPDATE users SET manager_id = NULL WHERE username IN ('owner1', 'owner2')");

      List<HttpResponse<String>> responses =
          inParallel(
              List.of(
                  () -> setManager("owner1", idOf("owner2")),
                  () -> setManager("owner2", idOf("owner1"))));

      assertEquals(
          List.of(200, 422),
          responses.stream().map(HttpResponse::statusCode).sorted().toList(),
          "round " + round);
    }
  }

  @Test
  void parallelCreationsOfOneUsernameGiveOneUser() throws Exception {
    List<Callable<HttpResponse<String>>> calls = new ArrayList<>();
    for (int i = 0; i < 4; i++) {
      calls.add(() -> create("ayni.ad", null));
    }

    List<Integer> statuses = inParallel(calls).stream().map(HttpResponse::statusCode).toList();

    assertEquals(List.of(201, 409, 409, 409), statuses.stream().sorted().toList());
    HttpResponse<String> late = create("ayni.ad", null);
    assertEquals("USERNAME_TAKEN", codeOf(late));
  }

  @Test
  void managerIsKeptWhenMissingAndRemovedWhenNull() throws Exception {
    assertEquals(200, patch("emp1", "{\"fullName\": \"Can Yıldız\"}").statusCode());
    assertEquals(idOf("mgr1"), managerOf("emp1"));

    HttpResponse<String> removed = patch("emp1", "{\"managerId\": null}");
    assertEquals(200, removed.statusCode());
    assertTrue(JSON.readTree(removed.body()).get("manager").isNull());
    assertEquals(null, managerOf("emp1"));
    assertEquals("{\"managerId\": null}", lastAudit().get("new_value").toString());
  }

  @Test
  void demoAccountCannotBeChanged() throws Exception {
    jdbcTemplate.update("UPDATE users SET is_demo = TRUE WHERE username = 'emp1'");

    for (String body :
        List.of(
            "{\"fullName\": \"Başka Ad\"}",
            "{\"managerId\": null}",
            "{\"active\": false}",
            "{\"password\": \"" + NEW_PASSWORD + "\"}",
            "{}")) {
      HttpResponse<String> response = patch("emp1", body);
      assertEquals(403, response.statusCode(), body);
      assertEquals("DEMO_ACCOUNT_LOCKED", codeOf(response), body);
    }
    assertEquals(0, count("SELECT count(*) FROM audit_logs"));
    assertEquals(200, client.api("GET", "/api/users/me", "emp1", PASSWORD).statusCode());
  }

  @Test
  @Tag("R7")
  void deactivatedUserCannotSignInUntilActivatedAgain() throws Exception {
    assertEquals(200, patch("emp1", "{\"active\": false}").statusCode());
    assertEquals("USER_DEACTIVATED", lastAudit().get("action"));
    HttpResponse<String> denied = client.api("GET", "/api/users/me", "emp1", PASSWORD);
    assertEquals("USER_INACTIVE", codeOf(denied));

    assertEquals(200, patch("emp1", "{\"active\": true}").statusCode());
    assertEquals("USER_ACTIVATED", lastAudit().get("action"));
    assertEquals(200, client.api("GET", "/api/users/me", "emp1", PASSWORD).statusCode());
  }

  @Test
  @Tag("R7")
  void newPasswordWorksAndNeverReachesTheAuditLog() throws Exception {
    assertEquals(200, patch("emp1", "{\"password\": \"" + NEW_PASSWORD + "\"}").statusCode());

    assertEquals(200, client.api("GET", "/api/users/me", "emp1", NEW_PASSWORD).statusCode());
    assertEquals("USER_UPDATED", lastAudit().get("action"));
    assertEquals("{\"passwordChanged\": true}", lastAudit().get("new_value").toString());
    assertEquals(
        0,
        count("SELECT count(*) FROM audit_logs WHERE concat(old_value, new_value) LIKE '%$2a$%'"));
  }

  @Test
  void updateKeepsTheFailedLoginCounter() throws Exception {
    assertEquals(401, client.api("GET", "/api/users/me", "emp1", "wrong").statusCode());

    assertEquals(200, patch("emp1", "{\"fullName\": \"Can Yıldız\"}").statusCode());

    assertEquals(
        1,
        count(
            "SELECT failed_login_count FROM users"
                + " WHERE username = 'emp1' AND first_failed_login_at IS NOT NULL"));
  }

  @Test
  void adminCanEditTheOwnAccount() throws Exception {
    assertEquals(200, patch("admin1", "{\"fullName\": \"Onur Kurtoğlu\"}").statusCode());

    assertEquals(idOf("admin1"), lastAudit().get("actor_id"));
  }

  @ParameterizedTest(name = "{0} -> {2}")
  @CsvSource(
      delimiter = ';',
      value = {
        "{\"username\": \"Buyuk.Harf\"}; 400; VALIDATION_FAILED; username",
        "{\"username\": \" \"}; 400; VALIDATION_FAILED; username",
        "{\"fullName\": \"  \"}; 400; VALIDATION_FAILED; fullName",
        "{\"fullName\": \"a\\u0000b\"}; 400; VALIDATION_FAILED; fullName",
        "{\"password\": null}; 400; VALIDATION_FAILED; password",
        "{\"password\": \"kisa1\"}; 422; WEAK_PASSWORD; ",
        "{\"roles\": []}; 400; VALIDATION_FAILED; roles",
        "{\"roles\": [\"BOSS\"]}; 400; VALIDATION_FAILED; ",
        "{\"locale\": \"de\"}; 400; VALIDATION_FAILED; locale",
        "{\"managerId\": 999999}; 400; VALIDATION_FAILED; managerId",
        "{\"username\": \"emp1\"}; 409; USERNAME_TAKEN; "
      })
  void invalidNewUserIsRejected(String change, int status, String code, String field)
      throws Exception {
    long usersBefore = count("SELECT count(*) FROM users");
    ObjectNode body = (ObjectNode) JSON.readTree(newUser("yeni", null));
    body.setAll((ObjectNode) JSON.readTree(change));

    HttpResponse<String> response =
        client.postJson("/api/users", "admin1", PASSWORD, body.toString());

    assertEquals(status, response.statusCode(), response.body());
    assertEquals(code, codeOf(response));
    JsonNode errors = JSON.readTree(response.body()).get("errors");
    if (field == null) {
      assertTrue(errors.isEmpty(), errors.toString());
    } else {
      assertEquals(field, errors.get(0).get("field").asString());
    }
    assertEquals(usersBefore, count("SELECT count(*) FROM users"));
  }

  @Test
  void invalidUpdateIsRejected() throws Exception {
    assertEquals("VALIDATION_FAILED", codeOf(patch("emp1", "{\"fullName\": \"  \"}")));
    assertEquals("VALIDATION_FAILED", codeOf(patch("emp1", "{\"managerId\": 999999}")));
    assertEquals("WEAK_PASSWORD", codeOf(patch("emp1", "{\"password\": \"\"}")));
    HttpResponse<String> unknown =
        client.patchJson("/api/users/999999", "admin1", PASSWORD, "{\"active\": false}");
    assertEquals(404, unknown.statusCode());
    assertEquals("NOT_FOUND", codeOf(unknown));
  }

  @Test
  void bodyOfAnotherTypeIsRejected() throws Exception {
    for (String type : List.of("text/plain", "application/xml")) {
      HttpResponse<String> response =
          client.post("/api/users", "admin1", PASSWORD, type, newUser("yeni", null));

      assertEquals(400, response.statusCode(), response.body());
      assertEquals("VALIDATION_FAILED", codeOf(response));
    }
  }

  @Test
  @Tag("R7")
  void lastActiveAdministratorIsKept() throws Exception {
    // Another administrator who is not active cannot help.
    jdbcTemplate.update(
        "INSERT INTO user_roles (user_id, role_id) SELECT u.id, r.id FROM users u, roles r"
            + " WHERE u.username = 'emp1' AND r.name = 'ADMIN'");
    jdbcTemplate.update("UPDATE users SET active = false WHERE username = 'emp1'");

    assertLastAdministrator("active", patch("admin1", "{\"active\": false}"));
    assertLastAdministrator("roles", setRoles("admin1", "EMPLOYEE"));
    assertEquals(0, count("SELECT count(*) FROM audit_logs"));

    assertEquals(200, patch("emp1", "{\"active\": true}").statusCode());
    assertEquals(200, setRoles("admin1", "EMPLOYEE").statusCode());
  }

  @Test
  void parallelRemovalsKeepOneAdministrator() throws Exception {
    for (int round = 0; round < 5; round++) {
      client.api("POST", "/api/test/reset", null, null);
      assertEquals(200, setRoles("emp1", "ADMIN").statusCode());
      String path = "/api/users/";
      Long first = idOf("admin1");
      Long second = idOf("emp1");
      String inactive = "{\"active\": false}";

      List<HttpResponse<String>> responses =
          inParallel(
              List.of(
                  () -> client.patchJson(path + second, "admin1", PASSWORD, inactive),
                  () -> client.patchJson(path + first, "emp1", PASSWORD, inactive)));

      assertEquals(
          1,
          responses.stream().filter(response -> response.statusCode() == 200).count(),
          "round " + round);
      assertTrue(
          responses.stream().allMatch(response -> response.statusCode() < 500), "round " + round);
      assertEquals(
          1, count("SELECT count(*) FROM users WHERE active AND username IN ('admin1', 'emp1')"));
    }
  }

  @Test
  void listIsPagedAndSortedByTheTurkishAlphabet() throws Exception {
    JsonNode page = list("");

    assertEquals(11, page.get("totalElements").asInt());
    assertEquals(20, page.get("size").asInt());
    assertEquals(
        "owner2 mgr1 emp1 sec2 auditor1 mgr2 sec1 owner1 admin1 dir1 emp2", usernames(page));

    create("cigdem", null, "Çiğdem Ak");
    assertTrue(usernames(list("")).contains("emp1 cigdem sec2"));

    JsonNode second = list("?page=1&size=5&sort=username,desc&sort=passwordHash,asc");
    assertEquals("mgr1 emp2 emp1 dir1 cigdem", usernames(second));
    assertEquals(3, second.get("totalPages").asInt());
    assertEquals(100, list("?size=5000").get("size").asInt());
    assertEquals(0, list("?page=2147483647").get("content").size());
  }

  @ParameterizedTest(name = "{0}")
  @CsvSource(
      delimiter = ';',
      value = {
        "q=şahin; owner2",
        "q=ŞAHİN; owner2",
        "q=sahin; owner2",
        "q=YILMAZ; emp1",
        "q=yılmaz; emp1",
        "q=MGR; mgr1 mgr2",
        "q=%; ''",
        "q=_; ''",
        "q=\\; ''",
        "q=\0; owner2 mgr1 emp1 sec2 auditor1 mgr2 sec1 owner1 admin1 dir1 emp2",
        "role=SECURITY; sec2 sec1",
        "role=SECURITY&q=deniz; sec2",
        "active=false; emp2",
        "active=true&role=EMPLOYEE; emp1",
        "q=&role=&active=false; emp2"
      })
  void listIsFiltered(String query, String expected) throws Exception {
    patch("emp2", "{\"active\": false}");

    assertEquals(expected, usernames(list("?" + encoded(query))));
  }

  @Test
  void filteredUserStillShowsAllRoles() throws Exception {
    jdbcTemplate.update(
        "INSERT INTO user_roles SELECT u.id, r.id FROM users u, roles r"
            + " WHERE u.username = 'sec1' AND r.name = 'EMPLOYEE'");

    JsonNode page = list("?role=SECURITY&q=sec1");

    assertEquals(1, page.get("totalElements").asInt());
    assertEquals("[\"EMPLOYEE\",\"SECURITY\"]", page.get("content").get(0).get("roles").toString());
  }

  @Test
  void lookupGivesEveryoneAtMostTenActiveUsers() throws Exception {
    JsonNode all = JSON.readTree(client.api("GET", "/api/users/lookup", "emp1", PASSWORD).body());
    assertEquals(10, all.size());
    assertEquals(3, all.get(0).size());
    assertEquals("Ayşe Şahin", all.get(0).get("fullName").asString());

    patch("mgr2", "{\"active\": false}");
    String found = client.api("GET", "/api/users/lookup?q=mgr", "emp1", PASSWORD).body();
    assertTrue(found.contains("mgr1"));
    assertFalse(found.contains("mgr2"));
  }

  private HttpResponse<String> create(String username, Long managerId) throws Exception {
    return client.postJson("/api/users", "admin1", PASSWORD, newUser(username, managerId));
  }

  private void create(String username, Long managerId, String fullName) throws Exception {
    String body = newUser(username, managerId).replace("Ece Yıldırım", fullName);
    assertEquals(201, client.postJson("/api/users", "admin1", PASSWORD, body).statusCode());
  }

  private static String newUser(String username, Long managerId) {
    return """
        {"username": "%s", "fullName": "Ece Yıldırım", "password": "%s", "managerId": %s,
         "roles": ["EMPLOYEE"], "locale": "en"}
        """
        .formatted(username, NEW_PASSWORD, managerId);
  }

  private HttpResponse<String> patch(String username, String json) throws Exception {
    return client.patchJson("/api/users/" + idOf(username), "admin1", PASSWORD, json);
  }

  private HttpResponse<String> setRoles(String username, String role) throws Exception {
    return client.postJson(
        "/api/users/" + idOf(username) + "/roles",
        "admin1",
        PASSWORD,
        "{\"roles\": [\"" + role + "\"]}");
  }

  private static void assertLastAdministrator(String field, HttpResponse<String> response) {
    assertEquals(400, response.statusCode(), response.body());
    assertEquals("VALIDATION_FAILED", codeOf(response));
    JsonNode error = JSON.readTree(response.body()).get("errors").get(0);
    assertEquals(field, error.get("field").asString());
    assertEquals("LAST_ADMIN", error.get("code").asString());
  }

  private HttpResponse<String> setManager(String username, Long managerId) throws Exception {
    return patch(username, "{\"managerId\": " + managerId + "}");
  }

  private JsonNode list(String query) throws IOException, InterruptedException {
    HttpResponse<String> response = client.api("GET", "/api/users" + query, "admin1", PASSWORD);
    assertEquals(200, response.statusCode(), response.body());
    return JSON.readTree(response.body());
  }

  private static String usernames(JsonNode page) {
    List<String> usernames = new ArrayList<>();
    page.get("content").forEach(user -> usernames.add(user.get("username").asString()));
    return String.join(" ", usernames);
  }

  private static String encoded(String query) {
    List<String> pairs = new ArrayList<>();
    for (String pair : query.split("&")) {
      String[] parts = pair.split("=", 2);
      pairs.add(parts[0] + "=" + URLEncoder.encode(parts[1], StandardCharsets.UTF_8));
    }
    return String.join("&", pairs);
  }

  private static <T> List<T> inParallel(List<Callable<T>> calls) throws Exception {
    try (ExecutorService executor = Executors.newFixedThreadPool(calls.size())) {
      List<T> results = new ArrayList<>();
      for (Future<T> result : executor.invokeAll(calls)) {
        results.add(result.get());
      }
      return results;
    }
  }

  private static String codeOf(HttpResponse<String> response) {
    return JSON.readTree(response.body()).get("code").asString();
  }

  private Long idOf(String username) {
    return jdbcTemplate.queryForObject(
        "SELECT id FROM users WHERE username = ?", Long.class, username);
  }

  private Object managerOf(String username) {
    return jdbcTemplate
        .queryForMap("SELECT manager_id FROM users WHERE username = ?", username)
        .get("manager_id");
  }

  private Map<String, Object> lastAudit() {
    return jdbcTemplate.queryForMap("SELECT * FROM audit_logs ORDER BY id DESC LIMIT 1");
  }

  private long count(String sql) {
    return jdbcTemplate.queryForObject(sql, Long.class);
  }
}
