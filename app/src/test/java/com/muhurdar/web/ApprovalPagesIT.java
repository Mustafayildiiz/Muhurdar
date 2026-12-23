package com.muhurdar.web;

import static com.muhurdar.support.HtmlPage.countOf;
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
import org.junit.jupiter.api.BeforeEach;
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

/**
 * Approval inbox and the decisions on the record page (docs/05, screens 06 and 07). mgr2 stands in
 * for mgr1 and reads English pages.
 */
@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT)
@ActiveProfiles("test")
@Testcontainers
class ApprovalPagesIT {

  @Container @ServiceConnection
  static final PostgreSQLContainer POSTGRES = new PostgreSQLContainer("postgres:17-alpine");

  private static final String INBOX = "/approvals";
  private static final String CHANGES = "/changes";
  private static final String CRM = "Müşteri Yönetimi (CRM)";

  @LocalServerPort private int port;

  @Autowired private JdbcTemplate jdbcTemplate;

  private ChangeFixture fixture;
  private HttpTestClient client;

  @BeforeEach
  void resetData() throws Exception {
    client = new HttpTestClient(port);
    assertEquals(204, client.api("POST", "/api/test/reset", null, null).statusCode());
    fixture = new ChangeFixture(jdbcTemplate);
  }

  @Test
  void inboxShowsWhatWaitsForTheUser() throws Exception {
    Long id = submitted("emp1");
    signIn("mgr1");

    String page = page(INBOX);

    String row = row(page, "row-approval-" + id);
    assertAll(
        () -> assertEquals(1, countOf(page, "row-approval-")),
        () -> assertTrue(page.contains(">Sıra bende (1)<")),
        () -> assertTrue(has(page, "tbl-approvals")),
        () -> assertFalse(has(page, "tbl-approvals-delegated")),
        () -> assertTrue(row.contains(">CHG-" + id + "<")),
        () -> assertTrue(row.contains(">Bakım<")),
        () -> assertTrue(row.contains(">Talep sahibi: Can Yılmaz<")),
        () -> assertTrue(row.contains("badge-risk-low")),
        () -> assertFalse(row.contains("adına")),
        () ->
            assertTrue(
                tag(page, "btn-approve-" + id)
                    .contains("data-decision-action=\"/approvals/" + id + "/approve\"")),
        () ->
            assertTrue(
                tag(page, "btn-approve-" + id).contains("Sıradaki adım: Sistem sahibi onayı.")),
        () ->
            assertTrue(
                tag(page, "btn-reject-" + id)
                    .contains("data-decision-version=\"" + versionOf(id) + "\"")),
        () -> assertTrue(tag(page, "nav-approvals").contains("aria-current=\"page\"")),
        () -> assertTrue(page.contains(">(1 kayıt karar bekliyor)<")),
        () -> assertFalse(tag(page, "modal-reject").contains("data-decision-open")),
        () -> assertFalse(page.contains("??"), "missing message"));
  }

  @Test
  void delegateSeesForWhomTheStepsAre() throws Exception {
    Long id = submitted("emp1");
    submitted("emp2");
    signIn("mgr2");

    String page = page(INBOX);

    assertAll(
        () -> assertTrue(page.contains(">My turn (1)<")),
        () -> assertTrue(page.contains(">As a delegate (1) · for Burak Demir<")),
        () -> assertTrue(has(page, "tbl-approvals-delegated")),
        () -> assertTrue(row(page, "row-approval-" + id).contains(">As a delegate · for Burak")),
        () -> assertTrue(tag(page, "btn-approve-" + id).contains("Next step: System owner")),
        () -> assertTrue(page.contains(">(2 waiting for a decision)<")),
        () -> assertFalse(page.contains("??"), "missing message"));
  }

  @Test
  void emptyInboxSaysSo() throws Exception {
    submitted("emp1");
    signIn("owner1");

    String page = page(INBOX);

    assertTrue(has(page, "empty-state"));
    assertTrue(page.contains(">Onayınızı bekleyen kayıt yok<"));
    assertFalse(has(page, "modal-approve"));
    assertFalse(has(page, "badge-approvals"));
  }

  @Test
  void longInboxIsPaged() throws Exception {
    for (int i = 0; i < 21; i++) {
      Long id = fixture.completeSystemChange("emp1", CRM, "LOW");
      jdbcTemplate.update("UPDATE changes SET status = 'PENDING_APPROVAL' WHERE id = ?", id);
      fixture.approvalStep(id, 1, "MANAGER", "mgr1");
    }
    signIn("mgr1");

    String page = page(INBOX);

    assertEquals(20, countOf(page, "row-approval-"));
    assertTrue(page.contains(">Sıra bende<"), "the lines of one page are not the total");
    assertTrue(page.contains(">1–20 / 21 kayıt<"));
    assertEquals(1, countOf(page(INBOX + "?page=1"), "row-approval-"));
    assertTrue(location(client.get(INBOX + "?page=7")).endsWith("/approvals?page=1"));
  }

