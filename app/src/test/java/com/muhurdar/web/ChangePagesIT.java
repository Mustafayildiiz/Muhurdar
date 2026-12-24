package com.muhurdar.web;

import static com.muhurdar.support.HtmlPage.countOf;
import static com.muhurdar.support.HtmlPage.has;
import static com.muhurdar.support.HtmlPage.isSelected;
import static com.muhurdar.support.HtmlPage.item;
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
import java.time.Instant;
import java.util.List;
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

/** Record list, record detail and the system change form (docs/05, screens 03, 04 and 06). */
@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT)
@ActiveProfiles("test")
@Testcontainers
class ChangePagesIT {

  @Container @ServiceConnection
  static final PostgreSQLContainer POSTGRES = new PostgreSQLContainer("postgres:17-alpine");

  private static final String CHANGES = "/changes";
  private static final String NEW = "/changes/new";
  private static final String ERP = "Muhasebe (ERP)";
  private static final String HR = "İnsan Kaynakları (İK)";
  private static final Instant DAY = Instant.parse("2026-12-10T09:00:00Z");

  @LocalServerPort private int port;

  @Autowired private JdbcTemplate jdbcTemplate;

  private ChangeFixture fixture;
  private HttpTestClient client;

  @BeforeEach
  void resetDataAndSignIn() throws Exception {
    client = new HttpTestClient(port);
    assertEquals(204, client.api("POST", "/api/test/reset", null, null).statusCode());
    fixture = new ChangeFixture(jdbcTemplate);
    signIn("emp1");
  }

  @Test
  void listShowsTheRecordsTheUserMaySeeNewestFirst() throws Exception {
    Long older = fixture.systemChange("emp1", ERP, "Eski kayıt", "CLOSED", "HIGH", DAY);
    Long newer =
        fixture.systemChange("emp1", ERP, "Yeni kayıt", "DRAFT", "HIGH", DAY.plusSeconds(3600));
    Long foreign = fixture.systemChange("emp2", HR);

    String page = page(CHANGES);

    assertAll(
        () -> assertEquals(2, countOf(page, "row-change-")),
        () -> assertFalse(has(page, "row-change-" + foreign)),
        () ->
            assertTrue(
                page.indexOf("row-change-" + newer) < page.indexOf("row-change-" + older),
                "newest first"),
        () -> assertTrue(row(page, "row-change-" + newer).contains(">CHG-" + newer + "<")),
        () -> assertTrue(row(page, "row-change-" + newer).contains("badge-status-draft")),
        () -> assertTrue(row(page, "row-change-" + newer).contains(">10.12.2026 13:00<")),
        () -> assertTrue(row(page, "row-change-" + older).contains("badge-status-closed")),
        () -> assertTrue(row(page, "row-change-" + older).contains(">Sistem değişikliği<")),
        () -> assertTrue(page.contains(">1–2 / 2 kayıt<")),
        () -> assertFalse(has(page, "btn-clear-filters")),
        () -> assertFalse(page.contains("??"), "missing message"));
  }

  @Test
  void emptyListDiffersFromFiltersThatMatchNothing() throws Exception {
    String empty = page(CHANGES);
    assertTrue(empty.contains(">Henüz kayıt yok<"));
    assertFalse(has(empty, "btn-clear-filters"));

    String nothingFound = page(CHANGES + "?q=yok");
    assertTrue(nothingFound.contains(">Aramayla eşleşen kayıt yok<"));
    assertEquals(1, countOf(nothingFound, "empty-state"));
    assertEquals(1, countOf(nothingFound, "btn-clear-filters"));
  }

