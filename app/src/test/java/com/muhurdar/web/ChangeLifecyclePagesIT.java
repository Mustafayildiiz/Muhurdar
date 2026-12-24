package com.muhurdar.web;

import static com.muhurdar.support.HtmlPage.has;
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
import java.util.ArrayList;
import java.util.List;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import java.util.stream.Stream;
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
import org.springframework.web.util.HtmlUtils;
import org.testcontainers.junit.jupiter.Container;
import org.testcontainers.junit.jupiter.Testcontainers;
import org.testcontainers.postgresql.PostgreSQLContainer;

/**
 * A record from its approval to its end on its page, and the history of its revisions (docs/05,
 * screen 06). mgr2 reads English pages.
 */
@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT)
@ActiveProfiles("test")
@Testcontainers
class ChangeLifecyclePagesIT {

  @Container @ServiceConnection
  static final PostgreSQLContainer POSTGRES = new PostgreSQLContainer("postgres:17-alpine");

  private static final String CHANGES = "/changes/";
  private static final String CRM = "Müşteri Yönetimi (CRM)";
  private static final List<String> BUTTONS =
      List.of(
          "btn-submit",
          "btn-start",
          "btn-result",
          "btn-close",
          "btn-edit",
          "btn-cancel",
          "btn-approve",
          "btn-reject",
          "btn-raise-risk");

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

  @ParameterizedTest(name = "{0}")
  @CsvSource({
    "DRAFT, btn-submit btn-edit btn-cancel",
    "PENDING_APPROVAL, btn-cancel",
    "APPROVED, btn-start btn-edit btn-cancel",
    "IN_PROGRESS, btn-result",
    "IMPLEMENTED, btn-close",
    "CLOSED, ''",
    "CANCELLED, ''"
  })
  void everyStatusShowsOnlyItsButtons(String status, String expected) throws Exception {
    Long id = fixture.completeSystemChange("emp1", CRM, "LOW");
    fixture.approvalStep(id, 1, "MANAGER", "mgr1");
    if (!"PENDING_APPROVAL".equals(status)) {
      jdbcTemplate.update(
          "UPDATE approval_steps SET decision = 'APPROVED', decided_at = now()"
              + " WHERE change_id = ?",
          id);
    }
    jdbcTemplate.update(
        "UPDATE changes SET status = ?, outcome = 'SUCCESS' WHERE id = ?", status, id);

    signIn("emp1");
    String own = page(id);
    assertEquals(expected, buttonsOf(own));
    assertEquals(expected.contains("btn-cancel"), has(own, "modal-cancel"));
    assertEquals(expected.contains("btn-result"), has(own, "modal-result"));
    assertFalse(own.contains("??"), "missing message");

    signIn("auditor1");
    assertEquals("", buttonsOf(page(id)));
    signIn("mgr1");
    assertEquals(
        "PENDING_APPROVAL".equals(status) ? "btn-approve btn-reject btn-raise-risk" : "",
        buttonsOf(page(id)));
  }

  @Test
  @Tag("R3")
  @Tag("R6")
  void requesterTakesAnApprovedChangeToItsEnd() throws Exception {
    Long id = approved();
    signIn("emp1");
    String approved = page(id);
    assertTrue(has(approved, "alert-approved"));
    assertFalse(has(approved, "badge-outcome"));

    assertRedirected(id, act(id, "start", ""));
    String started = page(id);
    assertAll(
        () -> assertTrue(started.contains(">CHG-" + id + " uygulanıyor. Bitince sonucu girin.<")),
        () -> assertTrue(has(started, "alert-in-progress")),
        () -> assertFalse(tag(started, "modal-result").contains("data-dialog-open")));

    assertRedirected(
        id,
        act(id, "result", "&outcome=FAILED_ROLLED_BACK&resultNote=" + encoded("Uymadı\r\nDöndük")));
    String implemented = page(id);
    assertAll(
        () -> assertTrue(implemented.contains(">Sonuç kaydedildi<")),
        () -> assertTrue(tag(implemented, "badge-outcome").contains("badge-outcome-failed")),
        () -> assertTrue(implemented.contains(">Başarısız (geri alındı)<")),
        () -> assertTrue(implemented.contains(">Uymadı\nDöndük</p>")));

    assertRedirected(id, act(id, "close", ""));
    String closed = page(id);
    assertAll(
        () -> assertTrue(has(closed, "alert-closed")),
        () -> assertTrue(has(closed, "record-result")),
        () -> assertFalse(closed.contains("??"), "missing message"));
  }

