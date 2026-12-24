package com.muhurdar.web;

import static com.muhurdar.support.HtmlPage.countOf;
import static com.muhurdar.support.HtmlPage.has;
import static com.muhurdar.support.HtmlPage.isSelected;
import static com.muhurdar.support.HtmlPage.item;
import static com.muhurdar.support.HtmlPage.location;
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
import java.time.LocalDate;
import java.time.ZoneId;
import java.time.format.DateTimeFormatter;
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

/** The form of an access request (docs/05, screen 05) and the page of such a record. */
@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT)
@ActiveProfiles("test")
@Testcontainers
class AccessRequestPagesIT {

  @Container @ServiceConnection
  static final PostgreSQLContainer POSTGRES = new PostgreSQLContainer("postgres:17-alpine");

  private static final String NEW = "/access-requests/new";
  private static final String PREVIEW = "/access-requests/preview";

  private final LocalDate today = LocalDate.now(ZoneId.of("Europe/Istanbul"));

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
  void emptyFormIsForTheUserAndOffersEveryPermission() throws Exception {
    jdbcTemplate.update("UPDATE users SET active = FALSE WHERE username = 'emp2'");
    assertTrue(tag(page("/changes"), "btn-new-access-request").contains("href=\"" + NEW + "\""));

    String page = page(NEW);

    assertAll(
        () -> assertTrue(page.contains(">Yeni yetki talebi<")),
        () -> assertTrue(isSelected(page, "user-picker-target", idOf("emp1"))),
        () -> assertTrue(page.contains(">Can Yılmaz (emp1)<")),
        () -> assertFalse(page.contains("(emp2)"), "not active"),
        () -> assertTrue(page.contains("<optgroup label=\"Muhasebe (ERP)\">")),
        () -> assertTrue(page.contains(">ERP.PAYMENT_APPROVE (risk: Yüksek)<")),
        () -> assertTrue(page.contains("data-info=\"Sistem: Muhasebe (ERP) (sahibi ")),
        () -> assertTrue(tag(page, "input-duration").contains("max=\"90\"")),
        () -> assertTrue(has(page, "btn-duration-7")),
        () -> assertTrue(page.contains(">Hedef kullanıcıyı ve yetkiyi seçince burada görünür.<")),
        () -> assertFalse(has(page, "alert-sod-conflict")),
        () -> assertFalse(page.contains("??"), "missing message"));
  }

  @Test
  @Tag("R8")
  void previewShowsTheChainAndTheConflict() throws Exception {
    String low = page(preview("emp1", "ERP.REPORT_VIEW", ""));
    assertAll(
        () -> assertEquals(2, countOf(low, "approval-step-")),
        () -> assertTrue(item(low, "approval-step-1").contains(">Yönetici<")),
        () -> assertTrue(item(low, "approval-step-1").contains(">Onaya gönderilince açılır<")),
        () -> assertFalse(has(low, "alert-sod-conflict")),
        () -> assertFalse(low.contains("<html"), "only a part of a page"));
    assertEquals(3, countOf(page(preview("emp1", "ERP.REPORT_VIEW", "HIGH")), "approval-step-"));

    String conflict = page(preview("emp1", "ERP.PAYMENT_APPROVE", "HIGH"));
    assertAll(
        () -> assertEquals(3, countOf(conflict, "approval-step-")),
        () -> assertTrue(has(conflict, "alert-sod-conflict")),
        () ->
            assertTrue(
                conflict.contains(
                    ">Can Yılmaz zaten ERP.INVOICE_CREATE yetkisine sahip."
                        + " ERP.INVOICE_CREATE ile ERP.PAYMENT_APPROVE aynı kullanıcıda"
                        + " bulunamaz.")));

    String nothing = page(PREVIEW);
    assertTrue(has(nothing, "empty-timeline"));
    assertFalse(has(nothing, "alert-sod-conflict"));
    assertTrue(has(page(PREVIEW + "?targetUserId=99999&permissionId=99999"), "empty-timeline"));

    signIn("emp2");
    String hidden = page(preview("emp1", "ERP.PAYMENT_APPROVE", "HIGH"));
    assertTrue(has(hidden, "alert-sod-conflict"));
    assertFalse(hidden.contains("INVOICE_CREATE"), "no business of emp2");
    assertTrue(hidden.contains("aynı kullanıcıda bulunamayan bir yetkiye sahip"));

    signIn("auditor1");
    assertEquals(403, client.get(PREVIEW).statusCode());
  }