  @Test
  void filtersInUseAreShownAndCanBeRemovedOneByOne() throws Exception {
    Long match = fixture.systemChange("emp1", ERP, "Fatura & rapor", "DRAFT", "HIGH", DAY);
    fixture.systemChange("emp1", ERP, "Fatura arşivi", "CLOSED", "HIGH", DAY);

    String page =
        page(
            CHANGES
                + "?q="
                + encode("fatura & rapor")
                + "&status=DRAFT&type=SYSTEM_CHANGE&riskLevel=HIGH&from=2026-12-10&to=2026-12-10");

    assertAll(
        () -> assertEquals(1, countOf(page, "row-change-")),
        () -> assertTrue(has(page, "row-change-" + match)),
        () -> assertEquals(6, countOf(page, "chip-filter-")),
        () -> assertTrue(page.contains(">Durum: Taslak<")),
        () -> assertTrue(page.contains(">Tür: Sistem değişikliği<")),
        () -> assertTrue(page.contains(">Risk: Yüksek<")),
        () -> assertTrue(page.contains(">Başlangıç tarihi: 10.12.2026<")),
        () -> assertTrue(page.contains(">Arama: fatura &amp; rapor<")),
        () -> assertTrue(isSelected(page, "DRAFT")),
        () -> assertTrue(tag(page, "input-filter-from").contains("value=\"2026-12-10\"")),
        () -> assertTrue(tag(page, "input-filter-text").contains("value=\"fatura &amp; rapor\"")),
        () -> assertTrue(tag(page, "input-global-search").contains("fatura &amp; rapor")),
        () ->
            assertTrue(
                tag(page, "chip-filter-status")
                    .contains(
                        "href=\"/changes?q=fatura%20%26%20rapor&amp;type=SYSTEM_CHANGE"
                            + "&amp;riskLevel=HIGH&amp;from=2026-12-10&amp;to=2026-12-10\""),
                tag(page, "chip-filter-status")),
        () -> assertFalse(page.contains("??"), "missing message"));
  }

  @Test
  void aFilterFormWithoutValuesIsNoFilter() throws Exception {
    fixture.systemChange("emp1", ERP);

    String page = page(CHANGES + "?q=&status=&type=&riskLevel=&from=&to=");

    assertEquals(1, countOf(page, "row-change-"));
    assertEquals(0, countOf(page, "chip-filter-"));
  }

  @Test
  void listIsPagedAndAPageBeyondTheEndLeadsToTheLastOne() throws Exception {
    for (int number = 0; number < 21; number++) {
      fixture.systemChange("emp1", ERP);
    }

    assertEquals(20, countOf(page(CHANGES), "row-change-"));
    String second = page(CHANGES + "?status=DRAFT&page=1");
    assertEquals(1, countOf(second, "row-change-"));
    assertTrue(second.contains(">21–21 / 21 kayıt<"));

    HttpResponse<String> beyond = client.get(CHANGES + "?status=DRAFT&page=9");
    assertEquals(302, beyond.statusCode());
    assertTrue(location(beyond).endsWith("/changes?status=DRAFT&page=1"), location(beyond));
  }

  @Test
  void savedDraftIsShownWithItsDetails() throws Exception {
    String form = page(NEW);
    assertAll(
        () -> assertEquals(6, form.split("<option value=\"\\d+\"", -1).length),
        () -> assertTrue(form.contains(">Muhasebe (ERP) (risk: Yüksek)<")),
        () -> assertEquals(3, countOf(form, "checkbox-checklist-suggestion-")),
        () -> assertFalse(form.contains("name=\"version\"")),
        () -> assertFalse(form.contains("??"), "missing message"));

    HttpResponse<String> saved =
        post(
            NEW,
            form("Sürüm <b>yükseltme</b>", ERP, "HIGH")
                + "&steps="
                + encode("1. Yedek\r\n2. Yükselt")
                + "&plannedAt=2099-12-18T23:00&checklist="
                + encode("Yedek alındı"));

    Long id = onlyRecord();
    assertEquals(302, saved.statusCode(), saved.body());
    assertTrue(location(saved).endsWith(CHANGES + "/" + id), location(saved));
    String page = page(CHANGES + "/" + id);
    assertAll(
        () -> assertTrue(has(page, "toast-success")),
        () -> assertTrue(page.contains(">CHG-" + id + "<")),
        () -> assertTrue(page.contains(">Sürüm &lt;b&gt;yükseltme&lt;/b&gt;<")),
        () -> assertTrue(tag(page, "badge-status").contains("badge-status-draft")),
        () -> assertTrue(tag(page, "badge-risk").contains("badge-risk-high")),
        () -> assertTrue(page.contains("taban: Yüksek")),
        () -> assertTrue(page.contains(">Can Yılmaz</dd>")),
        () -> assertTrue(page.contains(">Muhasebe (ERP)</dd>")),
        () -> assertTrue(page.contains(">18.12.2099 23:00<")),
        () -> assertTrue(page.contains(">1. Yedek\n2. Yükselt<")),
        () -> assertTrue(page.contains(">Yedek alındı<")),
        () -> assertTrue(page.contains(">Henüz girilmedi<"), "the missing backout plan"),
        () -> assertTrue(has(page, "timeline-preview")),
        () -> assertTrue(has(page, "btn-edit")),
        () -> assertFalse(page.contains("??"), "missing message"));
    assertFalse(has(page(CHANGES + "/" + id), "toast-success"), "shown once");
  }

