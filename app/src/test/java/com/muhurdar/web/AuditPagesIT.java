package com.muhurdar.web;

import static com.muhurdar.support.HtmlPage.countOf;
import static com.muhurdar.support.HtmlPage.has;
import static com.muhurdar.support.HtmlPage.isSelected;
import static com.muhurdar.support.HtmlPage.location;
import static com.muhurdar.support.HtmlPage.row;
import static com.muhurdar.support.HtmlPage.tag;
import static org.junit.jupiter.api.Assertions.assertAll;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.muhurdar.support.ChangeFixture;
import com.muhurdar.support.HttpTestClient;
import java.net.URLEncoder;
import java.net.http.HttpResponse;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.List;
import java.util.regex.Pattern;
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

/** The seed itself writes no audit events. */
@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT)
@ActiveProfiles("test")
@Testcontainers
class AuditPagesIT {

  @Container @ServiceConnection
  static final PostgreSQLContainer POSTGRES = new PostgreSQLContainer("postgres:17-alpine");

  private static final JsonMapper JSON = JsonMapper.builder().build();
  private static final String PASSWORD = HttpTestClient.SEED_PASSWORD;
  private static final String CRM = "Müşteri Yönetimi (CRM)";
  private static final String NOON = "2026-12-10T12:00:00+03:00";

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

  @ParameterizedTest
  @CsvSource({
    "emp1, 403, 403",
    "mgr1, 403, 403",
    "owner2, 403, 404",
    "sec1, 200, 200",
    "auditor1, 200, 200",
    "admin1, 403, 404"
  })
  @Tag("R7")
  void onlySecurityAndAuditorReadTheLog(String user, int log, int recordLog) throws Exception {
    Long id = fixture.completeSystemChange("emp1", CRM, "LOW");
    signIn(user);

    assertEquals(log, client.get("/audit").statusCode());
    assertEquals(recordLog, client.get("/changes/" + id + "/audit").statusCode());
    HttpResponse<String> detail = client.get("/changes/" + id);
    if (recordLog != 404) {
      assertEquals(200, detail.statusCode());
      assertEquals(recordLog == 200, has(detail.body(), "tab-audit"));
    }
    assertEquals(log == 200, has(client.get("/").body(), "nav-audit"));
  }

  @Test
  void rowNamesTimePersonActionAndRecord() throws Exception {
    Long id = fixture.completeSystemChange("emp1", CRM, "LOW");
    Long byPerson = event("CHANGE_SUBMITTED", "CHANGE", id, "emp1", null, null, NOON);
    Long bySystem = event("CHANGE_CLOSED", "CHANGE", id, null, null, "{\"system\": true}", NOON);
    Long byNobody = event("LOGIN_FAILED", "USER", 1L, null, null, "{}", NOON);
    signIn("auditor1");

    String page = page("/audit");

    assertAll(
        () -> assertTrue(row(page, "row-audit-" + byPerson).contains("Can Yılmaz")),
        () -> assertTrue(row(page, "row-audit-" + byPerson).contains("10.12.2026 12:00")),
        () -> assertTrue(row(page, "row-audit-" + byPerson).contains("Kayıt onaya gönderildi")),
        () -> assertTrue(row(page, "row-audit-" + byPerson).contains(">CHG-" + id + "</a>")),
        () -> assertTrue(row(page, "row-audit-" + bySystem).contains(">Sistem<")),
        () -> assertFalse(row(page, "row-audit-" + byNobody).contains("Sistem")),
        () -> assertFalse(row(page, "row-audit-" + byNobody).contains("href=")));
    // Same time: the later event comes first.
    assertEquals(List.of(byNobody, bySystem, byPerson), rowIds(page));
  }

