package com.muhurdar.web;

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

/**
 * Raising the risk on the record page, and what the page says afterwards (docs/05, screen 06). mgr2
 * stands in for mgr1 and reads English pages.
 */
@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT)
@ActiveProfiles("test")
@Testcontainers
class RiskRaisePagesIT {

  @Container @ServiceConnection
  static final PostgreSQLContainer POSTGRES = new PostgreSQLContainer("postgres:17-alpine");

  private static final String CHANGES = "/changes/";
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
  void approverRaisesTheRiskToHigh() throws Exception {
    Long id = submitted("MEDIUM");
    signIn("mgr1");

    String page = page(id);
    assertAll(
        () -> assertTrue(has(page, "btn-raise-risk")),
        () -> assertFalse(tag(page, "modal-raise-risk").contains("data-dialog-open")),
        () -> assertTrue(page.contains("<option value=\"HIGH\">Yüksek</option>")),
        () -> assertFalse(page.contains("<option value=\"MEDIUM\"")),
        () -> assertTrue(has(page, "alert-raise-risk-security")),
        () -> assertFalse(has(page, "alert-raise-risk-duration")),
        () -> assertFalse(has(page, "alert-risk-raised")),
        () -> assertFalse(page.contains("??"), "missing message"));

    HttpResponse<String> response = raise(id, "HIGH", "Ödeme etkileniyor");

    assertEquals(302, response.statusCode(), response.body());
    assertTrue(location(response).endsWith(CHANGES + id));
    String raised = page(id);
    assertAll(
        () -> assertTrue(raised.contains(">CHG-" + id + " için yeni risk seviyesi kaydedildi.<")),
        () -> assertTrue(raised.contains(">Risk Yüksek’e çıkarıldı<")),
        () -> assertTrue(tag(raised, "badge-risk").contains("badge-risk-high")),
        () -> assertTrue(item(raised, "approval-step-1").contains(">Ödeme etkileniyor<")),
        () -> assertFalse(item(raised, "approval-step-2").contains("Sonradan eklendi")),
        () ->
            assertTrue(
                item(raised, "approval-step-3").contains(">Sonradan eklendi: risk yükseltildi<")),
        () -> assertTrue(has(raised, "btn-approve")),
        () -> assertFalse(has(raised, "btn-raise-risk")),
        () -> assertFalse(has(raised, "modal-raise-risk")),
        () -> assertFalse(raised.contains("??"), "missing message"));
    assertTrue(has(page(id), "alert-risk-raised"), "also after a reload");
  }

  @Test
  void lowRiskOffersBothLevelsAboveIt() throws Exception {
    Long id = submitted("LOW");
    signIn("mgr2");

    String page = page(id);

    assertAll(
        () -> assertTrue(page.contains("<option value=\"MEDIUM\">Medium</option>")),
        () -> assertTrue(page.contains("<option value=\"HIGH\">High</option>")),
        () -> assertTrue(page.contains(">A security step will be added<")),
        () -> assertFalse(page.contains("??"), "missing message"));

    raise(id, "MEDIUM", "");
    String raised = page(id);
    assertTrue(raised.contains(">The new risk level of CHG-" + id + " is saved.<"));
    assertFalse(has(raised, "alert-risk-raised"), "no step was added");
    assertTrue(has(raised, "btn-raise-risk"));
  }

  @Test
  void onlyTheApproverWhoseTurnItIsGetsTheButton() throws Exception {
    Long id = submitted("LOW");

    for (String user : new String[] {"emp1", "owner1", "sec1", "auditor1"}) {
      signIn(user);
      assertFalse(has(page(id), "btn-raise-risk"), user);
      assertFalse(has(page(id), "modal-raise-risk"), user);
    }
  }

  @Test
  void approverIsWarnedThatALongAccessRequestReturnsToDraft() throws Exception {
    LocalDate validUntil = LocalDate.now(ZoneId.of("Europe/Istanbul")).plusDays(60);
    Long id = fixture.accessRequest("emp1", "emp1", "ERP.INVOICE_CREATE", "MEDIUM", validUntil);
    submit(id);
    signIn("mgr1");

    String page = page(id);
    assertAll(
        () -> assertTrue(has(page, "alert-raise-risk-duration")),
        () -> assertFalse(has(page, "alert-raise-risk-security")),
        () ->
            assertTrue(page.contains(">Talep süresi 60 gün; yüksek riskte azami süre 30 gündür.")));

    assertEquals(302, raise(id, "HIGH", "Kısa tutalım").statusCode());

    String forApprover = page(id);
    assertTrue(forApprover.contains(">Risk Yüksek’e çıkarıldı: revizyon 2 taslağı<"));
    assertFalse(forApprover.contains("Süreyi en fazla 30 güne indirip"));
    signIn("emp1");
    String forRequester = page(id);
    assertAll(
        () -> assertTrue(has(forRequester, "alert-returned-risk")),
        () -> assertFalse(has(forRequester, "alert-rejected")),
        () -> assertFalse(has(forRequester, "alert-risk-raised")),
        () -> assertTrue(forRequester.contains(">Onaylayıcının yorumu: “Kısa tutalım”<")),
        () ->
            assertTrue(
                forRequester.contains(">Süreyi en fazla 30 güne indirip yeniden onaya gönderin.<")),
        () -> assertFalse(forRequester.contains("??"), "missing message"));
  }