  @Test
  void checklistKeepsCommasAndTakesTheItemThatWasNotAddedYet() throws Exception {
    post(
        NEW,
        form("Bakım", ERP, "HIGH")
            + "&checklist="
            + encode("Yedek alındı, doğrulandı")
            + "&checklistItem="
            + encode(" Ekip hazır "));

    assertEquals(
        "[\"Yedek alındı, doğrulandı\", \"Ekip hazır\"]",
        jdbcTemplate.queryForObject(
            "SELECT checklist::text FROM system_change_details", String.class));

    String edit = page(CHANGES + "/" + onlyRecord() + "/edit");
    assertAll(
        () -> assertTrue(tag(edit, "checkbox-checklist-1").contains("checked")),
        () -> assertTrue(edit.contains(">Yedek alındı, doğrulandı<")),
        () -> assertTrue(tag(edit, "checkbox-checklist-2").contains("value=\"Ekip hazır\"")),
        () -> assertEquals(3, countOf(edit, "checkbox-checklist-suggestion-")));
  }

  @ParameterizedTest(name = "{0} {1} {2} -> {4}")
  @CsvSource({
    "'', HIGH, '', 400, error-change-title, VALIDATION_FAILED",
    "Bakım, MEDIUM, '', 422, error-change-risk, RISK_BELOW_FLOOR",
    "Bakım, HIGH, 2020-01-01T10:00, 422, error-change-planned, PLANNED_AT_IN_PAST",
    "Bakım, '', '', 400, error-change-risk, VALIDATION_FAILED"
  })
  void rejectedFormIsShownAgainWithTheInput(
      String title, String risk, String plannedAt, int status, String errorTestId, String code)
      throws Exception {
    HttpResponse<String> response =
        post(
            NEW,
            form(title, ERP, risk)
                + "&plannedAt="
                + plannedAt
                + "&backoutPlan="
                + encode("Geri dön")
                + "&checklist="
                + encode("Özel madde"));

    String page = response.body();
    assertAll(
        () -> assertEquals(status, response.statusCode()),
        () -> assertTrue(has(page, "alert-api-error")),
        () -> assertTrue(page.contains(">" + code + "<")),
        () -> assertTrue(has(page, errorTestId), errorTestId),
        () -> assertTrue(tag(page, "input-title").contains("value=\"" + title + "\"")),
        () -> assertTrue(tag(page, "input-planned-at").contains("value=\"" + plannedAt + "\"")),
        () ->
            assertTrue(
                page.matches("(?s).*<option value=\"" + systemId(ERP) + "\"[^>]* selected.*")),
        () -> assertTrue(page.contains(">Geri dön</textarea>")),
        () -> assertTrue(tag(page, "checkbox-checklist-1").contains("value=\"Özel madde\"")),
        () -> assertFalse(page.contains("??"), "missing message"));
    assertEquals(0, count("changes"));
  }

  @Test
  void lineBreaksCountOnceLikeInTheBrowser() throws Exception {
    // 4000 characters for the browser, 5999 in the request.
    String text = "a\r\n".repeat(1999) + "bc";

    HttpResponse<String> response =
        post(
            NEW,
            "title=A&description="
                + encode(text)
                + "&steps="
                + encode(text)
                + "&backoutPlan="
                + encode(text)
                + "&riskLevel=HIGH&targetSystemId="
                + systemId(ERP));

    assertEquals(302, response.statusCode(), response.body());
    assertEquals(
        4000,
        jdbcTemplate.queryForObject("SELECT length(description) FROM changes", Integer.class));
    assertEquals(
        400,
        post(NEW, form("A", ERP, "HIGH") + "&steps=" + encode(text + "d")).statusCode(),
        "one character too many");
  }

