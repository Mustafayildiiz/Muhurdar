package com.muhurdar.api;

import static org.junit.jupiter.api.Assertions.assertAll;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;

import com.muhurdar.support.ChangeFixture;
import com.muhurdar.support.HttpTestClient;
import java.net.http.HttpResponse;
import java.time.OffsetDateTime;
import java.time.ZoneId;
import java.time.temporal.ChronoUnit;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.Callable;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.stream.StreamSupport;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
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

/**
 * Delegations through the REST API. The seed of docs/14 has two: mgr1 to mgr2 for the next seven
 * days, and sec1 to sec2, which ended yesterday.
 */
@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT)
@ActiveProfiles("test")
@Testcontainers
class DelegationApiIT {

  @Container @ServiceConnection
  static final PostgreSQLContainer POSTGRES = new PostgreSQLContainer("postgres:17-alpine");

  private static final JsonMapper JSON = JsonMapper.builder().build();
  private static final String PASSWORD = HttpTestClient.SEED_PASSWORD;
  private static final String PATH = "/api/delegations";

  /** The database keeps microseconds. */
  private final OffsetDateTime now =
      OffsetDateTime.now(ZoneId.of("Europe/Istanbul")).truncatedTo(ChronoUnit.MICROS);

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
  @Tag("R7")
  void appointsADelegate() throws Exception {
    JsonNode created = created(create("dir1", "mgr1", "MANAGER", now, now.plusDays(30)));

    assertAll(
        () ->
            assertEquals(
                Set.of("id", "fromUser", "toUser", "role", "startsAt", "endsAt", "status"),
                Set.copyOf(created.properties().stream().map(Map.Entry::getKey).toList())),
        () -> assertEquals("dir1", created.get("fromUser").get("username").asString()),
        () -> assertEquals("mgr1", created.get("toUser").get("username").asString()),
        () -> assertEquals("MANAGER", created.get("role").asString()),
        () -> assertEquals(now, OffsetDateTime.parse(created.get("startsAt").asString())),
        () ->
            assertEquals(now.plusDays(30), OffsetDateTime.parse(created.get("endsAt").asString())),
        () -> assertEquals("active", created.get("status").asString()),
        () -> assertEquals(created, list("dir1", "").get(0)),
        () -> assertEquals(List.of("DELEGATION_CREATED dir1"), auditEvents()));
  }

  @Test
  @Tag("R7")
  void rulesOfADelegationAreEnforced() throws Exception {
    OffsetDateTime end = now.plusDays(3);

    assertRejected(422, "DELEGATION_SELF", create("dir1", "dir1", "MANAGER", now, end));
    assertRejected(422, "DELEGATION_INVALID_ROLE", create("dir1", "sec1", "MANAGER", now, end));
    assertRejected(422, "DELEGATION_INVALID_ROLE", create("dir1", "sec1", "SECURITY", now, end));
    assertRejected(422, "DELEGATION_INVALID_ROLE", create("dir1", "emp1", "EMPLOYEE", now, end));
    assertRejected(
        422,
        "DELEGATION_TOO_LONG",
        create("dir1", "mgr1", "MANAGER", now, now.plusDays(30).plusSeconds(1)));
    assertRejected(409, "DELEGATION_OVERLAP", create("mgr1", "dir1", "MANAGER", now, end));
    assertInvalid("endsAt", create("dir1", "mgr1", "MANAGER", now, now));
    assertInvalid("endsAt", create("dir1", "mgr1", "MANAGER", now.minusDays(2), now.minusDays(1)));
    jdbcTemplate.update("UPDATE users SET active = false WHERE username = 'mgr2'");
    assertInvalid("toUserId", create("dir1", "mgr2", "MANAGER", now, end));

    assertEquals(2, countOfDelegations(), "only the ones of the seed");
    assertEquals(List.of(), auditEvents());
  }

