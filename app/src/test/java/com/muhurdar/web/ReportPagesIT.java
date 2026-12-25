package com.muhurdar.web;

import static com.muhurdar.support.HtmlPage.has;
import static com.muhurdar.support.HtmlPage.item;
import static com.muhurdar.support.HtmlPage.tag;
import static org.junit.jupiter.api.Assertions.assertAll;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.muhurdar.support.ChangeFixture;
import com.muhurdar.support.HttpTestClient;
import java.net.http.HttpResponse;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneId;
import org.junit.jupiter.api.BeforeEach;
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

@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT)
@ActiveProfiles("test")
@Testcontainers
class ReportPagesIT {

  @Container @ServiceConnection
  static final PostgreSQLContainer POSTGRES = new PostgreSQLContainer("postgres:17-alpine");

  private static final String CRM = "Müşteri Yönetimi (CRM)";
  private static final String AUTUMN = "?from=2026-09-01&to=2026-11-30";

  @LocalServerPort private int port;

  @Autowired private JdbcTemplate jdbcTemplate;

  private HttpTestClient client;
  private ChangeFixture fixture;

  @BeforeEach
  void resetData() throws Exception {
    client = new HttpTestClient(port);
    assertEquals(204, client.api("POST", "/api/test/reset", null, null).statusCode());
    fixture = new ChangeFixture(jdbcTemplate);
    String token = client.csrfToken();
    client.postForm(
        "/login", "username=auditor1&password=" + HttpTestClient.SEED_PASSWORD + "&_csrf=" + token);
  }

  @Test
  void cardsAndChartsShowTheNumbersOfThePeriod() throws Exception {
    approved("September", "2026-09-10T09:00:00Z", 24);
    approved("November", "2026-11-10T09:00:00Z", 60);
    approved("December", "2026-12-10T09:00:00Z", 600);

    String page = page(AUTUMN);

    assertAll(
        () -> assertTrue(card(page, "card-kpi-approval-time").contains("1,8 gün")),
        () -> assertTrue(card(page, "card-kpi-rejection").contains("%0,0")),
        () -> assertTrue(card(page, "card-kpi-rejection").contains("0 / 2 karar")),
        () -> assertTrue(card(page, "card-kpi-closed").contains(">2</dd>")),
        () -> assertTrue(card(page, "card-kpi-success").contains("%100")),
        () -> assertTrue(card(page, "card-kpi-success").contains("2 / 2 kayıt")),
        () -> assertTrue(item(page, "bar-success").contains("2 kayıt")),
        () -> assertTrue(item(page, "bar-failed").contains("0 kayıt")),
        () -> assertTrue(item(page, "month-2026-09").contains("Eylül 2026")),
        () -> assertTrue(item(page, "month-2026-09").contains("1,0 gün")),
        () -> assertTrue(item(page, "month-2026-10").contains("Veri yok")),
        () -> assertTrue(item(page, "month-2026-11").contains("2,5 gün")),
        () -> assertFalse(has(page, "month-2026-12")));
  }

  @Test
  void shortTimesAreShownInHours() throws Exception {
    approved("November", "2026-11-10T09:00:00Z", 5);

    String page = page(AUTUMN);

    assertTrue(card(page, "card-kpi-approval-time").contains("5,0 saat"));
    assertTrue(item(page, "month-2026-11").contains("5,0 saat"));
    assertTrue(page.contains("Aylık ortalama · saat"));
  }

  @Test
  void buttonLoadsTheRecordsOfTheChosenPeriod() throws Exception {
    fixture.systemChange("emp1", CRM, "Included", "DRAFT", "LOW", at("2026-11-10T09:00:00Z"));
    fixture.systemChange("emp1", CRM, "Later", "DRAFT", "LOW", at("2026-12-10T09:00:00Z"));

    String page = page(AUTUMN);
    String link = tag(page, "btn-export-csv").replaceAll("(?s).*href=\"([^\"]+)\".*", "$1");
    HttpResponse<String> file = client.get(link.replace("&amp;", "&"));

    assertEquals("/reports/changes.csv?from=2026-09-01&amp;to=2026-11-30", link);
    assertTrue(tag(page, "input-report-from").contains("value=\"2026-09-01\""));
    assertTrue(tag(page, "input-report-to").contains("value=\"2026-11-30\""));
    assertEquals(200, file.statusCode());
    assertTrue(
        file.headers()
            .firstValue("Content-Disposition")
            .orElse("")
            .contains("changes_2026-09-01_2026-11-30.csv"));
    assertTrue(file.body().contains(";Included;"));
    assertFalse(file.body().contains(";Later;"));
  }

  @Test
  void pageStartsWithTheLastMonthsAndSaysWhenThereIsNothing() throws Exception {
    String page = page("");

    LocalDate today = LocalDate.now(ZoneId.of("Europe/Istanbul"));
    assertAll(
        () -> assertTrue(tag(page, "input-report-to").contains("value=\"" + today + "\"")),
        () ->
            assertTrue(
                tag(page, "input-report-from")
                    .contains("value=\"" + today.withDayOfMonth(1).minusMonths(5) + "\"")),
        () -> assertTrue(card(page, "card-kpi-approval-time").contains(">–</dd>")),
        () -> assertTrue(card(page, "card-kpi-rejection").contains(">–</dd>")),
        () -> assertTrue(card(page, "card-kpi-success").contains(">–</dd>")),
        () -> assertTrue(page.contains("Bu aralıkta sonuçlanan kayıt yok.")),
        () -> assertTrue(page.contains("Bu aralıkta onayı tamamlanan kayıt yok.")),
        () -> assertFalse(page.contains("class=\"md-chart\"")));
  }

  @Test
  void impossibleDayIsRefused() throws Exception {
    assertEquals(400, client.get("/reports?from=yesterday").statusCode());
    assertEquals(400, client.get("/reports?from=0000-01-01").statusCode());
  }

  /** A closed record with one approval, given some hours after its submission. */
  private void approved(String title, String created, int hours) {
    Long id = fixture.systemChange("emp1", CRM, title, "CLOSED", "LOW", at(created));
    jdbcTemplate.update(
        "INSERT INTO approval_steps (change_id, revision, step_order, required_role, approver_id,"
            + " decision, created_at, decided_at)"
            + " VALUES (?, 1, 1, 'MANAGER', (SELECT id FROM users WHERE username = 'mgr1'),"
            + " 'APPROVED', ?::timestamptz, ?::timestamptz)",
        id,
        created,
        at(created).plusSeconds(hours * 3600L).toString());
  }

  private static Instant at(String time) {
    return Instant.parse(time);
  }

  private static String card(String page, String testId) {
    int start = page.indexOf(tag(page, testId));
    return page.substring(start, page.indexOf("</div>", start));
  }

  private String page(String period) throws Exception {
    HttpResponse<String> response = client.get("/reports" + period);
    assertEquals(200, response.statusCode());
    return response.body();
  }
}
