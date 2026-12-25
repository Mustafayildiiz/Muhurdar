package com.muhurdar.api;

import static org.junit.jupiter.api.Assertions.assertAll;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.muhurdar.model.ChangeStatus;
import com.muhurdar.support.ChangeFixture;
import com.muhurdar.support.HttpTestClient;
import java.net.http.HttpResponse;
import java.time.Instant;
import java.time.OffsetDateTime;
import java.util.List;
import java.util.Set;
import java.util.TreeSet;
import org.junit.jupiter.api.BeforeEach;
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

/** The seed has no records, so every number comes from the test. */
@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT)
@ActiveProfiles("test")
@Testcontainers
class ReportApiIT {

  @Container @ServiceConnection
  static final PostgreSQLContainer POSTGRES = new PostgreSQLContainer("postgres:17-alpine");

  private static final JsonMapper JSON = JsonMapper.builder().build();
  private static final String PASSWORD = HttpTestClient.SEED_PASSWORD;
  private static final String CRM = "Müşteri Yönetimi (CRM)";
  private static final String NOVEMBER = "?from=2026-11-01&to=2026-11-30";
  private static final String IN_NOVEMBER = "2026-11-10T12:00:00+03:00";

  @LocalServerPort private int port;

  @Autowired private JdbcTemplate jdbcTemplate;

  private HttpTestClient client;
  private ChangeFixture fixture;

  @BeforeEach
  void resetData() throws Exception {
    client = new HttpTestClient(port);
    assertEquals(204, client.api("POST", "/api/test/reset", null, null).statusCode());
    fixture = new ChangeFixture(jdbcTemplate);
  }

  /** The days are the ones of Istanbul, and both belong to the period. */
  @ParameterizedTest
  @CsvSource({
    "?from=2026-11-01&to=2026-11-30, first last",
    "?from=2026-11-01, first last after",
    "?to=2026-11-30, before first last",
    "'', before first last after",
    "?from=2026-11-30&to=2026-11-01, ''",
    "?from=0001-01-01&to=9999-12-31, before first last after"
  })
  void summaryAndFileAreAboutTheSameRecords(String period, String expected) throws Exception {
    record("before", "DRAFT", "2026-10-31T23:59:59.999999+03:00");
    record("first", "CLOSED", "2026-11-01T00:00:00+03:00");
    record("last", "DRAFT", "2026-11-30T23:59:59.999999+03:00");
    record("after", "CLOSED", "2026-12-01T00:00:00+03:00");
    Set<String> titles = expected.isEmpty() ? Set.of() : Set.of(expected.split(" "));

    JsonNode summary = summary(period);
    List<String[]> rows = rows(period);

    assertEquals(
        new TreeSet<>(titles), new TreeSet<>(rows.stream().map(cells -> cells[2]).toList()));
    long counted = 0;
    for (ChangeStatus status : ChangeStatus.values()) {
      counted += summary.get("byStatus").get(status.name()).asLong();
    }
    assertEquals(rows.size(), counted);
    assertEquals(
        rows.stream().filter(cells -> cells[3].equals("Kapandı")).count(),
        summary.get("byStatus").get("CLOSED").asLong());
    assertEquals(
        rows.stream().filter(cells -> cells.length > 8 && cells[8].equals("Başarılı")).count(),
        summary.get("outcomeCounts").get("SUCCESS").asLong());
  }

  @Test
  void summaryHasTheFieldsOfTheContract() throws Exception {
    Long quick = record("quick", "CLOSED", IN_NOVEMBER);
    step(quick, 1, 1, "APPROVED", false, "2026-11-11T10:00:00Z", "2026-11-11T11:00:00Z");
    step(quick, 1, 2, "APPROVED", false, "2026-11-11T10:00:00Z", "2026-11-11T12:00:00Z");

    JsonNode summary = summary(NOVEMBER);

    assertEquals(
        Set.of("avgApprovalHours", "rejectionRate", "outcomeCounts", "byStatus"),
        Set.copyOf(summary.propertyNames()));
    assertEquals(
        Set.of("SUCCESS", "PARTIAL", "FAILED_ROLLED_BACK"),
        Set.copyOf(summary.get("outcomeCounts").propertyNames()));
    assertEquals(2.0, summary.get("avgApprovalHours").asDouble());
    assertEquals(0.0, summary.get("rejectionRate").asDouble());
  }

