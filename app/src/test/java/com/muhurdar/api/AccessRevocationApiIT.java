package com.muhurdar.api;

import static org.junit.jupiter.api.Assertions.assertAll;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.muhurdar.support.ChangeFixture;
import com.muhurdar.support.HttpTestClient;
import java.net.http.HttpResponse;
import java.util.List;
import java.util.concurrent.Callable;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.stream.Stream;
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

/** Taking permissions back early: who may do it, and that it takes effect at once (FR-12). */
@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT)
@ActiveProfiles("test")
@Testcontainers
class AccessRevocationApiIT {

  @Container @ServiceConnection
  static final PostgreSQLContainer POSTGRES = new PostgreSQLContainer("postgres:17-alpine");

  private static final JsonMapper JSON = JsonMapper.builder().build();
  private static final String PASSWORD = HttpTestClient.SEED_PASSWORD;

  @LocalServerPort private int port;

  @Autowired private JdbcTemplate jdbcTemplate;

  private HttpTestClient client;
  private ChangeFixture fixture;

  /** emp2 may look at the customers of the CRM: manager mgr2, owner owner1. */
  private Long held;

  @BeforeEach
  void resetData() throws Exception {
    client = new HttpTestClient(port);
    assertEquals(204, client.api("POST", "/api/test/reset", null, null).statusCode());
    fixture = new ChangeFixture(jdbcTemplate);
    held = permissionOf("emp2", "CRM.CUSTOMER_VIEW");
  }

  @ParameterizedTest
  @ValueSource(strings = {"emp2", "mgr2", "owner1", "sec1"})
  @Tag("R7")
  @Tag("R10")
  void everyoneInScopeRevokesAtOnce(String user) throws Exception {
    HttpResponse<String> response = revoke(user, held);

    assertEquals(201, response.statusCode(), response.body());
    JsonNode change = JSON.readTree(response.body());
    Long id = change.get("id").asLong();
    assertAll(
        () ->
            assertEquals(
                "/api/changes/" + id, response.headers().firstValue("Location").orElseThrow()),
        () -> assertEquals("RVK-" + id, change.get("displayNo").asString()),
        () -> assertEquals("ACCESS_REVOKE", change.get("type").asString()),
        () -> assertEquals("CLOSED", change.get("status").asString()),
        () -> assertEquals("SUCCESS", change.get("outcome").asString()),
        () -> assertEquals(user, change.at("/requester/username").asString()),
        () -> assertTrue(change.get("systemChange").isNull()),
        () -> assertEquals(held, change.at("/accessRequest/userPermissionId").asLong()),
        () -> assertEquals("emp2", change.at("/accessRequest/targetUser/username").asString()),
        () -> assertEquals("Görev değişti", change.at("/accessRequest/reason").asString()),
        () -> assertEquals("[]", change.get("approvalSteps").toString()),
        () -> assertEquals("[]", change.get("allowedActions").toString()),
        () -> assertEquals("[]", activePermissions("emp2").toString()),
        () ->
            assertEquals(
                List.of("CHANGE_CREATED", "PERMISSION_REVOKED", "RESULT_RECORDED", "CHANGE_CLOSED"),
                jdbcTemplate.queryForList(
                    "SELECT a.action FROM audit_logs a JOIN users u ON u.id = a.actor_id"
                        + " WHERE u.username = ? ORDER BY a.id",
                    String.class,
                    user)),
        () ->
            assertEquals(
                id,
                jdbcTemplate.queryForObject(
                    "SELECT revoked_by_change_id FROM user_permissions WHERE id = ?",
                    Long.class,
                    held)),
        () -> assertEquals(200, get("/api/changes/" + id, "emp2").statusCode()),
        () -> assertEquals(200, get("/api/changes/" + id, user).statusCode()));
  }

  @ParameterizedTest
  @ValueSource(strings = {"emp1", "mgr1", "dir1", "owner2", "auditor1", "admin1"})
  @Tag("R7")
  void nobodyOutOfScopeRevokes(String user) throws Exception {
    assertRejected(403, "REVOKE_FORBIDDEN", revoke(user, held));

    assertEquals(1, activePermissions("emp2").size());
    assertEquals(0, count("SELECT count(*) FROM changes"));
    assertEquals(0, count("SELECT count(*) FROM audit_logs"));
  }

  /** Nobody of them may open other records, and the administrator does not even see this one. */
  @ParameterizedTest
  @ValueSource(strings = {"admin1", "auditor1"})
  void ownPermissionIsRevokedWhateverTheRole(String user) throws Exception {
    jdbcTemplate.update(
        "UPDATE user_permissions SET user_id = (SELECT id FROM users WHERE username = ?)"
            + " WHERE id = ?",
        user,
        held);

    HttpResponse<String> response = revoke(user, held);

    assertEquals(201, response.statusCode(), response.body());
    assertEquals("CLOSED", JSON.readTree(response.body()).get("status").asString());
  }

