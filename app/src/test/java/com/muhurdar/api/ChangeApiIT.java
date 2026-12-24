package com.muhurdar.api;

import static org.junit.jupiter.api.Assertions.assertAll;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.muhurdar.support.ChangeFixture;
import com.muhurdar.support.HttpTestClient;
import java.net.URLEncoder;
import java.net.http.HttpResponse;
import java.nio.charset.StandardCharsets;
import java.time.Instant;
import java.time.LocalDate;
import java.time.OffsetDateTime;
import java.time.temporal.ChronoUnit;
import java.util.List;
import java.util.Map;
import java.util.TreeSet;
import java.util.concurrent.Callable;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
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
import tools.jackson.databind.node.ObjectNode;

/** Drafting, editing and finding system changes through the REST API. */
@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT)
@ActiveProfiles("test")
@Testcontainers
class ChangeApiIT {

  @Container @ServiceConnection
  static final PostgreSQLContainer POSTGRES = new PostgreSQLContainer("postgres:17-alpine");

  private static final JsonMapper JSON = JsonMapper.builder().build();
  private static final String PASSWORD = HttpTestClient.SEED_PASSWORD;
  private static final String CHANGES = "/api/changes";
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
  @Tag("R7")
  void draftIsCreatedAndAudited() throws Exception {
    ObjectNode body = draft(CRM, "MEDIUM");
    body.put("plannedAt", "2099-12-18T23:00:00+03:00");
    body.put("steps", "1. Yedek\r\n2. Yükseltme");
    body.putArray("checklist").add("Yedek alındı, doğrulandı");

    HttpResponse<String> response = post("emp1", body);

    assertEquals(201, response.statusCode(), response.body());
    JsonNode created = JSON.readTree(response.body());
    long id = created.get("id").asLong();
    assertTrue(
        response.headers().firstValue("Location").orElse("").endsWith(CHANGES + "/" + id),
        "Location header");
    assertAll(
        () -> assertEquals("CHG-" + id, created.get("displayNo").asString()),
        () -> assertEquals("SYSTEM_CHANGE", created.get("type").asString()),
        () -> assertEquals("DRAFT", created.get("status").asString()),
        () -> assertEquals("emp1", created.get("requester").get("username").asString()),
        () -> assertEquals("MEDIUM", created.get("riskLevel").asString()),
        () -> assertEquals("LOW", created.get("riskFloor").asString()),
        () -> assertEquals(1, created.get("revision").asInt()),
        () ->
            assertEquals(
                OffsetDateTime.parse("2099-12-18T23:00:00+03:00"),
                OffsetDateTime.parse(created.get("plannedAt").asString())),
        () ->
            assertEquals(
                JSON.readTree(
                    "{\"targetSystem\": {\"id\": %d, \"name\": \"%s\"},"
                            .formatted(systemId(CRM), CRM)
                        + "\"steps\": \"1. Yedek\\n2. Yükseltme\", \"backoutPlan\": null,"
                        + "\"checklist\": [\"Yedek alındı, doğrulandı\"]}"),
                created.get("systemChange")),
        () -> assertTrue(created.get("accessRequest").isNull()),
        () -> assertEquals("[]", created.get("approvalSteps").toString()),
        () ->
            assertEquals(
                "[\"EDIT\",\"SUBMIT\",\"CANCEL\"]", created.get("allowedActions").toString()),
        () -> assertEquals("[]", created.get("planWarnings").toString()));
    assertEquals(1, count("changes"), "stored once");
    JsonNode stored = JSON.readTree(get(CHANGES + "/" + id, "emp1").body());
    assertEquals(created.get("version"), stored.get("version"));
    assertEquals(created.get("systemChange"), stored.get("systemChange"));
    assertAudit(
        "CHANGE_CREATED",
        id,
        null,
        "{\"type\": \"SYSTEM_CHANGE\", \"title\": \"Sürüm yükseltme\", \"riskLevel\": \"MEDIUM\","
            + " \"riskFloor\": \"LOW\"}");
  }

  @Test
  void rolesWithoutRequestsCannotCreateRecords() throws Exception {
    for (String user : List.of("auditor1", "admin1")) {
      assertRejected(403, "ACCESS_DENIED", post(user, draft(CRM, "LOW")));
    }
  }

  @Test
  void riskBelowTheFloorIsRejected() throws Exception {
    assertRejected(422, "RISK_BELOW_FLOOR", post("emp1", draft(ERP, "MEDIUM")));

    JsonNode created = created("emp1", draft(CRM, "LOW"));
    ObjectNode moved = draft(ERP, "LOW").put("version", created.get("version").asLong());
    assertRejected(422, "RISK_BELOW_FLOOR", put("emp1", created, moved));
    assertEquals(1, count("audit_logs"), "a rejected edit leaves no event");
  }