  @ParameterizedTest
  @ValueSource(
      strings = {
        "{}",
        "{\"toUserId\": 1, \"role\": \"BOSS\"}",
        "{\"toUserId\": 1, \"role\": \"MANAGER\", \"startsAt\": \"morgen\"}",
        "{\"toUserId\": 999, \"role\": \"MANAGER\", \"startsAt\": \"2026-12-24T09:00:00+03:00\","
            + " \"endsAt\": \"2026-12-25T09:00:00+03:00\"}"
      })
  void malformedRequestIsRejected(String body) throws Exception {
    assertRejected(400, "VALIDATION_FAILED", client.postJson(PATH, "dir1", PASSWORD, body));
  }

  @Test
  void periodsOfOneRoleMayTouchButNotOverlap() throws Exception {
    OffsetDateTime first = now.plusDays(10);
    created(create("dir1", "mgr1", "MANAGER", first, first.plusDays(5)));

    assertRejected(
        409,
        "DELEGATION_OVERLAP",
        create("dir1", "mgr2", "MANAGER", first.minusDays(1), first.plusSeconds(1)));
    assertRejected(
        409,
        "DELEGATION_OVERLAP",
        create("dir1", "mgr2", "MANAGER", first.plusDays(1), first.plusDays(2)));
    created(create("dir1", "mgr2", "MANAGER", first.minusDays(1), first));
    created(create("dir1", "mgr2", "MANAGER", first.plusDays(5), first.plusDays(6)));
    // Somebody else, or another role of the same person.
    created(create("mgr2", "dir1", "MANAGER", first, first.plusDays(5)));
    addRole("dir1", "SECURITY");
    created(create("dir1", "sec1", "SECURITY", first, first.plusDays(5)));
  }

  @Test
  void onlyOneOfTwoParallelDelegationsIsStored() throws Exception {
    try (ExecutorService threads = Executors.newFixedThreadPool(2)) {
      for (int round = 0; round < 5; round++) {
        OffsetDateTime start = now.plusDays(1 + 2L * round);
        Callable<Integer> toFirst =
            () -> create("dir1", "mgr1", "MANAGER", start, start.plusDays(1)).statusCode();
        Callable<Integer> toSecond =
            () -> create("dir1", "mgr2", "MANAGER", start, start.plusDays(1)).statusCode();

        List<Integer> statuses =
            threads.invokeAll(List.of(toFirst, toSecond)).stream()
                .map(DelegationApiIT::result)
                .sorted()
                .toList();

        assertEquals(List.of(201, 409), statuses, "round " + round);
      }
    }
  }

  /** The seed has an expired delegation of the same people, so the new one must work at first. */
  @Test
  @Tag("R7")
  @Tag("R10")
  void delegateDecidesUntilTheDelegationIsEnded() throws Exception {
    final Long whileActive = atSecurityStep("emp1");
    final Long afterwards = atSecurityStep("emp1");
    securityStepsWaitFor("sec1");
    assertRejected(403, "DELEGATION_EXPIRED", approve(whileActive, "sec2"));

    long id = created(create("sec1", "sec2", "SECURITY", now, now.plusDays(3))).get("id").asLong();
    assertEquals(Set.of(whileActive, afterwards), inboxIds("sec2"));
    assertEquals(200, approve(whileActive, "sec2").statusCode());

    assertEquals(204, end(id, "sec1").statusCode());

    assertRejected(403, "DELEGATION_EXPIRED", approve(afterwards, "sec2"));
    assertEquals(Set.of(), inboxIds("sec2"));
    assertEquals("expired", list("sec1", "?scope=given").get(0).get("status").asString());
    assertEquals(200, approve(afterwards, "sec1").statusCode(), "the approver still decides");
    assertEquals(List.of("DELEGATION_CREATED sec1", "DELEGATION_ENDED sec1"), auditEvents());
  }