  @Test
  void draftIsNamedAfterWhatItAsksFor() throws Exception {
    HttpResponse<String> saved = post(NEW, form("emp1", "ERP.REPORT_VIEW", "10", "LOW"));

    Long id = onlyRecord();
    assertEquals(302, saved.statusCode());
    assertEquals("/changes/" + id, location(saved).replaceFirst("^https?://[^/]+", ""));
    String page = page("/changes/" + id);
    String lastDay = today.plusDays(10).format(DateTimeFormatter.ofPattern("dd.MM.yyyy"));
    assertAll(
        () -> assertTrue(has(page, "toast-success")),
        () -> assertTrue(page.contains(">ERP.REPORT_VIEW · Can Yılmaz<")),
        () -> assertTrue(page.contains(">" + lastDay + "<")),
        () -> assertTrue(page.contains(">Ay sonu, kapanış<")),
        () -> assertEquals(2, countOf(page, "approval-step-"), "the chain it would get"));

    assertEquals("/access-requests/" + id + "/edit", redirectOf("/changes/" + id + "/edit"));
    String edit = page("/access-requests/" + id + "/edit");
    assertAll(
        () -> assertTrue(tag(edit, "input-duration").contains("value=\"10\"")),
        () -> assertTrue(isSelected(edit, "select-permission", permissionId("ERP.REPORT_VIEW"))),
        () -> assertTrue(isSelected(edit, "LOW")),
        () -> assertTrue(edit.contains(">Ay sonu, kapanış</textarea>")),
        () -> assertEquals(2, countOf(edit, "approval-step-")));

    String path = "/access-requests/" + id + "/edit";
    String version = "&version=" + versionOf(id);
    assertEquals(302, post(path, form("emp2", "CRM.EXPORT", "20", "HIGH") + version).statusCode());
    assertEquals("CRM.EXPORT · " + nameOf("emp2"), titleOf(id));

    jdbcTemplate.update("UPDATE changes SET title = 'Elle yazıldı'");
    version = "&version=" + versionOf(id);
    assertEquals(302, post(path, form("emp1", "CRM.EXPORT", "20", "HIGH") + version).statusCode());
    assertEquals("Elle yazıldı", titleOf(id), "written through the API");
  }

  @Test
  @Tag("R8")
  void conflictKeepsTheFormFromBeingSubmitted() throws Exception {
    HttpResponse<String> refused =
        post(NEW, form("emp1", "ERP.PAYMENT_APPROVE", "30", "HIGH") + "&andSubmit=true");

    String page = refused.body();
    assertAll(
        () -> assertEquals(409, refused.statusCode()),
        () -> assertTrue(page.contains(">Onaya gönderilemedi<")),
        () -> assertTrue(page.contains(">SOD_CONFLICT<")),
        () -> assertTrue(has(page, "alert-sod-conflict")),
        () -> assertTrue(tag(page, "input-duration").contains("max=\"30\"")),
        () -> assertTrue(tag(page, "input-duration").contains("value=\"30\"")),
        () ->
            assertTrue(isSelected(page, "select-permission", permissionId("ERP.PAYMENT_APPROVE"))),
        () -> assertEquals(0, count("changes"), "no draft is left behind"),
        () -> assertFalse(page.contains("??"), "missing message"));

    assertEquals(
        302, post(NEW, form("emp1", "ERP.PAYMENT_APPROVE", "30", "HIGH")).statusCode(), "draft");
    Long id = onlyRecord();
    HttpResponse<String> later = post("/changes/" + id + "/submit", "version=" + versionOf(id));
    assertEquals(409, later.statusCode());
    assertTrue(has(later.body(), "alert-submit-error"));
  }