  @Test
  @Tag("R6")
  void refusedResultOpensTheDialogAgain() throws Exception {
    Long id = approved();
    signIn("emp1");
    act(id, "start", "");

    HttpResponse<String> response = act(id, "result", "&outcome=PARTIAL&resultNote=");
    String page = response.body();
    assertAll(
        () -> assertEquals(422, response.statusCode()),
        () -> assertTrue(tag(page, "modal-result").contains("data-dialog-open")),
        () -> assertTrue(tag(page, "input-result-note").contains("is-invalid")),
        () -> assertFalse(tag(page, "radio-outcome-partial").contains("is-invalid")),
        () -> assertTrue(tag(page, "radio-outcome-partial").contains("checked")),
        () -> assertTrue(page.contains(">Sonuç ve sonuç notu girilmeden kayıt kapatılamaz.<")),
        () -> assertFalse(has(page, "alert-api-error")));

    String withoutOutcome = act(id, "result", "&resultNote=Bitti").body();
    assertAll(
        () -> assertTrue(tag(withoutOutcome, "radio-outcome-success").contains("is-invalid")),
        () -> assertTrue(withoutOutcome.contains(">Bir sonuç seçin.<")),
        () -> assertTrue(withoutOutcome.contains(">Bitti</textarea>")));

    HttpResponse<String> tooLong =
        act(id, "result", "&outcome=SUCCESS&resultNote=" + "x".repeat(4001));
    assertEquals(400, tooLong.statusCode());
    assertTrue(tooLong.body().contains(">Sonuç notu en fazla 4000 karakter olabilir.<"));
  }

  @Test
  void cancelledRecordTellsWhoCancelledIt() throws Exception {
    Long id = submitted();
    signIn("emp1");
    assertTrue(has(page(id), "alert-cancel-steps"));

    assertRedirected(id, act(id, "cancel", ""));

    String cancelled = page(id);
    assertAll(
        () -> assertTrue(tag(cancelled, "badge-status").contains("badge-status-cancelled")),
        () -> assertTrue(cancelled.contains(" tarihinde iptal etti; bekleyen adımlar geçersiz.<")),
        () -> assertTrue(tag(cancelled, "approval-step-1").contains("md-step-void")));
    signIn("mgr2");
    String forDelegate = page(id);
    assertTrue(forDelegate.contains("; the waiting steps are void.<"));
    assertFalse(forDelegate.contains("??"), "missing message");
  }

  @Test
  void cancellingADraftMentionsNoSteps() throws Exception {
    Long id = fixture.completeSystemChange("emp1", CRM, "LOW");
    signIn("emp1");
    assertFalse(has(page(id), "alert-cancel-steps"));

    assertRedirected(id, act(id, "cancel", ""));

    String cancelled = page(id);
    assertTrue(cancelled.contains(" tarihinde iptal etti.<"));
    assertTrue(has(cancelled, "empty-timeline"));
  }

  @Test
  void refusedActionsAreExplainedOnThePage() throws Exception {
    Long id = approved();
    long old = versionOf(id) - 1;
    signIn("emp1");

    for (String action : List.of("start", "cancel")) {
      HttpResponse<String> response = post(CHANGES + id + "/" + action, "version=" + old);
      assertEquals(409, response.statusCode());
      assertTrue(has(response.body(), "alert-api-error"));
      assertTrue(response.body().contains(">CONCURRENT_MODIFICATION<"));
    }
    HttpResponse<String> early = act(id, "close", "");
    assertEquals(409, early.statusCode());
    assertTrue(early.body().contains(">INVALID_STATE_TRANSITION<"));
    HttpResponse<String> noResultYet = act(id, "result", "&outcome=SUCCESS&resultNote=Bitti");
    assertTrue(has(noResultYet.body(), "alert-api-error"));

    signIn("mgr1");
    HttpResponse<String> foreign = act(id, "cancel", "");
    assertEquals(403, foreign.statusCode());
    assertTrue(foreign.body().contains(">CANCEL_FORBIDDEN<"));
    assertEquals(403, act(id, "start", "").statusCode());
    for (String action : List.of("cancel", "start", "result", "close")) {
      assertTrue(location(client.get(CHANGES + id + "/" + action)).endsWith(CHANGES + id));
    }
  }