  @Test
  void rowIsApprovedFromTheInbox() throws Exception {
    Long id = submitted("emp1");
    signIn("mgr1");

    HttpResponse<String> response = decide(INBOX, id, "approve", versionOf(id), "");

    assertEquals(302, response.statusCode(), response.body());
    assertTrue(location(response).endsWith(INBOX));
    String page = page(INBOX);
    assertTrue(page.contains(">CHG-" + id + " için onayınız kaydedildi.<"));
    assertTrue(has(page, "empty-state"));
    assertFalse(has(page(INBOX), "toast-success"), "said once");
  }

  @Test
  void rejectionWithoutAReasonOpensItsDialogAgain() throws Exception {
    Long id = submitted("emp1");
    long version = versionOf(id);
    signIn("mgr1");

    for (String path : new String[] {INBOX, CHANGES}) {
      HttpResponse<String> response = decide(path, id, "reject", version, " ");

      String page = response.body();
      assertAll(
          path,
          () -> assertEquals(422, response.statusCode()),
          () -> assertTrue(tag(page, "modal-reject").contains("data-decision-open")),
          () -> assertTrue(page.contains("action=\"" + path + "/" + id + "/reject\"")),
          () -> assertTrue(page.contains("name=\"version\" value=\"" + version + "\"")),
          () -> assertTrue(tag(page, "input-reject-reason").contains("is-invalid")),
          () -> assertTrue(page.contains(">Red gerekçesi zorunludur.<")),
          () -> assertFalse(has(page, "alert-api-error")),
          () -> assertFalse(has(page, "alert-submit-error")));
    }
    assertEquals("PENDING_APPROVAL", statusOf(id));
  }

  @Test
  void rejectedDraftTellsItsRequesterWhy() throws Exception {
    Long id = submitted("emp1");
    signIn("mgr1");

    HttpResponse<String> response =
        decide(INBOX, id, "reject", versionOf(id), "Doğrulama adımı <yok>");

    assertTrue(location(response).endsWith(INBOX), response.body());
    assertTrue(page(INBOX).contains(">CHG-" + id + " taslağa döndü. Talep sahibi"));

    signIn("emp1");
    String draft = page(CHANGES + "/" + id);
    assertAll(
        () -> assertTrue(draft.contains(">Reddedildi: revizyon 2 taslağı<")),
        () -> assertTrue(draft.contains(">“Doğrulama adımı &lt;yok&gt;” · Burak Demir, ")),
        () -> assertTrue(draft.contains(">Düzenleyip yeniden onaya gönderin.<")),
        () -> assertTrue(has(draft, "btn-edit")),
        () -> assertTrue(has(draft, "timeline-preview")));

    assertEquals(
        302, post(CHANGES + "/" + id + "/submit", "version=" + versionOf(id)).statusCode());
    assertFalse(has(page(CHANGES + "/" + id), "alert-rejected"));
  }

  @Test
  void approverDecidesOnTheRecordPage() throws Exception {
    Long id = submitted("emp1");
    signIn("mgr1");
    String record = CHANGES + "/" + id;

    String before = page(record);
    HttpResponse<String> response = decide(CHANGES, id, "approve", versionOf(id), "Uygun\r\nsaat");
    String after = page(record);

    String step = item(after, "approval-step-1");
    assertAll(
        () -> assertTrue(has(before, "link-approvals")),
        () -> assertTrue(tag(before, "nav-approvals").contains("aria-current=\"page\"")),
        () -> assertTrue(before.contains(">Karar bekleniyor (sizin sıranız)<")),
        () ->
            assertTrue(
                tag(before, "btn-reject")
                    .contains("data-decision-action=\"/changes/" + id + "/reject\"")),
        () -> assertTrue(location(response).endsWith(record), response.body()),
        () -> assertTrue(has(after, "toast-success")),
        () -> assertTrue(step.contains(">Onayladı<")),
        () -> assertTrue(step.contains(">Uygun\nsaat<")),
        () -> assertFalse(has(after, "btn-approve")),
        () -> assertFalse(has(after, "modal-approve")),
        () -> assertTrue(tag(after, "nav-changes").contains("aria-current=\"page\"")),
        () -> assertTrue(after.contains(">Karar bekleniyor (sırası geldi)<")));

    signIn("owner1");
    assertTrue(tag(page(record), "btn-approve").contains("Bu son onay; kayıt Onaylandı"));
    signIn("emp1");
    assertFalse(has(page(record), "btn-approve"));
  }