  @Test
  void plannedDateInThePastIsRejected() throws Exception {
    String yesterday = OffsetDateTime.now().minusDays(1).toString();
    assertRejected(
        422, "PLANNED_AT_IN_PAST", post("emp1", draft(CRM, "LOW").put("plannedAt", yesterday)));

    JsonNode created = created("emp1", draft(CRM, "LOW"));
    ObjectNode edit =
        draft(CRM, "LOW")
            .put("plannedAt", yesterday)
            .put("version", created.get("version").asLong());
    assertRejected(422, "PLANNED_AT_IN_PAST", put("emp1", created, edit));
    assertEquals(1, count("changes"));
  }

  @Test
  void unknownTargetSystemIsRejected() throws Exception {
    assertRejected(
        422,
        "TARGET_SYSTEM_NOT_FOUND",
        post("emp1", draft(CRM, "LOW").put("targetSystemId", 999999)));
  }

  @Test
  void missingAndUnusableValuesAreReportedByField() throws Exception {
    HttpResponse<String> empty = client.postJson(CHANGES, "emp1", PASSWORD, "{}");
    assertRejected(400, "VALIDATION_FAILED", empty);
    TreeSet<String> fields = new TreeSet<>();
    JSON.readTree(empty.body())
        .get("errors")
        .forEach(error -> fields.add(error.get("field").asString()));
    assertEquals(
        new TreeSet<>(List.of("title", "description", "targetSystemId", "riskLevel")), fields);

    ObjectNode blankItem = draft(CRM, "LOW");
    blankItem.putArray("checklist").add(" ");
    for (ObjectNode invalid :
        List.of(
            draft(CRM, "LOW").put("title", "x".repeat(151)),
            draft(CRM, "LOW").put("steps", "a\0b"),
            draft(CRM, "LOW").put("plannedAt", "+202612-12-18T23:00:00+03:00"),
            draft(CRM, "EXTREME"),
            blankItem)) {
      assertRejected(400, "VALIDATION_FAILED", post("emp1", invalid));
    }
    assertEquals(0, count("changes"));
  }

  @Test
  @Tag("R7")
  void draftIsEditedRepeatedlyWithTheReturnedVersion() throws Exception {
    JsonNode created = created("emp1", draft(CRM, "LOW"));
    long id = created.get("id").asLong();
    ObjectNode steps = draft(CRM, "LOW").put("steps", "1. Dur");
    steps.put("version", created.get("version").asLong());

    HttpResponse<String> first = put("emp1", created, steps);

    assertEquals(200, first.statusCode(), first.body());
    JsonNode afterFirst = JSON.readTree(first.body());
    assertTrue(
        afterFirst.get("version").asLong() > created.get("version").asLong(),
        "a change of the detail alone raises the version, too");
    assertEquals(1, afterFirst.get("revision").asInt());
    assertAudit(
        "CHANGE_UPDATED", id, "{\"steps\": null}", "{\"steps\": \"1. Dur\", \"revision\": 1}");

    ObjectNode moved = draft(ERP, "HIGH").put("steps", "1. Dur");
    moved.put("version", afterFirst.get("version").asLong());
    HttpResponse<String> second = put("emp1", created, moved);

    assertEquals(200, second.statusCode(), second.body());
    JsonNode afterSecond = JSON.readTree(second.body());
    assertEquals("HIGH", afterSecond.get("riskFloor").asString());
    assertEquals(
        afterSecond.get("version"),
        JSON.readTree(get(CHANGES + "/" + id, "emp1").body()).get("version"));

    assertRejected(409, "CONCURRENT_MODIFICATION", put("emp1", created, moved));
    assertRejected(
        400, "VALIDATION_FAILED", put("emp1", created, draft(CRM, "LOW")), "without a version");
  }

  @Test
  void onlyOneOfTwoParallelEditsWins() throws Exception {
    for (int round = 0; round < 5; round++) {
      JsonNode created = created("emp1", draft(CRM, "LOW"));
      long version = created.get("version").asLong();
      List<Callable<Integer>> edits =
          List.of(
              () ->
                  put("emp1", created, draft(CRM, "LOW").put("steps", "A").put("version", version))
                      .statusCode(),
              () ->
                  put("emp1", created, draft(CRM, "LOW").put("steps", "B").put("version", version))
                      .statusCode());

      try (ExecutorService executor = Executors.newFixedThreadPool(edits.size())) {
        List<Integer> statuses =
            executor.invokeAll(edits).stream().map(Future::resultNow).sorted().toList();
        assertEquals(List.of(200, 409), statuses);
      }
    }
  }