  @Test
  @Tag("R11")
  void invalidInputIsExplainedBelowItsField() throws Exception {
    String missing =
        assertRefused(400, "targetUserId=&permissionId=&durationDays=&riskLevel=&reason=+");
    for (String field : new String[] {"target", "permission", "duration", "risk", "reason"}) {
      assertTrue(has(missing, "error-access-" + field), field);
    }
    assertTrue(tag(missing, "input-duration").contains("is-invalid"));

    String tooLong = assertRefused(422, form("emp1", "ERP.REPORT_VIEW", "31", "HIGH"));
    assertTrue(has(tooLong, "error-access-duration"));
    assertTrue(tooLong.contains(">DURATION_LIMIT_EXCEEDED<"));
    String over = assertRefused(400, form("emp1", "ERP.REPORT_VIEW", "0", "LOW"));
    assertTrue(over.contains(">Süre bugünden sonra bitmeli; en az 1 gün girin.<"));
    String below = assertRefused(422, form("emp1", "ERP.PAYMENT_APPROVE", "10", "LOW"));
    assertTrue(has(below, "error-access-risk"));
    String unknown =
        assertRefused(
            422, "targetUserId=" + idOf("emp1") + "&permissionId=99999" + rest("10", "LOW"));
    assertTrue(has(unknown, "error-access-permission"));
    assertEquals(0, count("changes"));
  }

  @Test
  void formBelongsToAccessRequestsOfTheUser() throws Exception {
    Long systemChange = fixture.systemChange("emp1", "Muhasebe (ERP)");
    Long foreign = fixture.accessRequest("emp2", "emp2", "CRM.EXPORT");
    Long own = fixture.accessRequest("emp1", "emp1", "CRM.EXPORT");
    String form = form("emp1", "CRM.EXPORT", "10", "HIGH") + "&version=0";

    assertEquals("/changes/" + systemChange, redirectOf(editOf(systemChange)));
    assertEquals(404, post(editOf(systemChange), form).statusCode());
    assertEquals(404, client.get(editOf(foreign)).statusCode());
    assertEquals(404, post(editOf(foreign), form).statusCode());

    jdbcTemplate.update("UPDATE changes SET version = 5 WHERE id = ?", own);
    HttpResponse<String> outdated = post(editOf(own), form);
    assertEquals(409, outdated.statusCode());
    assertTrue(outdated.body().contains(">CONCURRENT_MODIFICATION<"));
    jdbcTemplate.update("UPDATE changes SET status = 'CANCELLED' WHERE id = ?", own);
    assertEquals("/changes/" + own, redirectOf(editOf(own)));

    signIn("auditor1");
    assertEquals(403, client.get(NEW).statusCode());
  }

  @Test
  void draftWhosePeriodIsOverAsksForANewOne() throws Exception {
    Long id = fixture.accessRequest("emp1", "emp1", "CRM.EXPORT", "HIGH", today.minusDays(1));

    HttpResponse<String> refused = post("/changes/" + id + "/submit", "version=0");
    assertEquals(400, refused.statusCode());
    assertTrue(refused.body().contains(">Süre bugünden sonra bitmeli; en az 1 gün girin.<"));

    String edit = page(editOf(id));
    assertTrue(tag(edit, "input-duration").contains("value=\"\""), "a new one is needed");
  }

  @Test
  void approverLearnsThatTheLastApprovalGrantsThePermission() throws Exception {
    Long id = submitted("emp1", "emp1", "ERP.REPORT_VIEW", "LOW");
    signIn("mgr1");
    assertTrue(tag(page("/changes/" + id), "btn-approve").contains("Sıradaki adım: Sistem sahibi"));
    approve(id);
    signIn("owner1");
    assertTrue(tag(page("/changes/" + id), "btn-approve").contains("yetki tanımlanır"));

    approve(id);

    String page = page("/changes/" + id);
    assertAll(
        () -> assertTrue(has(page, "alert-granted")),
        () -> assertFalse(has(page, "alert-closed")),
        () -> assertTrue(page.contains(">Yetki otomatik tanımlandı<")),
        () -> assertTrue(page.contains(">ERP.REPORT_VIEW yetkisi otomatik olarak tanımlandı.<")),
        () -> assertTrue(page.contains(">Başarılı<")),
        () -> assertFalse(page.contains("??"), "missing message"));
  }