  @Test
  @Tag("R10")
  void permissionThatIsOverCannotBeRevoked() throws Exception {
    assertEquals(201, revoke("emp2", held).statusCode());
    assertRejected(409, "PERMISSION_ALREADY_REVOKED", revoke("sec1", held));

    // Expired in the seed data already.
    assertRejected(
        409, "PERMISSION_ALREADY_REVOKED", revoke("emp1", permissionOf("emp1", "DWH.QUERY")));
    assertEquals(1, count("SELECT count(*) FROM changes"));
  }

  @Test
  void requestIsChecked() throws Exception {
    assertRejected(404, "NOT_FOUND", revoke("sec1", 999_999L));
    for (String body :
        List.of(
            "{\"reason\": \"Görev değişti\"}",
            "{\"userPermissionId\": " + held + "}",
            "{\"userPermissionId\": " + held + ", \"reason\": \"  \"}")) {
      assertRejected(400, "VALIDATION_FAILED", post("sec1", body));
    }
    assertEquals(1, activePermissions("emp2").size());
  }

  @Test
  @Tag("R7")
  void onlyOneOfTwoParallelRevocationsSucceeds() throws Exception {
    for (int round = 0; round < 4; round++) {
      jdbcTemplate.update("UPDATE user_permissions SET revoked_at = NULL WHERE id = ?", held);
      List<Callable<Integer>> both =
          List.of(() -> revoke("emp2", held).statusCode(), () -> revoke("sec1", held).statusCode());
      try (ExecutorService executor = Executors.newFixedThreadPool(2)) {
        assertEquals(
            List.of(201, 409),
            executor.invokeAll(both).stream().map(Future::resultNow).sorted().toList());
      }
    }
    assertEquals(4, count("SELECT count(*) FROM changes"));
  }

  @Test
  void onlyTheNamedOneOfTwoEqualPermissionsIsRevoked() throws Exception {
    Long request = fixture.grantedAccessRequest("emp2", "emp2", "CRM.CUSTOMER_VIEW", 10);

    assertEquals(201, revoke("emp2", held).statusCode());

    JsonNode left = activePermissions("emp2");
    assertEquals(1, left.size());
    assertEquals(request, left.get(0).get("grantedByChangeId").asLong());
  }

  @Test
  @Tag("R10")
  void recordOffersTheRevocationOnlyInScopeAndWhileThePermissionIsActive() throws Exception {
    Long request = fixture.grantedAccessRequest("emp1", "emp2", "CRM.CUSTOMER_VIEW", 10);
    Long granted =
        jdbcTemplate.queryForObject(
            "SELECT id FROM user_permissions WHERE granted_by_change_id = ?", Long.class, request);
    for (String user : List.of("emp2", "mgr2", "owner1", "sec1")) {
      assertTrue(offersRevocation(request, user), user);
    }
    // The requester sees the record, but it is not the requester's permission.
    for (String user : List.of("emp1", "mgr1", "auditor1")) {
      assertFalse(offersRevocation(request, user), user);
    }

    assertEquals(201, revoke("owner1", granted).statusCode());

    for (String user : List.of("emp2", "mgr2", "owner1", "sec1")) {
      assertFalse(offersRevocation(request, user), user);
    }
  }

  private boolean offersRevocation(Long id, String user) throws Exception {
    HttpResponse<String> response = get("/api/changes/" + id, user);
    assertEquals(200, response.statusCode(), user);
    return Stream.of(JSON.readTree(response.body()).get("allowedActions"))
        .flatMap(actions -> actions.valueStream())
        .anyMatch(action -> "REVOKE_PERMISSION".equals(action.asString()));
  }

  private HttpResponse<String> revoke(String user, Long permissionId) throws Exception {
    return post(
        user, "{\"userPermissionId\": " + permissionId + ", \"reason\": \"Görev değişti\"}");
  }

  private HttpResponse<String> post(String user, String body) throws Exception {
    return client.postJson("/api/access-revocations", user, PASSWORD, body);
  }

  private HttpResponse<String> get(String path, String user) throws Exception {
    return client.api("GET", path, user, PASSWORD);
  }

  private static void assertRejected(int status, String code, HttpResponse<String> response) {
    assertEquals(status, response.statusCode(), response.body());
    assertEquals(code, JSON.readTree(response.body()).get("code").asString());
  }

  private JsonNode activePermissions(String user) throws Exception {
    Long id =
        jdbcTemplate.queryForObject("SELECT id FROM users WHERE username = ?", Long.class, user);
    return JSON.readTree(get("/api/users/" + id + "/permissions?active=true", user).body());
  }

  private Long permissionOf(String user, String code) {
    Long id =
        jdbcTemplate.queryForObject(
            "SELECT up.id FROM user_permissions up JOIN users u ON u.id = up.user_id"
                + " JOIN permissions p ON p.id = up.permission_id"
                + " WHERE u.username = ? AND p.code = ?",
            Long.class,
            user,
            code);
    return id;
  }

  private int count(String sql) {
    return jdbcTemplate.queryForObject(sql, Integer.class);
  }
}