  @Test
  void onlyDraftsAreEdited() throws Exception {
    Instant now = Instant.now();
    Long pending = fixture.systemChange("emp1", CRM, "Bekleyen", "PENDING_APPROVAL", "LOW", now);
    Long closed = fixture.systemChange("emp1", CRM, "Kapanan", "CLOSED", "LOW", now);
    String body = draft(CRM, "LOW").put("version", 0).toString();

    assertRejected(
        409,
        "PENDING_EDIT_FORBIDDEN",
        client.putJson(CHANGES + "/" + pending, "emp1", PASSWORD, body));
    assertRejected(
        409,
        "INVALID_STATE_TRANSITION",
        client.putJson(CHANGES + "/" + closed, "emp1", PASSWORD, body));
  }

  @Test
  void accessRequestHasItsOwnDetails() throws Exception {
    Long id =
        fixture.accessRequest("emp1", "emp2", "CRM.EXPORT", "HIGH", LocalDate.of(2027, 1, 20));

    JsonNode detail = JSON.readTree(get(CHANGES + "/" + id, "emp2").body());

    assertEquals("ACR-" + id, detail.get("displayNo").asString());
    assertTrue(detail.get("systemChange").isNull());
    JsonNode request = detail.get("accessRequest");
    assertEquals("emp2", request.get("targetUser").get("username").asString());
    assertEquals("CRM.EXPORT", request.get("permission").get("code").asString());
    assertEquals("2027-01-20", request.get("validUntil").asString());
    assertTrue(request.get("userPermissionId").isNull());
  }

  @Test
  void listIsFilteredBySingleAndCombinedValues() throws Exception {
    Instant day = Instant.parse("2026-12-10T09:00:00Z");
    // 23:59 and 00:00 on the next day in Istanbul
    Instant lastMinute = Instant.parse("2026-12-10T20:59:00Z");
    Instant midnight = Instant.parse("2026-12-10T21:00:00Z");
    Long low = fixture.systemChange("emp1", CRM, "Yıllık bakım", "DRAFT", "LOW", day);
    Long late = fixture.systemChange("emp1", ERP, "IŞIK %50", "CLOSED", "HIGH", lastMinute);
    Long next = fixture.systemChange("mgr1", ERP, "Ağ geçidi", "DRAFT", "HIGH", midnight);
    Long access = fixture.accessRequest("emp1", "emp1", "CRM.EXPORT");

    assertAll(
        () -> assertFound("", low, late, next, access),
        () -> assertFound("status=DRAFT", low, next, access),
        () -> assertFound("type=ACCESS_REQUEST", access),
        () -> assertFound("riskLevel=LOW", low),
        () -> assertFound("from=2026-12-11", next),
        () -> assertFound("to=2026-12-10", low, late, access),
        () -> assertFound("from=2026-12-10&to=2026-12-10&riskLevel=HIGH", late, access),
        () -> assertFound("from=2026-12-11&to=2026-12-10"),
        () -> assertFound("mine=true", next),
        () -> assertFound("status=DRAFT&type=SYSTEM_CHANGE&riskLevel=HIGH", next));
  }

  @Test
  void searchFindsRecordNumbersAndTitles() throws Exception {
    Instant now = Instant.now();
    Long yearly = fixture.systemChange("emp1", CRM, "YILLIK Bakım", "DRAFT", "LOW", now);
    Long light = fixture.systemChange("emp1", ERP, "Işık %50 kısma", "DRAFT", "HIGH", now);
    Long access = fixture.accessRequest("emp1", "emp1", "CRM.EXPORT");
    Long numbered = fixture.systemChange("emp1", CRM, "Sürüm " + yearly, "DRAFT", "LOW", now);

    assertAll(
        () -> assertFound(q("CHG-" + light), light),
        () -> assertFound(q(" chg-" + light + " "), light),
        () -> assertFound(q("ACR-" + access), access),
        () -> assertFound(q("ACR-" + light)),
        () -> assertFound(q("XYZ-" + light)),
        () -> assertFound(q(yearly.toString()), yearly, numbered),
        () -> assertFound(q("yillik"), yearly),
        () -> assertFound(q("yıllık BAKIM"), yearly),
        () -> assertFound(q("%"), light),
        () -> assertFound(q("_")),
        () -> assertFound(q("99999999999999999999999")),
        () -> assertFound(q("yill\0ik"), yearly),
        () -> assertFound(q("  "), yearly, light, access, numbered));
  }