  /** Only the present revision counts for the time, but every decision for the rate. */
  @Test
  void approvalTimeRunsFromTheLastSubmissionToTheLastApproval() throws Exception {
    Long revised = record("revised", "APPROVED", IN_NOVEMBER);
    jdbcTemplate.update("UPDATE changes SET revision = 2 WHERE id = ?", revised);
    step(revised, 1, 1, "APPROVED", false, "2026-11-01T10:00:00Z", "2026-11-01T11:00:00Z");
    step(revised, 1, 2, "REJECTED", false, "2026-11-01T10:00:00Z", "2026-11-02T10:00:00Z");
    step(revised, 2, 1, "APPROVED", false, "2026-11-05T10:00:00Z", "2026-11-05T12:00:00Z");
    // Added by the first approver, so it is younger than the submission.
    step(revised, 2, 2, "APPROVED", true, "2026-11-05T12:00:00Z", "2026-11-05T16:00:00Z");
    Long waiting = record("waiting", "PENDING_APPROVAL", IN_NOVEMBER);
    step(waiting, 1, 1, "APPROVED", false, "2026-11-01T10:00:00Z", "2026-11-20T10:00:00Z");
    step(waiting, 1, 2, "PENDING", false, "2026-11-01T10:00:00Z", null);
    Long cancelled = record("cancelled", "CANCELLED", IN_NOVEMBER);
    step(cancelled, 1, 1, "VOID", false, "2026-11-01T10:00:00Z", "2026-11-20T10:00:00Z");

    JsonNode summary = summary(NOVEMBER);

    assertEquals(6.0, summary.get("avgApprovalHours").asDouble());
    assertEquals(0.2, summary.get("rejectionRate").asDouble(), 1e-9);
  }

  @Test
  void withoutDecisionsTheNumbersAreNull() throws Exception {
    record("draft", "DRAFT", IN_NOVEMBER);

    JsonNode summary = summary(NOVEMBER);

    assertTrue(summary.get("avgApprovalHours").isNull());
    assertTrue(summary.get("rejectionRate").isNull());
  }

  @Test
  void fileIsMadeForSpreadsheets() throws Exception {
    Long id = record("=HYPERLINK(\"http://x\";\"y\")", "DRAFT", IN_NOVEMBER);

    HttpResponse<String> response = csv(NOVEMBER);

    String type = response.headers().firstValue("Content-Type").orElse("");
    assertAll(
        () -> assertEquals("text/csv;charset=UTF-8", type.replace(" ", "")),
        () ->
            assertEquals(
                "attachment; filename=\"changes.csv\"",
                response.headers().firstValue("Content-Disposition").orElse("")),
        () -> assertTrue(response.body().startsWith("\uFEFFKayıt no;Tür;Başlık;")),
        () ->
            assertTrue(
                response
                    .body()
                    .contains(
                        "CHG-"
                            + id
                            + ";Sistem değişikliği;"
                            + "\"'=HYPERLINK(\"\"http://x\"\";\"\"y\"\")\";Taslak;")));
  }

  @ParameterizedTest
  @ValueSource(strings = {"?from=0000-01-01", "?to=10000-01-01", "?from=yesterday"})
  void impossibleDayIsAValidationError(String period) throws Exception {
    for (String path : List.of("/api/reports/summary", "/api/reports/changes.csv")) {
      HttpResponse<String> response = client.api("GET", path + period, "auditor1", PASSWORD);

      assertEquals(400, response.statusCode(), response.body());
      assertEquals("VALIDATION_FAILED", JSON.readTree(response.body()).get("code").asString());
    }
  }

  private Long record(String title, String status, String created) {
    Instant time = OffsetDateTime.parse(created).toInstant();
    return fixture.systemChange("emp1", CRM, title, status, "LOW", time);
  }

  private void step(
      Long change,
      int revision,
      int order,
      String decision,
      boolean addedByRiskRaise,
      String created,
      String decided) {
    jdbcTemplate.update(
        "INSERT INTO approval_steps (change_id, revision, step_order, required_role, approver_id,"
            + " decision, added_by_risk_raise, created_at, decided_at)"
            + " VALUES (?, ?, ?, 'MANAGER', (SELECT id FROM users WHERE username = 'mgr1'),"
            + " ?, ?, ?::timestamptz, ?::timestamptz)",
        change,
        revision,
        order,
        decision,
        addedByRiskRaise,
        created,
        decided);
  }

  private JsonNode summary(String period) throws Exception {
    HttpResponse<String> response =
        client.api("GET", "/api/reports/summary" + period, "auditor1", PASSWORD);
    assertEquals(200, response.statusCode(), response.body());
    return JSON.readTree(response.body());
  }

  private HttpResponse<String> csv(String period) throws Exception {
    HttpResponse<String> response =
        client.api("GET", "/api/reports/changes.csv" + period, "auditor1", PASSWORD);
    assertEquals(200, response.statusCode(), response.body());
    return response;
  }

  /** The cells of every record; the titles of these tests need no quotes. */
  private List<String[]> rows(String period) throws Exception {
    return csv(period).body().lines().skip(1).map(line -> line.split(";")).toList();
  }
}