  @Test
  void detailShowsTheDifferenceAndEscapesWhatPeopleWrote() throws Exception {
    Long id = fixture.completeSystemChange("emp1", CRM, "LOW");
    event(
        "CHANGE_UPDATED",
        "CHANGE",
        id,
        "emp1",
        "{\"title\": \"Eski\", \"revision\": 1}",
        "{\"title\": \"<script>alert(1)</script>\", \"revision\": 1}",
        NOON);
    event("USER_UPDATED", "USER", 5L, "admin1", null, null, NOON);
    signIn("sec1");

    String page = page("/audit");

    assertAll(
        () -> assertTrue(page.contains("Can Yılmaz (emp1)")),
        () -> assertTrue(page.contains(">CHANGE_UPDATED</dd>")),
        () -> assertTrue(page.contains("&quot;title&quot;: &quot;Eski&quot;")),
        () -> assertTrue(page.contains("&lt;script&gt;alert(1)&lt;/script&gt;")),
        () -> assertFalse(page.contains("<script>alert(1)")),
        () -> assertEquals(1, page.split("md-json-old", -1).length - 1),
        () -> assertEquals(1, page.split("md-json-new", -1).length - 1),
        () -> assertTrue(page.contains(">USER 5</dd>")),
        () -> assertTrue(page.contains("Bu olay değer saklamıyor.")),
        () -> assertEquals(1, countOf(page, "offcanvas-audit-diff")),
        () -> assertTrue(page.contains("src=\"/js/audit")));
  }

  @ParameterizedTest
  @ValueSource(
      strings = {
        "",
        "action=STEP_APPROVED",
        "user=emp1",
        "from=2026-12-10",
        "to=2026-12-10",
        "from=2026-12-10&to=2026-12-10",
        "user=mgr1&action=STEP_APPROVED&from=2026-12-11"
      })
  void filtersFindTheSameAsTheApi(String filters) throws Exception {
    Long id = fixture.completeSystemChange("emp1", CRM, "LOW");
    event("CHANGE_CREATED", "CHANGE", id, "emp1", null, "{}", "2026-12-09T23:59:59.999999+03:00");
    event("CHANGE_SUBMITTED", "CHANGE", id, "emp1", null, "{}", "2026-12-10T00:00:00+03:00");
    event("STEP_APPROVED", "APPROVAL_STEP", 1L, "mgr1", null, "{}", "2026-12-10T23:59:59+03:00");
    event("STEP_APPROVED", "APPROVAL_STEP", 2L, "mgr1", null, "{}", "2026-12-11T00:00:00+03:00");
    signIn("auditor1");

    List<Long> onPage = rowIds(page("/audit?" + withUserIds(filters, "user")));
    String api =
        withUserIds(filters, "actorId")
            .replaceAll("from=(\\S{10})", "from=$1T00:00:00%2B03:00")
            .replaceAll("to=(\\S{10})", "to=$1T23:59:59.999999%2B03:00");
    JsonNode expected =
        JSON.readTree(client.api("GET", "/api/audit?" + api, "auditor1", PASSWORD).body());

    assertFalse(onPage.isEmpty());
    assertEquals(
        expected.path("content").valueStream().map(e -> e.path("id").longValue()).toList(), onPage);
  }

  @Test
  void recordFilterFindsEveryEventAboutTheRecordAndNoOther() throws Exception {
    Long id = fixture.completeSystemChange("emp1", CRM, "LOW");
    Long other = fixture.completeSystemChange("emp1", CRM, "LOW");
    // Written by the application itself: submitting and cancelling, which voids the open steps.
    act(id, "submit", "{\"version\": 0}");
    act(id, "cancel", "{\"version\": 1}");
    String named = "{\"changeId\": " + id + "}";
    event("PERMISSION_GRANT_FAILED", "USER_PERMISSION", null, null, null, named, NOON);
    event(
        "PERMISSION_REVOKED",
        "USER_PERMISSION",
        9L,
        "sec1",
        null,
        "{\"revokeChangeId\": " + id + "}",
        NOON);
    Long sameIdOfAUser = event("USER_UPDATED", "USER", id, "admin1", null, "{}", NOON);
    Long sameIdOfADelegation =
        event("DELEGATION_ENDED", "DELEGATION", id, "mgr1", null, null, NOON);
    Long ofAnother =
        event(
            "STEP_APPROVED",
            "APPROVAL_STEP",
            id,
            "mgr1",
            null,
            "{\"changeId\": " + other + "}",
            NOON);
    signIn("auditor1");

    for (String record : List.of("CHG-" + id, "chg-" + id, " " + id + " ")) {
      String page = page("/audit?record=" + encoded(record));
      List<Long> found = rowIds(page);

      assertEquals(5, found.size(), record);
      assertFalse(found.contains(sameIdOfAUser));
      assertFalse(found.contains(sameIdOfADelegation));
      assertFalse(found.contains(ofAnother));
      assertTrue(page.contains("Açık onay adımları geçersiz oldu"));
    }
    assertEquals(5, rowIds(page("/changes/" + id + "/audit")).size());
  }