  @Test
  @Tag("R4")
  void editingAnApprovedRecordAsksForNewApprovals() throws Exception {
    Long id = approved();
    signIn("emp1");
    assertTrue(has(client.get(CHANGES + id + "/edit").body(), "alert-approved-edit"));

    for (String submit : List.of("", "&andSubmit=true")) {
      assertRedirected(id, edit(id, "Yedekten dön", submit));
      String unchanged = page(id);
      assertTrue(unchanged.contains(">CHG-" + id + " aynı kaldığı için onayları geçerli.<"));
      assertTrue(has(unchanged, "btn-start"));
    }

    assertRedirected(id, edit(id, "Yedekten dön, sına", ""));
    String draft = page(id);
    assertAll(
        () -> assertTrue(draft.contains(">Taslak kaydedildi<")),
        () -> assertTrue(tag(draft, "badge-status").contains("badge-status-draft")),
        () -> assertFalse(has(draft, "alert-returned-risk"), "nobody raised the risk"),
        () -> assertFalse(has(draft, "alert-rejected")),
        () -> assertTrue(item(draft, "revision-2").contains(">Revizyon 2 · Güncel (taslak)<")),
        () ->
            assertTrue(
                item(draft, "revision-1").contains(">Revizyon 1 · Onaydan sonra düzenlendi<")),
        () -> assertFalse(has(draft, "btn-view-diff"), "a draft has no stored copy"));
    assertFalse(has(client.get(CHANGES + id + "/edit").body(), "alert-approved-edit"));
  }

  @Test
  void savingAnApprovedRecordKeepsAPlannedTimeWithSeconds() throws Exception {
    Long id = approved();
    jdbcTemplate.update(
        "UPDATE changes SET planned_at = date_trunc('second', now()) + interval '2 days 7 seconds'"
            + " WHERE id = ?",
        id);
    signIn("emp1");
    String planned =
        tag(client.get(CHANGES + id + "/edit").body(), "input-planned-at")
            .replaceAll("(?s).* value=\"([^\"]*)\".*", "$1");

    assertRedirected(id, edit(id, "Yedekten dön", "&plannedAt=" + encoded(planned)));

    assertTrue(has(page(id), "btn-start"), planned);
  }

  /** A browser sends other line ends than the API stores, and all fields of the form. */
  @Test
  @Tag("R4")
  void sendingTheUntouchedFormKeepsTheApprovals() throws Exception {
    HttpResponse<String> created =
        client.postJson(
            "/api/changes",
            "emp1",
            HttpTestClient.SEED_PASSWORD,
            """
            {"title": "Bakım \\"A&B\\"", "description": "İlk satır\\nİkinci <satır>",
             "targetSystemId": %d, "steps": "1. Durdur\\n2. Yükselt\\n\\n3. Başlat",
             "backoutPlan": "Yedekten dön\\nSına", "checklist": ["Özel madde", "Yedek alındı"],
             "plannedAt": "2030-01-05T22:00:00+03:00", "riskLevel": "MEDIUM"}
            """
                .formatted(systemId()));
    assertEquals(201, created.statusCode(), created.body());
    Long id = jdbcTemplate.queryForObject("SELECT max(id) FROM changes", Long.class);
    api(id, "submit", "emp1");
    api(id, "approve", "mgr1");
    api(id, "approve", "owner1");
    long version = versionOf(id);
    signIn("emp1");

    String fields = untouchedFields(client.get(CHANGES + id + "/edit").body());
    assertTrue(fields.contains("1.+Durdur%0D%0A2."), fields);
    assertRedirected(id, client.postForm(CHANGES + id + "/edit", fields));

    assertTrue(has(page(id), "btn-start"));
    assertEquals(version, versionOf(id));
  }

