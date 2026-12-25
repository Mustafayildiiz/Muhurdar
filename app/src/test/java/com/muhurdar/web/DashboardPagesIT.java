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
import java.util.List;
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
import org.testcontainers.junit.jupiter.Container;
import org.testcontainers.junit.jupiter.Testcontainers;
import org.testcontainers.postgresql.PostgreSQLContainer;

/** In the seed the permission CRM.CUSTOMER_VIEW of emp2 ends within a week. */
@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT)
@ActiveProfiles("test")
@Testcontainers
class DashboardPagesIT {

  @Container @ServiceConnection
  static final PostgreSQLContainer POSTGRES = new PostgreSQLContainer("postgres:17-alpine");

  private static final String CRM = "Müşteri Yönetimi (CRM)";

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
    "emp1, open-records expiring-permissions status-counts, btn-new-access-request btn-new-change",
    "mgr1, pending-approvals proxies open-records expiring-permissions status-counts,"
        + " btn-new-delegation btn-open-approvals",
    "sec1, pending-approvals proxies open-records expiring-permissions status-counts,"
        + " btn-new-delegation btn-open-approvals",
    "auditor1, status-counts outcome-distribution recent-audit, link-reports link-audit",
    "admin1, expiring-permissions, page-title"
  })
  void everyRoleGetsItsCardsAndActions(String user, String cards, String actions) throws Exception {
    signIn(user);

    String page = page("/");

    List<String> expected = List.of(cards.split(" "));
    assertAll(expected.stream().map(card -> () -> assertTrue(has(page, "card-" + card), card)));
    assertEquals(expected.size(), countOf(page, "card-"));
    assertAll(
        List.of(actions.split(" ")).stream()
            .map(action -> () -> assertTrue(has(page, action), action)));
  }

  @Test
  void approverDecidesFromTheListAndSeesForWhom() throws Exception {
    Long id = submitted("emp1");
    signIn("mgr1");

    String page = page("/");

    String own = row(page, "row-approval-" + id);
    assertAll(
        () -> assertTrue(page.contains("Onayımı bekleyenler · 1")),
        () -> assertTrue(own.contains(">CHG-" + id + "<")),
        () -> assertTrue(own.contains("Talep sahibi: Can Yılmaz")),
        () -> assertTrue(own.contains(">Siz<")),
        () ->
            assertTrue(
                tag(page, "btn-approve-" + id).contains("\"/approvals/" + id + "/approve\"")),
        () -> assertTrue(has(page, "modal-approve")),
        () -> assertTrue(page.contains("src=\"/js/decision")),
        () -> assertTrue(page.contains("Görebildiğim kayıtların durumu")),
        () -> assertTrue(page.contains("Vekil olduklarım · 0")),
        () -> assertFalse(has(page, "tbl-proxies")));

    // mgr2 stands in for mgr1 and uses the English pages.
    signIn("mgr2");
    String delegate = page("/");
    assertTrue(row(delegate, "row-approval-" + id).contains("For Burak Demir"));
    assertTrue(row(delegate, "row-proxy-\\d+").contains("Burak Demir"));
  }

  @Test
  void longListsShowTheirFirstRowsAndTheWholeNumber() throws Exception {
    for (int i = 0; i < 7; i++) {
      fixture.systemChange("emp1", CRM);
    }
    signIn("emp1");

    String page = page("/");

    assertAll(
        () -> assertTrue(page.contains("Açık kayıtlarım · 7")),
        () -> assertTrue(page.contains("Kayıtlarımın durumu")),
        () -> assertEquals(5, countOf(page, "row-change-")),
        () -> assertTrue(page.contains("İlk 5 kayıt gösteriliyor.")),
        () -> assertTrue(item(page, "count-draft").contains("<strong>7</strong>")),
        () -> assertTrue(item(page, "count-closed").contains("<strong>0</strong>")));
  }

  @Test
  void auditorSeesResultsAndEventsWithTheirRecords() throws Exception {
    Long id = submitted("emp1");
    client.login("emp1", "wrong-password");
    signIn("auditor1");

    String page = page("/");
    int table = page.indexOf(tag(page, "tbl-recent-audit"));
    String events = page.substring(table, page.indexOf("</table>", table));

    assertAll(
        () -> assertTrue(page.contains("Tüm kayıtların durumu")),
        () -> assertTrue(item(page, "count-pending").contains("<strong>1</strong>")),
        () -> assertTrue(item(page, "outcome-success").contains("width=\"0%\"")),
        () -> assertTrue(item(page, "outcome-success").contains("0 kayıt")),
        () -> assertTrue(events.contains("Kayıt onaya gönderildi")),
        () -> assertTrue(events.contains("href=\"/changes/" + id + "\"")),
        () -> assertTrue(events.contains("Hatalı giriş denemesi")),
        () -> assertFalse(events.contains(">Sistem<"), "a failed login is not a job"));
    assertEquals(200, client.get("/changes/" + id).statusCode());
  }

  @Test
  @Tag("R10")
  void permissionIsRevokedFromTheCard() throws Exception {
    signIn("emp2");
    Long held = permissionOf("emp2", "CRM.CUSTOMER_VIEW");
    String page = page("/");
    String button = tag(page, "btn-revoke-permission-" + held);
    assertAll(
        () -> assertTrue(page.contains("Yakında süresi dolacak yetkilerim · 1")),
        () -> assertTrue(button.contains("#modal-revoke")),
        () -> assertTrue(button.contains("\"/permissions/" + held + "/revoke\"")),
        () -> assertTrue(button.contains("data-dialog-permission=\"CRM.CUSTOMER_VIEW\"")),
        () -> assertTrue(has(page, "modal-revoke")),
        () -> assertFalse(tag(page, "modal-revoke").contains("data-dialog-open")));

    HttpResponse<String> revoked = revoke(held, "Artık gerekmiyor");

    assertEquals(302, revoked.statusCode(), revoked.body());
    assertTrue(location(revoked).endsWith("/"), location(revoked));
    Long record =
        jdbcTemplate.queryForObject(
            "SELECT id FROM changes WHERE type = 'ACCESS_REVOKE' AND status = 'CLOSED'",
            Long.class);
    String after = page("/");
    assertAll(
        () -> assertTrue(has(after, "toast-success")),
        () -> assertTrue(after.contains("RVK-" + record)),
        () -> assertFalse(has(after, "row-permission-" + held)),
        () -> assertFalse(has(after, "modal-revoke")));

    HttpResponse<String> again = revoke(held, "Artık gerekmiyor");
    assertEquals(409, again.statusCode());
    assertTrue(has(again.body(), "alert-api-error"));
  }

  @Test
  @Tag("R10")
  void missingReasonOpensTheDialogAgainAndNothingIsRevoked() throws Exception {
    signIn("emp2");
    Long held = permissionOf("emp2", "CRM.CUSTOMER_VIEW");

    HttpResponse<String> refused = revoke(held, " ");

    assertEquals(400, refused.statusCode());
    String page = refused.body();
    assertAll(
        () -> assertTrue(tag(page, "modal-revoke").contains("data-dialog-open=\"true\"")),
        () -> assertTrue(tag(page, "input-revoke-reason").contains("is-invalid")),
        () -> assertTrue(page.contains("action=\"/permissions/" + held + "/revoke\"")),
        () -> assertFalse(has(page, "alert-api-error")),
        () -> assertTrue(has(page, "row-permission-" + held)));
    // The language switch comes back to the address of the refused form.
    HttpResponse<String> reloaded = client.get("/permissions/" + held + "/revoke");
    assertEquals(302, reloaded.statusCode());
    assertTrue(location(reloaded).endsWith("/"));
  }

  @Test
  @Tag("R10")
  void permissionOfSomebodyElseIsNotRevoked() throws Exception {
    Long held = permissionOf("emp2", "CRM.CUSTOMER_VIEW");
    signIn("emp1");

    HttpResponse<String> forbidden = revoke(held, "Deneme");
    HttpResponse<String> withoutReason = revoke(held, "");

    assertEquals(403, forbidden.statusCode());
    assertEquals(400, withoutReason.statusCode());
    assertTrue(has(withoutReason.body(), "alert-api-error"));
    assertFalse(withoutReason.body().contains("CRM.CUSTOMER_VIEW"));
    assertEquals(404, revoke(999_999L, "Deneme").statusCode());
    assertEquals(
        1,
        jdbcTemplate.queryForObject(
            "SELECT count(*) FROM user_permissions WHERE id = ? AND revoked_at IS NULL",
            Integer.class,
            held));
  }

  private Long submitted(String requester) throws Exception {
    Long id = fixture.completeSystemChange(requester, CRM, "LOW");
    assertEquals(
        200,
        client
            .postJson(
                "/api/changes/" + id + "/submit",
                requester,
                HttpTestClient.SEED_PASSWORD,
                "{\"version\": 0}")
            .statusCode());
    return id;
  }

  private Long permissionOf(String user, String code) {
    return jdbcTemplate.queryForObject(
        "SELECT up.id FROM user_permissions up JOIN users u ON u.id = up.user_id"
            + " JOIN permissions p ON p.id = up.permission_id WHERE u.username = ? AND p.code = ?",
        Long.class,
        user,
        code);
  }

  private HttpResponse<String> revoke(Long id, String reason) throws Exception {
    return client.postForm(
        "/permissions/" + id + "/revoke",
        "reason="
            + URLEncoder.encode(reason, StandardCharsets.UTF_8)
            + "&_csrf="
            + client.csrfToken());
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