  @Test
  void unknownTargetSystemIsReportedAtItsField() throws Exception {
    HttpResponse<String> response =
        post(NEW, "title=A&description=B&riskLevel=HIGH&targetSystemId=999999");

    assertEquals(422, response.statusCode());
    assertTrue(has(response.body(), "error-change-system"));
  }

  @Test
  void draftIsEditedAndAnOldVersionCannotOverwriteIt() throws Exception {
    post(NEW, form("Bakım", ERP, "HIGH") + "&plannedAt=2099-12-18T23:00");
    String url = CHANGES + "/" + onlyRecord() + "/edit";
    String edit = page(url);
    String version = version(edit);
    assertAll(
        () -> assertTrue(tag(edit, "input-title").contains("value=\"Bakım\"")),
        () -> assertTrue(tag(edit, "input-planned-at").contains("value=\"2099-12-18T23:00\"")),
        () -> assertTrue(isSelected(edit, "HIGH")),
        () -> assertTrue(edit.contains(">CHG-" + onlyRecord() + " düzenle (revizyon 1)<")),
        () -> assertFalse(edit.contains("??"), "missing message"));

    HttpResponse<String> saved =
        post(url, form("Yeni başlık", ERP, "HIGH") + "&version=" + version);
    assertEquals(302, saved.statusCode(), saved.body());
    assertTrue(page(CHANGES).contains(">Yeni başlık<"));

    // The second try sends what the page contains, and it must fail again.
    String sent = version;
    for (int attempt = 0; attempt < 2; attempt++) {
      HttpResponse<String> stale = post(url, form("Eski sekme", ERP, "HIGH") + "&version=" + sent);
      assertEquals(409, stale.statusCode());
      assertTrue(stale.body().contains(">CONCURRENT_MODIFICATION<"));
      assertTrue(tag(stale.body(), "input-title").contains("value=\"Eski sekme\""));
      sent = version(stale.body());
      assertEquals(version, sent);
    }
    assertTrue(page(CHANGES).contains(">Yeni başlık<"));
  }

  @Test
  void onlyTheRequesterMayEditAndOnlyADraft() throws Exception {
    Long draft = fixture.systemChange("emp1", ERP);
    Long closed = fixture.systemChange("emp1", ERP, "Bitti", "CLOSED", "HIGH", DAY);
    assertFalse(has(page(CHANGES + "/" + closed), "btn-edit"));
    assertTrue(location(client.get(CHANGES + "/" + closed + "/edit")).endsWith("/" + closed));

    signIn("mgr1");
    assertFalse(has(page(CHANGES + "/" + draft), "btn-edit"));
    assertTrue(location(client.get(CHANGES + "/" + draft + "/edit")).endsWith("/" + draft));
    assertEquals(
        403,
        post(CHANGES + "/" + draft + "/edit", form("X", ERP, "HIGH") + "&version=0").statusCode());

    signIn("emp2");
    assertEquals(404, client.get(CHANGES + "/" + draft).statusCode());
    assertEquals(404, client.get(CHANGES + "/" + draft + "/edit").statusCode());
    assertEquals(
        404,
        post(CHANGES + "/" + draft + "/edit", form("X", ERP, "HIGH") + "&version=0").statusCode());
  }