  @Test
  @Tag("R4")
  void historyShowsTheRevisionsAndTheirDifference() throws Exception {
    Long id = submitted();
    signIn("mgr1");
    post(CHANGES + id + "/reject", "version=" + versionOf(id) + "&comment=no");
    signIn("emp1");
    assertTrue(item(page(id), "revision-1").contains(">no · "));
    edit(id, "Yedekten dön, sına", "&andSubmit=true&plannedAt=2030-01-05T22:00");

    String current = page(id);
    assertAll(
        () -> assertTrue(has(current, "alert-revision-2")),
        () -> assertFalse(has(current, "alert-pending-locked")),
        () -> assertFalse(has(current, "card-revisions")),
        () -> assertTrue(tag(current, "approval-step-1").contains("md-step-current")),
        () -> assertFalse(has(current, "approval-step-r1-1")),
        () -> assertTrue(tag(current, "tab-info").contains("aria-current=\"page\"")));

    String history = get(CHANGES + id + "/revisions");
    assertAll(
        () -> assertTrue(tag(history, "tab-revisions").contains("aria-current=\"page\"")),
        () -> assertFalse(tag(history, "tab-info").contains("aria-current")),
        () -> assertTrue(item(history, "revision-2").contains(">Revizyon 2 · Güncel<")),
        () -> assertFalse(item(history, "revision-2").contains("btn-view-diff")),
        () -> assertTrue(item(history, "revision-1").contains(">Revizyon 1 · Reddedildi<")),
        () -> assertTrue(tag(history, "approval-step-r1-1").contains("md-step-rejected")),
        () -> assertTrue(tag(history, "approval-step-r1-2").contains("md-step-void")),
        () -> assertTrue(tag(history, "approval-step-1").contains("md-step-current")),
        () -> assertFalse(has(history, "record-steps")),
        () -> assertFalse(has(history, "diff-view")));
    assertTrue(
        tag(history, "btn-view-diff")
            .contains(CHANGES + id + "/revisions?from=1&amp;to=2#revision-diff"));

    String difference = get(CHANGES + id + "/revisions?from=1&to=2");
    String plan = row(difference, "diff-backoutPlan");
    assertAll(
        () -> assertTrue(plan.contains(">Yedekten dön</p>")),
        () -> assertTrue(plan.contains(">Yedekten dön, sına</p>")),
        () -> assertTrue(row(difference, "diff-plannedAt").contains(">Henüz girilmedi<")),
        () -> assertTrue(row(difference, "diff-plannedAt").contains(">05.01.2030 22:00<")),
        () -> assertFalse(has(difference, "diff-title")),
        () -> assertFalse(difference.contains("??"), "missing message"));

    assertTrue(has(get(CHANGES + id + "/revisions?from=2&to=2"), "empty-diff"));
    assertEquals(404, client.get(CHANGES + id + "/revisions?from=1&to=9").statusCode());
    signIn("emp2");
    assertEquals(404, client.get(CHANGES + id + "/revisions").statusCode());
  }

  @Test
  void historyOfADraftEndsWithTheChainItWouldGet() throws Exception {
    Long id = submitted();
    signIn("mgr1");
    post(CHANGES + id + "/reject", "version=" + versionOf(id) + "&comment=Eksik");
    signIn("emp1");

    String history = get(CHANGES + id + "/revisions");

    assertAll(
        () -> assertTrue(history.contains(">Revizyon 2 · Taslak<")),
        () -> assertTrue(has(history, "timeline-preview")),
        () -> assertTrue(tag(history, "approval-step-1").contains("md-step-waiting")),
        () -> assertTrue(has(history, "approval-step-r1-1")),
        () -> assertFalse(has(history, "btn-view-diff")));
  }

  @Test
  void passedPlanIsMentionedUntilTheImplementationStarts() throws Exception {
    Long id = approved();
    signIn("emp1");
    assertFalse(has(page(id), "alert-planned-passed"));
    jdbcTemplate.update("UPDATE changes SET planned_at = '2026-01-05T19:00:00Z' WHERE id = ?", id);

    assertTrue(page(id).contains(">Uygulama 05.01.2026 22:00 için planlanmıştı ama henüz"));

    act(id, "start", "");
    assertFalse(has(page(id), "alert-planned-passed"));
  }

  private static String buttonsOf(String page) {
    return String.join(" ", BUTTONS.stream().filter(button -> has(page, button)).toList());
  }

  /** A record of emp1 that waits for mgr1 and then for owner1. */
  private Long submitted() throws Exception {
    Long id = fixture.completeSystemChange("emp1", CRM, "LOW");
    api(id, "submit", "emp1");
    return id;
  }

