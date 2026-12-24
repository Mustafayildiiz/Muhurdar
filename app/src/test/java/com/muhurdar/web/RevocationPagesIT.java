package com.muhurdar.web;

import static com.muhurdar.support.HtmlPage.has;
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

/** The button and the dialog that revoke a permission, and the record they lead to. */
@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT)
@ActiveProfiles("test")
@Testcontainers
class RevocationPagesIT {

  @Container @ServiceConnection
  static final PostgreSQLContainer POSTGRES = new PostgreSQLContainer("postgres:17-alpine");

  @LocalServerPort private int port;

  @Autowired private JdbcTemplate jdbcTemplate;

  private HttpTestClient client;

  /** A closed request that has given ERP.REPORT_VIEW to emp1. */
  private Long request;

  @BeforeEach
  void resetData() throws Exception {
    client = new HttpTestClient(port);
    assertEquals(204, client.api("POST", "/api/test/reset", null, null).statusCode());
    request =
        new ChangeFixture(jdbcTemplate).grantedAccessRequest("emp1", "emp1", "ERP.REPORT_VIEW", 10);
  }

  @Test
  @Tag("R10")
  void managerRevokesInTheDialogAndGetsToTheRecordOfIt() throws Exception {
    signIn("mgr1");
    String page = page("/changes/" + request);
    assertAll(
        () -> assertTrue(tag(page, "btn-revoke").contains("#modal-revoke")),
        () -> assertTrue(has(page, "modal-revoke")),
        () -> assertFalse(tag(page, "modal-revoke").contains("data-dialog-open")),
        () -> assertTrue(page.contains("data-testid=\"revoke-user\">Can Yılmaz<")),
        () -> assertTrue(page.contains("data-testid=\"revoke-permission\">ERP.REPORT_VIEW<")),
        () -> assertTrue(has(page, "alert-granted")),
        () -> assertFalse(has(page, "alert-revoked")));

    HttpResponse<String> revoked = revoke("Görev değişti");

    assertEquals(302, revoked.statusCode(), revoked.body());
    Long record =
        jdbcTemplate.queryForObject(
            "SELECT id FROM changes WHERE type = 'ACCESS_REVOKE'", Long.class);
    assertTrue(location(revoked).endsWith("/changes/" + record), location(revoked));
    String after = page("/changes/" + record);
    assertAll(
        () -> assertTrue(after.contains(">RVK-" + record + "<")),
        () -> assertTrue(after.contains("ERP.REPORT_VIEW yetkisinin erken geri alınması")),
        () -> assertTrue(has(after, "alert-revocation")),
        () -> assertFalse(has(after, "alert-granted")),
        () -> assertFalse(has(after, "alert-closed")),
        () -> assertFalse(has(after, "risk-floor")),
        () -> assertFalse(has(after, "record-valid-until")),
        () -> assertFalse(has(after, "record-result")),
        () -> assertTrue(has(after, "badge-outcome")),
        () -> assertFalse(has(after, "btn-revoke")),
        () -> assertTrue(after.contains(">Geri alan<")),
        () -> assertTrue(after.contains("data-testid=\"record-requester\">Burak Demir<")),
        () -> assertTrue(after.contains("data-testid=\"record-target-user\">Can Yılmaz<")),
        () -> assertTrue(after.contains("data-testid=\"record-reason\">Görev değişti<")),
        () ->
            assertTrue(
                after.contains("data-testid=\"record-related-request\">ACR-" + request + "<")),
        () -> assertTrue(after.contains("Bu kayıt türünde onay zinciri yoktur.")));
    assertEquals(200, client.get("/changes/" + record + "/revisions").statusCode());

    String granted = page("/changes/" + request);
    assertAll(
        () -> assertTrue(has(granted, "alert-revoked")),
        () -> assertFalse(has(granted, "alert-granted")),
        () -> assertFalse(has(granted, "btn-revoke")),
        () -> assertFalse(has(granted, "modal-revoke")));
  }

  @Test
  void missingReasonOpensTheDialogAgain() throws Exception {
    signIn("emp1");

    HttpResponse<String> refused = revoke("  ");

    assertEquals(400, refused.statusCode());
    String page = refused.body();
    assertAll(
        () -> assertTrue(tag(page, "modal-revoke").contains("data-dialog-open=\"true\"")),
        () -> assertTrue(tag(page, "input-revoke-reason").contains("is-invalid")),
        () -> assertTrue(page.contains("Gerekçe girin")),
        () -> assertFalse(has(page, "alert-error")),
        () -> assertEquals(1, activeGrants()));
  }

  @Test
  @Tag("R10")
  void lateRevocationTellsThatThePermissionIsGone() throws Exception {
    signIn("sec1");
    assertEquals(302, revoke("Görev değişti").statusCode());

    HttpResponse<String> second = revoke("Görev değişti");

    assertEquals(409, second.statusCode());
    assertTrue(second.body().contains("Yetki zaten geri alınmış veya süresi dolmuş."));
    assertTrue(has(second.body(), "alert-revoked"));
  }

  @Test
  void auditorIsNotOfferedTheRevocationAndCannotForceIt() throws Exception {
    signIn("auditor1");
    assertFalse(has(page("/changes/" + request), "btn-revoke"));

    HttpResponse<String> refused = revoke("Görev değişti");

    assertEquals(403, refused.statusCode());
    assertEquals(1, activeGrants());
  }

  @Test
  void onlyAVisibleRecordWithAPermissionHasOneToRevoke() throws Exception {
    signIn("emp2");
    assertEquals(404, revoke("Görev değişti").statusCode());

    signIn("sec1");
    Long draft = new ChangeFixture(jdbcTemplate).accessRequest("emp1", "emp1", "CRM.CUSTOMER_VIEW");
    assertFalse(has(page("/changes/" + draft), "btn-revoke"));
    assertEquals(404, revoke(draft, "Görev değişti").statusCode());
  }

  @Test
  void pagesAreInTheLanguageOfTheUser() throws Exception {
    // sec2 uses the English pages.
    signIn("sec2");
    assertTrue(page("/changes/" + request).contains("No approval needed, takes effect at once"));

    String record = page(location(revoke("Role change")).replaceFirst("^https?://[^/]+", ""));

    assertTrue(record.contains("Early revocation of the permission ERP.REPORT_VIEW"));
    assertTrue(record.contains("This type of record has no approval chain."));
  }

  private HttpResponse<String> revoke(String reason) throws Exception {
    return revoke(request, reason);
  }

  private HttpResponse<String> revoke(Long id, String reason) throws Exception {
    return client.postForm(
        "/changes/" + id + "/revoke",
        "reason="
            + URLEncoder.encode(reason, StandardCharsets.UTF_8)
            + "&_csrf="
            + client.csrfToken());
  }

  private int activeGrants() {
    return jdbcTemplate.queryForObject(
        "SELECT count(*) FROM user_permissions WHERE granted_by_change_id = ?"
            + " AND revoked_at IS NULL",
        Integer.class,
        request);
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
}