  @Test
  void draftShowsItsChainAndIsSubmitted() throws Exception {
    Long id = fixture.completeSystemChange("emp1", ERP, "HIGH");
    String url = CHANGES + "/" + id;
    String draft = page(url);
    assertAll(
        () -> assertTrue(has(draft, "timeline-preview")),
        () -> assertEquals(3, countOf(draft, "approval-step-")),
        () -> assertTrue(item(draft, "approval-step-1").contains(">Burak Demir<")),
        () -> assertTrue(item(draft, "approval-step-1").contains(">Onaya gönderilince açılır<")),
        () -> assertTrue(item(draft, "approval-step-3").contains(">Güvenlik<")),
        () -> assertFalse(draft.contains("md-step-current")),
        () -> assertFalse(draft.contains("??"), "missing message"));

    HttpResponse<String> response = post(url + "/submit", "version=" + version(draft));

    assertEquals(302, response.statusCode(), response.body());
    assertTrue(location(response).endsWith(url));
    String pending = page(url);
    assertAll(
        () -> assertTrue(pending.contains("CHG-" + id + " yöneticinizin onayına gitti.")),
        () -> assertTrue(has(pending, "alert-pending-locked")),
        () -> assertFalse(has(pending, "timeline-preview")),
        () -> assertEquals(1, pending.split("md-step-current", -1).length - 1),
        () -> assertTrue(tag(pending, "approval-step-1").contains("aria-current=\"step\"")),
        () -> assertTrue(item(pending, "approval-step-2").contains(">Sırada bekliyor<")),
        () -> assertFalse(has(pending, "btn-submit")),
        () -> assertFalse(has(pending, "btn-edit")),
        () -> assertFalse(pending.contains("??"), "missing message"));

    signIn("mgr1");
    assertFalse(has(page(url), "alert-pending-locked"));
  }

  @Test
  void secondSubmissionDoesNotDenyTheFirst() throws Exception {
    Long id = fixture.completeSystemChange("emp1", ERP, "HIGH");
    String url = CHANGES + "/" + id;
    assertEquals(302, post(url + "/submit", "version=0").statusCode());

    HttpResponse<String> second = post(url + "/submit", "version=0");

    String page = second.body();
    assertAll(
        () -> assertEquals(409, second.statusCode()),
        () -> assertTrue(page.contains("badge-status-pending")),
        () -> assertTrue(page.contains(">INVALID_STATE_TRANSITION<")),
        () -> assertTrue(page.contains(">İşlem yapılamadı<")),
        () -> assertFalse(page.contains("Onaya gönderilemedi")));
    assertEquals(3, count("approval_steps"));
  }

  @Test
  void draftEditedMeanwhileIsNotSubmitted() throws Exception {
    Long id = fixture.completeSystemChange("emp1", ERP, "HIGH");
    String url = CHANGES + "/" + id;
    jdbcTemplate.update("UPDATE changes SET version = 1 WHERE id = ?", id);

    HttpResponse<String> response = post(url + "/submit", "version=0");

    String page = response.body();
    assertAll(
        () -> assertEquals(409, response.statusCode()),
        () -> assertTrue(page.contains("badge-status-draft")),
        () -> assertTrue(page.contains(">Onaya gönderilemedi<")),
        () -> assertTrue(page.contains(">CONCURRENT_MODIFICATION<")));
    assertEquals(0, count("approval_steps"));
  }

  @ParameterizedTest
  @ValueSource(strings = {"sec1", "auditor1"})
  void readersCannotSubmitTheDraftOfSomebodyElse(String reader) throws Exception {
    Long id = fixture.completeSystemChange("emp1", ERP, "HIGH");
    String url = CHANGES + "/" + id;
    signIn(reader);

    String page = page(url);
    assertAll(
        () -> assertTrue(page.contains("badge-status-draft")),
        () -> assertTrue(has(page, "timeline-preview")),
        () -> assertFalse(has(page, "btn-submit")),
        () -> assertFalse(has(page, "btn-edit")));
    assertEquals(403, post(url + "/submit", "version=0").statusCode());
    assertEquals(0, count("approval_steps"));
  }

  @Test
  @Tag("R5")
  void incompleteDraftTellsEverythingThatIsMissing() throws Exception {
    Long id = fixture.systemChange("emp1", ERP);
    String url = CHANGES + "/" + id;

    HttpResponse<String> response = post(url + "/submit", "version=0");

    String page = response.body();
    assertAll(
        () -> assertEquals(422, response.statusCode()),
        () -> assertTrue(has(page, "alert-submit-error")),
        () -> assertTrue(page.contains(">Uygulama adımları olmadan onaya gönderilemez.<")),
        () -> assertTrue(page.contains(">Backout planı olmadan onaya gönderilemez.<")),
        () -> assertTrue(page.contains(">Kontrol listesi en az bir madde içermelidir.<")),
        () -> assertTrue(page.contains(">BACKOUT_PLAN_REQUIRED<")),
        () -> assertTrue(has(page, "btn-submit")),
        () -> assertTrue(page.contains("badge-status-draft")));
    // The page keeps this address, so reloading it must lead somewhere.
    assertTrue(location(client.get(url + "/submit")).endsWith(url));
  }