  @Test
  void listIsPagedAndSortedByTheLastUpdate() throws Exception {
    Instant start = Instant.parse("2026-12-01T09:00:00Z");
    Long first = fixture.systemChange("mgr1", CRM, "1", "DRAFT", "LOW", start);
    Long second =
        fixture.systemChange("mgr1", CRM, "2", "DRAFT", "LOW", start.plus(1, ChronoUnit.HOURS));
    Long third =
        fixture.systemChange("mgr1", CRM, "3", "DRAFT", "LOW", start.plus(2, ChronoUnit.HOURS));
    jdbcTemplate.update("UPDATE changes SET updated_at = NOW() WHERE id = ?", first);

    assertEquals(List.of(first, third, second), ids(page("")));
    assertEquals(List.of(first, second, third), ids(page("sort=createdAt,asc")));
    JsonNode page = page("size=2&page=1");
    assertEquals(List.of(second), ids(page));
    assertEquals(3, page.get("totalElements").asInt());
    assertEquals(2, page.get("totalPages").asInt());
    assertEquals(List.of(first, third, second), ids(page("sort=requester.passwordHash,asc")));
  }

  @Test
  void unusableFiltersAreRejected() throws Exception {
    for (String query :
        List.of("status=OPEN", "from=10.12.2026", "from=%2B999999999-12-31", "to=-0001-01-01")) {
      assertRejected(400, "VALIDATION_FAILED", get(CHANGES + "?" + query, "mgr1"));
    }
  }

  /** The records are searched as mgr1, who is the manager of emp1. */
  private void assertFound(String query, Long... expected) throws Exception {
    assertEquals(new TreeSet<>(List.of(expected)), new TreeSet<>(ids(page(query))), query);
  }

  private JsonNode page(String query) throws Exception {
    HttpResponse<String> response = get(CHANGES + "?" + query, "mgr1");
    assertEquals(200, response.statusCode(), query + ": " + response.body());
    return JSON.readTree(response.body());
  }

  private static List<Long> ids(JsonNode page) {
    return StreamSupport.stream(page.get("content").spliterator(), false)
        .map(change -> change.get("id").asLong())
        .toList();
  }

  private static String q(String text) {
    return "q=" + URLEncoder.encode(text, StandardCharsets.UTF_8);
  }

  private ObjectNode draft(String system, String risk) {
    return JSON.createObjectNode()
        .put("title", "Sürüm yükseltme")
        .put("description", "Güvenlik yamaları")
        .put("targetSystemId", systemId(system))
        .put("riskLevel", risk);
  }

  private JsonNode created(String user, ObjectNode body) throws Exception {
    HttpResponse<String> response = post(user, body);
    assertEquals(201, response.statusCode(), response.body());
    return JSON.readTree(response.body());
  }

  private HttpResponse<String> post(String user, ObjectNode body) throws Exception {
    return client.postJson(CHANGES, user, PASSWORD, body.toString());
  }

  private HttpResponse<String> put(String user, JsonNode change, ObjectNode body) throws Exception {
    return client.putJson(
        CHANGES + "/" + change.get("id").asLong(), user, PASSWORD, body.toString());
  }

  private HttpResponse<String> get(String path, String user) throws Exception {
    return client.api("GET", path, user, PASSWORD);
  }

  private static void assertRejected(int status, String code, HttpResponse<String> response) {
    assertRejected(status, code, response, code);
  }

  private static void assertRejected(
      int status, String code, HttpResponse<String> response, String message) {
    assertEquals(status, response.statusCode(), message + ": " + response.body());
    assertEquals(code, JSON.readTree(response.body()).get("code").asString(), message);
  }

  /** Checks the latest audit event; the values are compared as JSON. */
  private void assertAudit(String action, Long id, String oldValue, String newValue) {
    Map<String, Object> audit =
        jdbcTemplate.queryForMap("SELECT * FROM audit_logs ORDER BY id DESC LIMIT 1");
    assertAll(
        () -> assertEquals(action, audit.get("action")),
        () -> assertEquals("CHANGE", audit.get("entity_type")),
        () -> assertEquals(id, audit.get("entity_id")),
        () -> assertEquals(userId("emp1"), audit.get("actor_id")),
        () -> assertEquals(json(oldValue), json(audit.get("old_value"))),
        () -> assertEquals(json(newValue), json(audit.get("new_value"))));
  }

  private static JsonNode json(Object value) {
    return value == null ? null : JSON.readTree(value.toString());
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
}