  @Test
  void refusedInputOpensTheDialogAgain() throws Exception {
    Long id = submitted("LOW");
    signIn("mgr1");

    HttpResponse<String> withoutLevel = raise(id, "", "Etkisi büyük");
    String missing = withoutLevel.body();
    assertAll(
        () -> assertEquals(400, withoutLevel.statusCode()),
        () -> assertTrue(tag(missing, "modal-raise-risk").contains("data-dialog-open")),
        () -> assertTrue(tag(missing, "select-new-risk").contains("is-invalid")),
        () -> assertTrue(missing.contains(">Listeden bir risk seçin.<")),
        () -> assertTrue(missing.contains(">Etkisi büyük</textarea>")),
        () -> assertFalse(has(missing, "alert-api-error")));

    String tooLong = raise(id, "HIGH", "x".repeat(1001)).body();
    assertTrue(tag(tooLong, "input-raise-risk-comment").contains("is-invalid"));
    assertTrue(isSelected(tooLong, "HIGH"));

    HttpResponse<String> sameLevel = raise(id, "LOW", "");
    assertEquals(422, sameLevel.statusCode());
    assertTrue(
        sameLevel.body().contains(">Risk yalnızca daha yüksek bir seviyeye çıkarılabilir.<"));
    assertTrue(location(client.get(CHANGES + id + "/raise-risk")).endsWith(CHANGES + id));
  }

  @Test
  void otherErrorsAreShownOnThePage() throws Exception {
    Long id = submitted("LOW");
    signIn("mgr1");
    long version = versionOf(id);
    raise(id, "MEDIUM", "");

    HttpResponse<String> response =
        post(CHANGES + id + "/raise-risk", "version=" + version + "&riskLevel=HIGH&comment=");

    assertAll(
        () -> assertEquals(409, response.statusCode()),
        () -> assertTrue(has(response.body(), "alert-api-error")),
        () -> assertTrue(response.body().contains(">CONCURRENT_MODIFICATION<")),
        () -> assertFalse(tag(response.body(), "modal-raise-risk").contains("data-dialog-open")));
  }

  @Test
  void editFormKnowsTheRaisedFloor() throws Exception {
    Long id = submitted("LOW");
    signIn("mgr1");
    raise(id, "MEDIUM", "");
    post(CHANGES + id + "/reject", "version=" + versionOf(id) + "&comment=Plan+eksik");
    signIn("emp1");

    String form = client.get(CHANGES + id + "/edit").body();
    assertTrue(tag(form, "select-risk").contains("data-raised-floor=\"MEDIUM\""));
    assertTrue(tag(form, "select-risk").contains("data-raised-hint=\"Risk tabanı Orta: bir"));

    HttpResponse<String> response =
        post(
            CHANGES + id + "/edit",
            "title=Bak%C4%B1m&description=Yama&riskLevel=LOW&version="
                + versionOf(id)
                + "&targetSystemId="
                + jdbcTemplate.queryForObject(
                    "SELECT id FROM target_systems WHERE name = ?", Long.class, CRM));
    assertEquals(422, response.statusCode());
    assertTrue(response.body().contains(">Risk tabanından düşük bir seviye seçilemez.<"));
    assertTrue(tag(response.body(), "select-risk").contains("data-raised-floor=\"MEDIUM\""));

    Long untouched = fixture.systemChange("emp1", CRM);
    String other = client.get(CHANGES + untouched + "/edit").body();
    assertFalse(tag(other, "select-risk").contains("data-raised"));
  }

  private Long submitted(String risk) throws Exception {
    Long id = fixture.completeSystemChange("emp1", CRM, risk);
    submit(id);
    return id;
  }

  private void submit(Long id) throws Exception {
    HttpResponse<String> response =
        client.postJson(
            "/api/changes/" + id + "/submit",
            "emp1",
            HttpTestClient.SEED_PASSWORD,
            "{\"version\": " + versionOf(id) + "}");
    assertEquals(200, response.statusCode(), response.body());
  }

  private HttpResponse<String> raise(Long id, String riskLevel, String comment) throws Exception {
    return post(
        CHANGES + id + "/raise-risk",
        "version=%d&riskLevel=%s&comment=%s"
            .formatted(
                versionOf(id), riskLevel, URLEncoder.encode(comment, StandardCharsets.UTF_8)));
  }

  private void signIn(String username) throws Exception {
    client = new HttpTestClient(port);
    assertEquals(302, client.login(username, HttpTestClient.SEED_PASSWORD).statusCode());
  }

  private String page(Long id) throws Exception {
    HttpResponse<String> response = client.get(CHANGES + id);
    assertEquals(200, response.statusCode());
    return response.body();
  }

  private HttpResponse<String> post(String path, String form) throws Exception {
    return client.postForm(path, form + "&_csrf=" + client.csrfToken());
  }

  private long versionOf(Long id) {
    return jdbcTemplate.queryForObject("SELECT version FROM changes WHERE id = ?", Long.class, id);
  }
}