  @Test
  @Tag("R8")
  void failedGrantIsNotShownAsASuccess() throws Exception {
    Long id = submitted("emp2", "emp2", "ERP.REPORT_VIEW", "LOW");
    signIn("mgr2");
    approve(id);
    jdbcTemplate.update(
        "INSERT INTO sod_rules (permission_a_id, permission_b_id, description) VALUES ("
            + "(SELECT id FROM permissions WHERE code = 'CRM.CUSTOMER_VIEW'),"
            + " (SELECT id FROM permissions WHERE code = 'ERP.REPORT_VIEW'), 'Test')");
    signIn("owner1");
    approve(id);

    String page = page("/changes/" + id);
    assertAll(
        () -> assertTrue(has(page, "alert-not-granted")),
        () -> assertFalse(has(page, "alert-granted")),
        () -> assertFalse(has(page, "alert-closed")),
        () -> assertTrue(page.contains(">Başarısız (geri alındı)<")),
        () -> assertTrue(page.contains("görevler ayrılığı çakışması oluştu")),
        () -> assertFalse(page.contains("CRM.CUSTOMER_VIEW"), "not everybody may know it"));
  }

  @Test
  void pagesAreTranslated() throws Exception {
    Long id = fixture.accessRequest("emp1", "emp1", "CRM.EXPORT");
    post("/preferences/locale", "locale=en");

    for (String path :
        new String[] {
          NEW, editOf(id), "/changes/" + id, preview("emp1", "ERP.PAYMENT_APPROVE", "HIGH")
        }) {
      assertFalse(page(path).contains("??"), path);
    }
    assertTrue(page(NEW).contains(">New access request<"));
  }

  private String assertRefused(int status, String form) throws Exception {
    HttpResponse<String> response = post(NEW, form);
    assertEquals(status, response.statusCode());
    assertTrue(response.body().contains(">Kaydedilemedi<"));
    assertFalse(response.body().contains("??"), "missing message");
    return response.body();
  }

  private Long submitted(String requester, String target, String permission, String risk)
      throws Exception {
    signIn(requester);
    HttpResponse<String> response =
        post(NEW, form(target, permission, "10", risk) + "&andSubmit=true");
    assertEquals(302, response.statusCode(), response.body());
    Long id = onlyRecord();
    assertTrue(
        page("/changes/" + id).contains("ACR-" + id + " onaya gönderildi."),
        "not \"your\" manager");
    assertEquals(
        "PENDING_APPROVAL",
        jdbcTemplate.queryForObject("SELECT status FROM changes", String.class));
    return id;
  }

  private void approve(Long id) throws Exception {
    assertEquals(302, post("/changes/" + id + "/approve", "version=" + versionOf(id)).statusCode());
  }

  private static String editOf(Long id) {
    return "/access-requests/" + id + "/edit";
  }

  private String preview(String target, String permission, String risk) {
    return PREVIEW
        + "?targetUserId="
        + idOf(target)
        + "&permissionId="
        + permissionId(permission)
        + "&riskLevel="
        + risk;
  }

  private String form(String target, String permission, String days, String risk) {
    return "targetUserId="
        + idOf(target)
        + "&permissionId="
        + permissionId(permission)
        + rest(days, risk);
  }

  private static String rest(String days, String risk) {
    return "&durationDays="
        + days
        + "&riskLevel="
        + risk
        + "&reason="
        + URLEncoder.encode("Ay sonu, kapanış", StandardCharsets.UTF_8);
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

  private String redirectOf(String path) throws Exception {
    HttpResponse<String> response = client.get(path);
    assertEquals(302, response.statusCode(), path);
    return location(response).replaceFirst("^https?://[^/]+", "");
  }

  private HttpResponse<String> post(String path, String form) throws Exception {
    return client.postForm(path, form + "&_csrf=" + client.csrfToken());
  }

  private Long onlyRecord() {
    return jdbcTemplate.queryForObject("SELECT id FROM changes", Long.class);
  }

  private String titleOf(Long id) {
    return jdbcTemplate.queryForObject("SELECT title FROM changes WHERE id = ?", String.class, id);
  }

  private long versionOf(Long id) {
    return jdbcTemplate.queryForObject("SELECT version FROM changes WHERE id = ?", Long.class, id);
  }

  private Integer count(String table) {
    return jdbcTemplate.queryForObject("SELECT count(*) FROM " + table, Integer.class);
  }

  private Long idOf(String username) {
    return jdbcTemplate.queryForObject(
        "SELECT id FROM users WHERE username = ?", Long.class, username);
  }

  private String nameOf(String username) {
    return jdbcTemplate.queryForObject(
        "SELECT full_name FROM users WHERE username = ?", String.class, username);
  }

  private Long permissionId(String code) {
    return jdbcTemplate.queryForObject(
        "SELECT id FROM permissions WHERE code = ?", Long.class, code);
  }
}