  @Test
  void formSavesAndSubmitsInOneStep() throws Exception {
    String complete =
        form("Bakım", ERP, "HIGH") + "&steps=A&backoutPlan=B&checklist=C&andSubmit=true";

    assertEquals(302, post(NEW, complete).statusCode());

    String url = CHANGES + "/" + onlyRecord();
    assertTrue(page(url).contains("badge-status-pending"));
    assertEquals(
        List.of("CHANGE_CREATED", "CHANGE_SUBMITTED"),
        jdbcTemplate.queryForList(
            "SELECT action FROM audit_logs WHERE entity_type = 'CHANGE' ORDER BY id",
            String.class));
  }

  @Test
  @Tag("R5")
  void newRecordThatCannotBeSubmittedLeavesNoDraft() throws Exception {
    HttpResponse<String> response =
        post(NEW, form("Bakım", ERP, "HIGH") + "&steps=A&andSubmit=true");

    String page = response.body();
    assertAll(
        () -> assertEquals(422, response.statusCode()),
        () -> assertTrue(has(page, "alert-submit-error")),
        () -> assertFalse(has(page, "alert-api-error")),
        () -> assertFalse(has(page, "error-change-steps")),
        () -> assertTrue(has(page, "error-change-backout")),
        () -> assertTrue(has(page, "error-change-checklist")),
        () -> assertTrue(tag(page, "input-title").contains("value=\"Bakım\"")),
        () -> assertFalse(page.contains("??"), "missing message"));
    assertEquals(0, count("changes"));
  }

  @Test
  void editThatCannotBeSubmittedIsNotSaved() throws Exception {
    Long id = fixture.systemChange("emp1", ERP);
    String edit = CHANGES + "/" + id + "/edit";
    String changed = form("Yeni başlık", ERP, "HIGH") + "&andSubmit=true&version=0";

    assertEquals(422, post(edit, changed + "&steps=A").statusCode());
    assertFalse(page(CHANGES + "/" + id).contains(">Yeni başlık<"));

    HttpResponse<String> submitted = post(edit, changed + "&steps=A&backoutPlan=B&checklist=C");
    assertEquals(302, submitted.statusCode(), submitted.body());
    String page = page(CHANGES + "/" + id);
    assertTrue(page.contains(">Yeni başlık<"));
    assertTrue(page.contains("badge-status-pending"));
  }

  @Test
  void draftWithoutASuitableApproverSaysSo() throws Exception {
    Long id = fixture.completeSystemChange("dir1", ERP, "HIGH");
    signIn("dir1");

    String page = page(CHANGES + "/" + id);
    assertTrue(has(page, "empty-timeline"));
    assertTrue(page.contains(">Onay zinciri için uygun onaylayıcı bulunamadı.<"));

    HttpResponse<String> response = post(CHANGES + "/" + id + "/submit", "version=0");
    assertEquals(422, response.statusCode());
    assertTrue(has(response.body(), "alert-submit-error"));
    assertTrue(response.body().contains(">APPROVER_NOT_FOUND<"));
  }

  @Test
  void decidedStepsAreShownWithTheirTime() throws Exception {
    Long id = fixture.systemChange("emp1", ERP, "Bakım", "PENDING_APPROVAL", "HIGH", DAY);
    fixture.approvalStep(id, 1, "MANAGER", "mgr1");
    fixture.approvalStep(id, 2, "SYSTEM_OWNER", "owner1");
    fixture.approvalStep(id, 3, "SECURITY", "sec1");
    decide(id, 1, "APPROVED");

    String pending = page(CHANGES + "/" + id);
    assertAll(
        () -> assertTrue(item(pending, "approval-step-1").contains(">Onayladı<")),
        () -> assertTrue(item(pending, "approval-step-1").contains(">13.12.2026 10:12<")),
        () ->
            assertTrue(
                item(pending, "approval-step-2").contains(">13.12.2026 10:12 tarihinden beri<")),
        () -> assertTrue(item(pending, "approval-step-3").contains("md-step-waiting")));

    decide(id, 2, "REJECTED");
    decide(id, 3, "VOID");
    String decided = page(CHANGES + "/" + id);
    assertAll(
        () -> assertTrue(item(decided, "approval-step-2").contains(">Reddetti<")),
        () ->
            assertTrue(
                item(decided, "approval-step-3")
                    .contains(">13.12.2026 10:12 tarihinde geçersizleşti<")),
        () -> assertFalse(decided.contains("??"), "missing message"));
  }

