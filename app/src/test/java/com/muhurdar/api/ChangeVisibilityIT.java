package com.muhurdar.api;

import static org.junit.jupiter.api.Assertions.assertAll;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.muhurdar.support.ChangeFixture;
import com.muhurdar.support.HttpTestClient;
import java.net.http.HttpResponse;
import java.util.List;
import java.util.Set;
import java.util.TreeSet;
import org.junit.jupiter.api.BeforeEach;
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

/**
 * Who sees a record (docs/06, footnotes 4 and 5). Every test asks all users of the seed, so it
 * proves who sees the record and also who does not, in the list and in the detail.
 */
@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT)
@ActiveProfiles("test")
@Testcontainers
class ChangeVisibilityIT {

  @Container @ServiceConnection
  static final PostgreSQLContainer POSTGRES = new PostgreSQLContainer("postgres:17-alpine");

  private static final JsonMapper JSON = JsonMapper.builder().build();
  private static final List<String> USERS =
      List.of(
          "dir1",
          "mgr1",
          "mgr2",
          "emp1",
          "emp2",
          "owner1",
          "owner2",
          "sec1",
          "sec2",
          "auditor1",
          "admin1");
  private static final String ERP = "Muhasebe (ERP)";
  private static final String HR = "İnsan Kaynakları (İK)";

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
  void systemChangeIsSeenByRequesterManagerAndSystemOwner() throws Exception {
    assertSeenBy(fixture.systemChange("emp1", ERP), "emp1", "mgr1", "owner1");
  }

  @Test
  void accessRequestIsAlsoSeenByTheTargetUserAndTheirManager() throws Exception {
    assertSeenBy(
        fixture.accessRequest("emp1", "emp2", "HR.EMPLOYEE_VIEW"),
        "emp1",
        "mgr1",
        "emp2",
        "mgr2",
        "owner2");
  }

  @Test
  void approverAndTheirPresentDelegateSeeTheRecord() throws Exception {
    Long id = fixture.systemChange("dir1", HR);
    assertSeenBy(id, "dir1", "owner2");

    fixture.approvalStep(id, 1, "MANAGER", "mgr1");

    // The seed delegates mgr1's approvals to mgr2 for the next seven days.
    assertSeenBy(id, "dir1", "owner2", "mgr1", "mgr2");
  }

  @ParameterizedTest
  @CsvSource({
    "SYSTEM_OWNER, 0, 7", // the delegation is for another role than the step
    "MANAGER, -8, -1", // over
    "MANAGER, 1, 8" // not begun
  })
  void delegationCountsOnlyForItsRoleAndTime(String delegatedRole, int startsIn, int endsIn)
      throws Exception {
    Long id = fixture.systemChange("dir1", HR);
    fixture.approvalStep(id, 1, "MANAGER", "mgr1");
    jdbcTemplate.update(
        "UPDATE delegations SET role = ?, starts_at = NOW() + ? * INTERVAL '1 day',"
            + " ends_at = NOW() + ? * INTERVAL '1 day'"
            + " WHERE from_user_id = (SELECT id FROM users WHERE username = 'mgr1')",
        delegatedRole,
        startsIn,
        endsIn);

    assertSeenBy(id, "dir1", "owner2", "mgr1");
  }

  @Test
  void adminSeesNoRecordEvenTheirOwn() throws Exception {
    assertSeenBy(fixture.systemChange("admin1", ERP), "dir1", "owner1");
  }

  @Test
  void userWithSeveralRelationsGetsTheRecordOnce() throws Exception {
    Long id = fixture.systemChange("owner1", ERP);
    fixture.approvalStep(id, 1, "MANAGER", "owner1");
    fixture.approvalStep(id, 2, "SYSTEM_OWNER", "owner1");

    JsonNode page = list("owner1");

    assertEquals(1, page.get("totalElements").asInt());
    assertEquals(1, page.get("content").size());
  }

  @Test
  void recordOfOthersIsVisibleButNotEditable() throws Exception {
    Long id = fixture.systemChange("emp1", ERP);
    String body =
        "{\"title\": \"X\", \"description\": \"Y\", \"targetSystemId\": 1, \"riskLevel\": \"HIGH\","
            + " \"version\": 0}";

    assertAll(
        () -> assertRejected(403, "ACCESS_DENIED", put(id, "mgr1", body)),
        () -> assertRejected(403, "ACCESS_DENIED", put(id, "sec1", body)),
        () -> assertRejected(404, "NOT_FOUND", put(id, "emp2", body)),
        () -> assertRejected(404, "NOT_FOUND", put(id, "admin1", body)));
  }

  /** SECURITY and AUDITOR see everything, so the tests name only the others. */
  private void assertSeenBy(Long id, String... usernames) throws Exception {
    Set<String> expected = new TreeSet<>(List.of("sec1", "sec2", "auditor1"));
    expected.addAll(List.of(usernames));
    Set<String> inList = new TreeSet<>();
    Set<String> inDetail = new TreeSet<>();
    for (String user : USERS) {
      JsonNode content = list(user).get("content");
      if (!content.isEmpty()) {
        assertEquals(id, content.get(0).get("id").asLong());
        inList.add(user);
      }
      HttpResponse<String> detail = get("/api/changes/" + id, user);
      if (detail.statusCode() == 200) {
        inDetail.add(user);
      } else {
        assertRejected(404, "NOT_FOUND", detail);
      }
    }
    assertAll(
        () -> assertEquals(expected, inList, "list"),
        () -> assertEquals(expected, inDetail, "detail"));
  }

  private JsonNode list(String user) throws Exception {
    HttpResponse<String> response = get("/api/changes", user);
    assertEquals(200, response.statusCode(), response.body());
    return JSON.readTree(response.body());
  }

  private static void assertRejected(int status, String code, HttpResponse<String> response) {
    assertEquals(status, response.statusCode(), response.body());
    assertTrue(response.body().contains("\"" + code + "\""), response.body());
  }

  private HttpResponse<String> get(String path, String user) throws Exception {
    return client.api("GET", path, user, HttpTestClient.SEED_PASSWORD);
  }

  private HttpResponse<String> put(Long id, String user, String json) throws Exception {
    return client.putJson("/api/changes/" + id, user, HttpTestClient.SEED_PASSWORD, json);
  }
}