  /** From sec2 to sec1, because the expired delegation of the seed runs the other way. */
  @Test
  @Tag("R2")
  void delegateDecidesNothingBeforeTheDelegationStarts() throws Exception {
    Long id = atSecurityStep("emp1");
    securityStepsWaitFor("sec2");
    created(create("sec2", "sec1", "SECURITY", now.plusDays(1), now.plusDays(3)));

    assertRejected(403, "NOT_STEP_APPROVER", approve(id, "sec1"));
    assertEquals(Set.of(), inboxIds("sec1"));
    assertEquals(200, approve(id, "sec2").statusCode());
  }

  @Test
  @Tag("R10")
  void endedDelegateNoLongerSeesTheRecords() throws Exception {
    Long id = submitted("emp1", "Müşteri Yönetimi (CRM)", "LOW");
    long seeded = list("mgr1", "?scope=given&status=active").get(0).get("id").asLong();
    assertEquals(Set.of(id), inboxIds("mgr2"));

    assertEquals(204, end(seeded, "mgr1").statusCode());

    assertRejected(404, "NOT_FOUND", approve(id, "mgr2"));
    assertEquals(Set.of(), inboxIds("mgr2"));
  }

  @Test
  void endedDelegationMakesRoomForANewOne() throws Exception {
    long seeded = list("mgr1", "?status=active").get(0).get("id").asLong();
    assertEquals(204, end(seeded, "mgr1").statusCode());

    assertRejected(409, "INVALID_STATE_TRANSITION", end(seeded, "mgr1"));

    // The form knows only minutes, so the new one may start before the old one ended.
    created(
        create("mgr1", "dir1", "MANAGER", now.truncatedTo(ChronoUnit.MINUTES), now.plusDays(2)));
    assertEquals(List.of("DELEGATION_ENDED mgr1", "DELEGATION_CREATED mgr1"), auditEvents());
  }

  @Test
  @Tag("R7")
  void upcomingDelegationIsCancelled() throws Exception {
    JsonNode upcoming =
        created(create("dir1", "mgr1", "MANAGER", now.plusDays(1), now.plusDays(2)));
    assertEquals("upcoming", upcoming.get("status").asString());

    assertEquals(204, end(upcoming.get("id").asLong(), "dir1").statusCode());

    assertEquals(0, list("dir1", "").size());
    assertRejected(404, "NOT_FOUND", end(upcoming.get("id").asLong(), "dir1"));
    assertEquals(List.of("DELEGATION_CREATED dir1", "DELEGATION_ENDED dir1"), auditEvents());
  }

  @Test
  void onlyTheGiverEndsADelegation() throws Exception {
    long seeded = list("mgr2", "?scope=received").get(0).get("id").asLong();

    assertRejected(403, "ACCESS_DENIED", end(seeded, "mgr2"));
    assertRejected(404, "NOT_FOUND", end(seeded, "dir1"));
    assertRejected(403, "ACCESS_DENIED", end(seeded, "emp1"));

    assertEquals("active", list("mgr1", "").get(0).get("status").asString());
    assertEquals(List.of(), auditEvents());
  }

  @ParameterizedTest
  @CsvSource({
    "mgr1, '', 1",
    "mgr1, ?scope=given, 1",
    "mgr1, ?scope=received, 0",
    "mgr2, ?scope=received&status=active, 1",
    "mgr2, ?status=expired, 0",
    "sec1, ?scope=given&status=expired, 1",
    "sec1, ?status=upcoming, 0",
    "owner1, '', 0"
  })
  void listTakesTheFiltersOfTheContract(String user, String query, int expected) throws Exception {
    assertEquals(expected, list(user, query).size());
  }

  @ParameterizedTest
  @ValueSource(strings = {"?scope=mine", "?status=ended"})
  void unknownFilterIsRejected(String query) throws Exception {
    assertRejected(400, "VALIDATION_FAILED", client.api("GET", PATH + query, "mgr1", PASSWORD));
  }