  @ParameterizedTest
  @ValueSource(strings = {"ACR-%d", "XYZ-%d", "CHG-999999", "Bakım", "%%", "99999999999999999999"})
  void unknownRecordFindsNothingInsteadOfEverything(String pattern) throws Exception {
    Long id = fixture.completeSystemChange("emp1", CRM, "LOW");
    event("CHANGE_SUBMITTED", "CHANGE", id, "emp1", null, null, NOON);
    signIn("auditor1");

    String page = page("/audit?record=" + encoded(pattern.formatted(id)));

    assertTrue(has(page, "empty-state"));
    assertTrue(page.contains("Bu aralıkta denetim kaydı yok"));
    assertFalse(has(page, "tbl-audit"));
  }

  @Test
  void emptyLogSaysSoAndTheFiltersKeepTheirValues() throws Exception {
    signIn("auditor1");

    assertTrue(page("/audit").contains("Henüz denetim olayı yok."));
    Long user = idOf("mgr1");
    String page =
        page(
            "/audit?record=chg-7&user="
                + user
                + "&action=RISK_RAISED&from=2026-12-01&to=2026-12-02");

    assertAll(
        () -> assertTrue(tag(page, "input-filter-record").contains("value=\"chg-7\"")),
        () -> assertTrue(isSelected(page, "select-filter-user", user)),
        () -> assertTrue(isSelected(page, "select-filter-action", "RISK_RAISED")),
        () -> assertTrue(tag(page, "input-filter-from").contains("value=\"2026-12-01\"")),
        () -> assertTrue(tag(page, "input-filter-to").contains("value=\"2026-12-02\"")));
  }

  @Test
  void peopleWhoHaveLeftCanStillBeChosen() throws Exception {
    jdbcTemplate.update("UPDATE users SET active = false WHERE username = 'emp2'");
    signIn("sec1");

    String page = page("/audit");

    assertTrue(page.contains("<option value=\"" + idOf("emp2") + "\">Zeynep Arslan</option>"));
  }

  @Test
  void pagesKeepTheFiltersAndNeverRepeatAnEvent() throws Exception {
    Long id = fixture.completeSystemChange("emp1", CRM, "LOW");
    for (int i = 0; i < 25; i++) {
      event("CHANGE_UPDATED", "CHANGE", id, "emp1", null, "{}", NOON);
    }
    signIn("auditor1");

    String url = "/audit?record=CHG-" + id + "&action=CHANGE_UPDATED";
    String first = page(url);
    List<Long> ids = new ArrayList<>(rowIds(first));
    ids.addAll(rowIds(page(url + "&page=1")));

    assertEquals(25, ids.stream().distinct().count());
    assertTrue(
        tag(first, "btn-page-next").contains("record=CHG-" + id + "&amp;action=CHANGE_UPDATED"));
    assertTrue(first.contains("1–20 / 25 kayıt"));
    assertTrue(location(client.get(url + "&page=9")).endsWith("&page=1"));
    assertTrue(location(client.get("/audit?page=2147483647")).endsWith("/audit?page=1"));
    String tab = page("/changes/" + id + "/audit");
    assertEquals(20, rowIds(tab).size());
    assertTrue(tag(tab, "btn-page-next").contains("/changes/" + id + "/audit?page=1"));
    assertTrue(location(client.get("/changes/" + id + "/audit?page=9")).endsWith("/audit?page=1"));
  }