  @Test
  void timelineNamesTheDelegateWhoDecided() throws Exception {
    Long id = submitted("emp1");
    signIn("mgr2");
    assertTrue(
        page(CHANGES + "/" + id).contains(">Waiting for a decision (your turn as a delegate)<"));

    decide(INBOX, id, "approve", versionOf(id), "no");

    signIn("emp1");
    String step = item(page(CHANGES + "/" + id), "approval-step-1");
    assertTrue(step.contains(">Burak Demir<"));
    assertTrue(step.contains(">Onayladı · Elif Kaya (vekil olarak)<"), step);
    assertTrue(step.contains(">no<"), "a comment that Thymeleaf would take for false");
  }

  @Test
  void decisionOnAnOldVersionIsRefusedWithItsOwnTitle() throws Exception {
    Long id = submitted("emp1");
    long version = versionOf(id);
    signIn("mgr1");
    decide(INBOX, id, "reject", version, "Plan eksik");

    // The record is a draft by now, but nobody has tried to submit it.
    for (String path : new String[] {INBOX, CHANGES}) {
      HttpResponse<String> response = decide(path, id, "approve", version, "");

      String page = response.body();
      assertAll(
          path,
          () -> assertEquals(409, response.statusCode()),
          () -> assertTrue(has(page, "alert-api-error")),
          () -> assertTrue(page.contains(">CONCURRENT_MODIFICATION<")),
          () -> assertTrue(page.contains(">İşlem yapılamadı<")),
          () -> assertFalse(page.contains(">Onaya gönderilemedi<")));
    }
  }

  @Test
  void commentHasALimitThatCountsLineBreaksOnce() throws Exception {
    Long id = submitted("emp1");
    signIn("mgr1");

    HttpResponse<String> tooLong = decide(CHANGES, id, "reject", versionOf(id), "a".repeat(1001));
    assertEquals(400, tooLong.statusCode());
    assertTrue(tag(tooLong.body(), "modal-reject").contains("data-decision-open"));
    assertTrue(tooLong.body().contains(">En fazla 1000 karakter girin.<"));

    HttpResponse<String> longest =
        decide(CHANGES, id, "reject", versionOf(id), "a".repeat(998) + "\r\nb");
    assertEquals(302, longest.statusCode(), longest.body());
  }

  @ParameterizedTest
  @ValueSource(strings = {"approve", "reject"})
  void reloadingARefusedDecisionLeadsBack(String action) throws Exception {
    Long id = submitted("emp1");
    signIn("mgr1");

    assertTrue(location(client.get(INBOX + "/" + id + "/" + action)).endsWith(INBOX));
    assertTrue(
        location(client.get(CHANGES + "/" + id + "/" + action)).endsWith(CHANGES + "/" + id));
  }

  private Long submitted(String requester) throws Exception {
    Long id = fixture.completeSystemChange(requester, CRM, "LOW");
    HttpResponse<String> response =
        client.postJson(
            "/api/changes/" + id + "/submit",
            requester,
            HttpTestClient.SEED_PASSWORD,
            "{\"version\": 0}");
    assertEquals(200, response.statusCode(), response.body());
    return id;
  }

  private void signIn(String username) throws Exception {
    client = new HttpTestClient(port);
    assertEquals(302, client.login(username, HttpTestClient.SEED_PASSWORD).statusCode());
  }

  private String page(String path) throws Exception {
    HttpResponse<String> response = client.get(path);
    assertEquals(200, response.statusCode(), path);
    return response.body();
  }

  private HttpResponse<String> decide(
      String path, Long id, String action, long version, String comment) throws Exception {
    return post(
        path + "/" + id + "/" + action,
        "version=" + version + "&comment=" + URLEncoder.encode(comment, StandardCharsets.UTF_8));
  }

  private HttpResponse<String> post(String path, String form) throws Exception {
    return client.postForm(path, form + "&_csrf=" + client.csrfToken());
  }

  private long versionOf(Long id) {
    return jdbcTemplate.queryForObject("SELECT version FROM changes WHERE id = ?", Long.class, id);
  }

  private String statusOf(Long id) {
    return jdbcTemplate.queryForObject("SELECT status FROM changes WHERE id = ?", String.class, id);
  }
}