  private Long approved() throws Exception {
    Long id = submitted();
    api(id, "approve", "mgr1");
    api(id, "approve", "owner1");
    return id;
  }

  private void api(Long id, String action, String user) throws Exception {
    HttpResponse<String> response =
        client.postJson(
            "/api/changes/" + id + "/" + action,
            user,
            HttpTestClient.SEED_PASSWORD,
            "{\"version\": " + versionOf(id) + "}");
    assertEquals(200, response.statusCode(), response.body());
  }

  /** Acts on the present version of the record. */
  private HttpResponse<String> act(Long id, String action, String fields) throws Exception {
    return post(CHANGES + id + "/" + action, "version=" + versionOf(id) + fields);
  }

  /** Saves the record of the fixture with another backout plan. */
  private HttpResponse<String> edit(Long id, String backoutPlan, String fields) throws Exception {
    return act(
        id,
        "edit",
        "&title=%s&description=%s&steps=%s&backoutPlan=%s&checklist=%s&riskLevel=LOW"
                .formatted(
                    Stream.of("Bakım", "Açıklama", "Yükselt", backoutPlan, "Yedek alındı")
                        .map(ChangeLifecyclePagesIT::encoded)
                        .toArray())
            + "&targetSystemId="
            + systemId()
            + fields);
  }

  private Long systemId() {
    return jdbcTemplate.queryForObject(
        "SELECT id FROM target_systems WHERE name = ?", Long.class, CRM);
  }

  /** What a browser sends when the form of a record is saved as it was opened. */
  private static String untouchedFields(String page) {
    int inside = page.indexOf("id=\"change-system\"");
    String form =
        page.substring(page.lastIndexOf("<form", inside), page.indexOf("</form>", inside))
            .replaceAll("(?s)<template.*?</template>", "");
    List<String> fields = new ArrayList<>();
    Matcher input = Pattern.compile("<input\\b[^>]*>").matcher(form);
    while (input.find()) {
      String tag = input.group();
      if (!tag.contains("type=\"checkbox\"") || tag.contains(" checked")) {
        fields.add(field(tag, attribute(tag, "value")));
      }
    }
    Matcher area = Pattern.compile("(?s)(<textarea\\b[^>]*>)(.*?)</textarea>").matcher(form);
    while (area.find()) {
      fields.add(field(area.group(1), area.group(2).replace("\n", "\r\n")));
    }
    Matcher select = Pattern.compile("(?s)(<select\\b[^>]*>)(.*?)</select>").matcher(form);
    while (select.find()) {
      Matcher option = Pattern.compile("<option\\b[^>]*\\sselected[^>]*>").matcher(select.group(2));
      assertTrue(option.find(), select.group(1));
      fields.add(field(select.group(1), attribute(option.group(), "value")));
    }
    return String.join("&", fields);
  }

  private static String field(String tag, String value) {
    return attribute(tag, "name") + "=" + encoded(HtmlUtils.htmlUnescape(value));
  }

  private static String attribute(String tag, String name) {
    Matcher matcher = Pattern.compile("\\s" + name + "=\"([^\"]*)\"").matcher(tag);
    return matcher.find() ? matcher.group(1) : "";
  }

  private static String encoded(String value) {
    return URLEncoder.encode(value, StandardCharsets.UTF_8);
  }

  private static void assertRedirected(Long id, HttpResponse<String> response) {
    assertEquals(302, response.statusCode(), response.body());
    assertTrue(location(response).endsWith(CHANGES + id), location(response));
  }

  private void signIn(String username) throws Exception {
    client = new HttpTestClient(port);
    assertEquals(302, client.login(username, HttpTestClient.SEED_PASSWORD).statusCode());
  }

  private String page(Long id) throws Exception {
    return get(CHANGES + id);
  }

  private String get(String path) throws Exception {
    HttpResponse<String> response = client.get(path);
    assertEquals(200, response.statusCode(), response.body());
    return response.body();
  }

  private HttpResponse<String> post(String path, String form) throws Exception {
    return client.postForm(path, form + "&_csrf=" + client.csrfToken());
  }

  private long versionOf(Long id) {
    return jdbcTemplate.queryForObject("SELECT version FROM changes WHERE id = ?", Long.class, id);
  }
}