  @Test
  void auditorReadsARecordWithoutAccessToTheList() throws Exception {
    Long id = fixture.systemChange("emp1", ERP);

    signIn("auditor1");

    String page = page(CHANGES + "/" + id);
    assertFalse(has(page, "link-changes"));
    assertFalse(has(page, "input-global-search"));
    assertFalse(has(page, "btn-edit"));
    assertEquals(403, client.get(CHANGES).statusCode());
    assertEquals(403, client.get(NEW).statusCode());
  }

  @Test
  void accessRequestIsShownWithoutTheFieldsOfASystemChange() throws Exception {
    Long id = fixture.accessRequest("emp1", "emp1", "ERP.PAYMENT_APPROVE");
    fixture.approvalStep(id, 1, "MANAGER", "mgr1");

    String page = page(CHANGES + "/" + id);

    assertAll(
        () -> assertTrue(page.contains(">ACR-" + id + "<")),
        () -> assertTrue(page.contains(">Yetki talebi<")),
        () -> assertFalse(has(page, "record-target-system")),
        () -> assertTrue(page.contains(">Can Yılmaz<"), "target user"),
        () -> assertTrue(page.contains(">ERP.PAYMENT_APPROVE<")),
        () -> assertTrue(has(page, "record-valid-until")),
        () -> assertTrue(page.contains(">Ay sonu<")),
        () -> assertFalse(has(page, "empty-timeline")),
        () ->
            assertTrue(tag(page, "btn-edit").contains("href=\"/access-requests/" + id + "/edit\"")),
        () -> assertFalse(page.contains("??"), "missing message"));
  }

  @Test
  void pagesAreTranslated() throws Exception {
    Long id = fixture.systemChange("emp1", HR);
    post("/preferences/locale", "locale=en");

    for (String path :
        List.of(CHANGES, CHANGES + "?q=x", NEW, CHANGES + "/" + id, CHANGES + "/" + id + "/edit")) {
      assertFalse(page(path).contains("??"), path);
    }
    assertTrue(page(CHANGES).contains(">Dec 10, 2026 12:00 PM<"), page(CHANGES));
    assertTrue(page(CHANGES).contains(">1–1 of 1 records<"));
  }

  private void decide(Long id, int step, String decision) {
    jdbcTemplate.update(
        "UPDATE approval_steps SET decision = ?, decided_at = '2026-12-13T10:12+03:00'"
            + " WHERE change_id = ? AND step_order = ?",
        decision,
        id,
        step);
  }

  private void signIn(String username) throws Exception {
    client = new HttpTestClient(port);
    assertEquals(302, client.login(username, HttpTestClient.SEED_PASSWORD).statusCode());
  }

  private String form(String title, String system, String risk) {
    return "title="
        + encode(title)
        + "&description="
        + encode("Açıklama")
        + "&targetSystemId="
        + systemId(system)
        + "&riskLevel="
        + risk;
  }

  private static String version(String page) {
    return page.replaceFirst("(?s).*name=\"version\" value=\"(\\d+)\".*", "$1");
  }

  private String page(String path) throws Exception {
    HttpResponse<String> response = client.get(path);
    assertEquals(200, response.statusCode(), path);
    return response.body();
  }

  private HttpResponse<String> post(String path, String form) throws Exception {
    return client.postForm(path, form + "&_csrf=" + client.csrfToken());
  }

  private static String encode(String value) {
    return URLEncoder.encode(value, StandardCharsets.UTF_8);
  }

  private Long onlyRecord() {
    return jdbcTemplate.queryForObject("SELECT id FROM changes", Long.class);
  }

  private Integer count(String table) {
    return jdbcTemplate.queryForObject("SELECT count(*) FROM " + table, Integer.class);
  }

  private Long systemId(String name) {
    return jdbcTemplate.queryForObject(
        "SELECT id FROM target_systems WHERE name = ?", Long.class, name);
  }
}