  private HttpResponse<String> create(
      String from, String to, String role, OffsetDateTime startsAt, OffsetDateTime endsAt)
      throws Exception {
    Long toUserId =
        jdbcTemplate.queryForObject("SELECT id FROM users WHERE username = ?", Long.class, to);
    return client.postJson(
        PATH,
        from,
        PASSWORD,
        "{\"toUserId\": %d, \"role\": \"%s\", \"startsAt\": \"%s\", \"endsAt\": \"%s\"}"
            .formatted(toUserId, role, startsAt, endsAt));
  }

  private HttpResponse<String> end(long id, String user) throws Exception {
    return client.api("DELETE", PATH + "/" + id, user, PASSWORD);
  }

  private JsonNode list(String user, String query) throws Exception {
    HttpResponse<String> response = client.api("GET", PATH + query, user, PASSWORD);
    assertEquals(200, response.statusCode(), response.body());
    return JSON.readTree(response.body());
  }

  /** A HIGH record that only waits for the security step. */
  private Long atSecurityStep(String requester) throws Exception {
    Long id = submitted(requester, "Muhasebe (ERP)", "HIGH");
    assertEquals(200, approve(id, "mgr1").statusCode());
    assertEquals(200, approve(id, "owner1").statusCode());
    return id;
  }

  /** Whomever the workload rule has picked. */
  private void securityStepsWaitFor(String username) {
    jdbcTemplate.update(
        "UPDATE approval_steps SET approver_id = (SELECT id FROM users WHERE username = ?)"
            + " WHERE required_role = 'SECURITY'",
        username);
  }

  private Long submitted(String requester, String system, String risk) throws Exception {
    Long id = fixture.completeSystemChange(requester, system, risk);
    assertEquals(200, act(id, "submit", requester).statusCode());
    return id;
  }

  private HttpResponse<String> approve(Long id, String user) throws Exception {
    return act(id, "approve", user);
  }

  private HttpResponse<String> act(Long id, String action, String user) throws Exception {
    Long version =
        jdbcTemplate.queryForObject("SELECT version FROM changes WHERE id = ?", Long.class, id);
    return client.postJson(
        "/api/changes/" + id + "/" + action, user, PASSWORD, "{\"version\": " + version + "}");
  }

  private Set<Long> inboxIds(String user) throws Exception {
    HttpResponse<String> response = client.api("GET", "/api/approvals/pending", user, PASSWORD);
    assertEquals(200, response.statusCode(), response.body());
    return Set.copyOf(
        StreamSupport.stream(JSON.readTree(response.body()).get("content").spliterator(), false)
            .map(row -> row.get("change").get("id").asLong())
            .toList());
  }

  private void addRole(String username, String role) {
    jdbcTemplate.update(
        "INSERT INTO user_roles (user_id, role_id)"
            + " SELECT u.id, r.id FROM users u, roles r WHERE u.username = ? AND r.name = ?",
        username,
        role);
  }

  private int countOfDelegations() {
    return jdbcTemplate.queryForObject("SELECT count(*) FROM delegations", Integer.class);
  }

  private List<String> auditEvents() {
    return jdbcTemplate.queryForList(
        "SELECT a.action || ' ' || u.username FROM audit_logs a JOIN users u ON u.id = a.actor_id"
            + " WHERE a.entity_type = 'DELEGATION' ORDER BY a.id",
        String.class);
  }

  private static JsonNode created(HttpResponse<String> response) {
    assertEquals(201, response.statusCode(), response.body());
    return JSON.readTree(response.body());
  }

  private static void assertRejected(int status, String code, HttpResponse<String> response) {
    assertEquals(status, response.statusCode(), response.body());
    assertEquals(code, JSON.readTree(response.body()).get("code").asString());
  }

  private static void assertInvalid(String field, HttpResponse<String> response) {
    assertRejected(400, "VALIDATION_FAILED", response);
    JsonNode errors = JSON.readTree(response.body()).get("errors");
    assertFalse(errors.isEmpty(), response.body());
    assertEquals(field, errors.get(0).get("field").asString());
  }

  private static Integer result(Future<Integer> future) {
    try {
      return future.get();
    } catch (Exception exception) {
      throw new IllegalStateException(exception);
    }
  }
}