  @Test
  void recordTabTellsWhatHasChanged() throws Exception {
    Long id = fixture.completeSystemChange("emp1", CRM, "LOW");
    act(id, "submit", "{\"version\": 0}");
    Long approved =
        event(
            "STEP_APPROVED",
            "APPROVAL_STEP",
            1L,
            "mgr1",
            null,
            "{\"changeId\": " + id + ", \"stepOrder\": 1}",
            NOON);
    Long result =
        event("RESULT_RECORDED", "CHANGE", id, "emp1", null, "{\"outcome\": \"PARTIAL\"}", NOON);
    signIn("auditor1");

    String page = page("/changes/" + id + "/audit");

    assertAll(
        () -> assertTrue(page.contains("Taslak → Onay bekliyor")),
        () ->
            assertTrue(
                row(page, "row-audit-" + approved).contains("Onay adımı onaylandı (1. adım)")),
        () -> assertTrue(row(page, "row-audit-" + approved).contains("Bekliyor → Onaylandı")),
        () -> assertTrue(row(page, "row-audit-" + result).contains(">Kısmi<")),
        () -> assertTrue(tag(page, "tab-audit").contains("aria-current=\"page\"")),
        () -> assertFalse(tag(page, "tab-info").contains("aria-current")),
        () -> assertFalse(has(page, "record-requester")),
        () -> assertTrue(has(page, "card-timeline")),
        // The auditor has no record list to go back to.
        () -> assertTrue(tag(page, "link-audit").contains("href=\"/audit\"")),
        () -> assertTrue(tag(page, "nav-audit").contains("aria-current=\"page\"")));
  }

  @Test
  void recordWithoutEventsSaysSo() throws Exception {
    Long id = fixture.completeSystemChange("emp1", CRM, "LOW");
    signIn("sec1");

    String page = page("/changes/" + id + "/audit");

    assertTrue(page.contains("Bu kayda ait denetim olayı yok."));
    assertTrue(has(page, "link-changes"));
    assertFalse(has(page, "link-audit"));
  }

  private Long event(
      String action,
      String entityType,
      Long entityId,
      String actor,
      String oldValue,
      String newValue,
      String time) {
    return jdbcTemplate.queryForObject(
        "INSERT INTO audit_logs"
            + " (action, entity_type, entity_id, actor_id, old_value, new_value, created_at)"
            + " VALUES (?, ?, ?, (SELECT id FROM users WHERE username = ?), ?::jsonb, ?::jsonb,"
            + " ?::timestamptz) RETURNING id",
        Long.class,
        action,
        entityType,
        entityId,
        actor,
        oldValue,
        newValue,
        time);
  }

  private void act(Long id, String action, String body) throws Exception {
    HttpResponse<String> response =
        client.postJson("/api/changes/" + id + "/" + action, "emp1", PASSWORD, body);
    assertEquals(200, response.statusCode(), response.body());
  }

  private String withUserIds(String filters, String parameter) {
    return filters
        .replace("user=emp1", parameter + "=" + idOf("emp1"))
        .replace("user=mgr1", parameter + "=" + idOf("mgr1"));
  }

  private Long idOf(String username) {
    return jdbcTemplate.queryForObject(
        "SELECT id FROM users WHERE username = ?", Long.class, username);
  }

  private static String encoded(String text) {
    return URLEncoder.encode(text, StandardCharsets.UTF_8);
  }

  private static List<Long> rowIds(String page) {
    return Pattern.compile("data-testid=\"row-audit-(\\d+)\"")
        .matcher(page)
        .results()
        .map(match -> Long.valueOf(match.group(1)))
        .toList();
  }

  private void signIn(String username) throws Exception {
    client.login(username, PASSWORD);
  }

  private String page(String path) throws Exception {
    HttpResponse<String> response = client.get(path);
    assertEquals(200, response.statusCode(), path);
    return response.body();
  }
}
