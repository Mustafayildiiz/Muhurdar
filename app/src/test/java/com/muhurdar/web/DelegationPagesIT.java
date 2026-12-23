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

import com.muhurdar.support.HttpTestClient;
import java.net.http.HttpResponse;
import java.time.LocalDateTime;
import java.time.ZoneId;
import java.time.temporal.ChronoUnit;
import org.junit.jupiter.api.BeforeEach;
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

/**
 * Delegation page and its dialog (docs/05, screen 08). mgr1 has given mgr2, who reads English
 * pages, a delegation for the next seven days.
 */
@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT)
@ActiveProfiles("test")
@Testcontainers
class DelegationPagesIT {

  @Container @ServiceConnection
  static final PostgreSQLContainer POSTGRES = new PostgreSQLContainer("postgres:17-alpine");

  private static final String PATH = "/delegations";

  private final LocalDateTime now =
      LocalDateTime.now(ZoneId.of("Europe/Istanbul")).truncatedTo(ChronoUnit.MINUTES);

  @LocalServerPort private int port;

  @Autowired private JdbcTemplate jdbcTemplate;

  private HttpTestClient client;

  @BeforeEach
  void resetData() throws Exception {
    client = new HttpTestClient(port);
    assertEquals(204, client.api("POST", "/api/test/reset", null, null).statusCode());
  }

  @Test
  void giverSeesTheDelegationAndCanEndIt() throws Exception {
    Long id = idOfDelegationFrom("mgr1");
    signIn("mgr1");

    String page = page();

    String row = row(page, "row-delegation-" + id);
    assertAll(
        () -> assertTrue(page.contains(">Aktif (1)<")),
        () -> assertTrue(page.contains(">Gelecek (0)<")),
        () -> assertTrue(page.contains(">İleri tarihli vekâlet yok.<")),
        () -> assertTrue(has(page, "tbl-delegations-active")),
        () -> assertFalse(has(page, "tbl-delegations-future")),
        () -> assertFalse(has(page, "tbl-delegations-expired")),
        () -> assertTrue(row.contains(">Verdiğim<")),
        () -> assertTrue(row.contains(">Elif Kaya<")),
        () -> assertTrue(row.contains(">Yönetici<")),
        () -> assertTrue(row.contains(">Şimdi bitir<")),
        () -> assertTrue(tag(page, "nav-delegations").contains("aria-current=\"page\"")),
        () -> assertFalse(tag(page, "modal-delegation").contains("data-dialog-open")),
        () -> assertFalse(page.contains("??"), "missing message"));
  }

  @Test
  void delegateSeesTheDelegationButCannotEndIt() throws Exception {
    Long id = idOfDelegationFrom("mgr1");
    signIn("mgr2");

    String page = page();

    String row = row(page, "row-delegation-" + id);
    assertAll(
        () -> assertTrue(row.contains(">Received<")),
        () -> assertTrue(row.contains(">Burak Demir<")),
        () -> assertFalse(has(page, "btn-cancel-delegation-" + id)),
        () -> assertTrue(page.contains(">Delegate (same role: Manager)<")),
        () -> assertFalse(page.contains("??"), "missing message"));
    assertEquals(403, post(PATH + "/" + id + "/end", "").statusCode());
  }

  @Test
  void expiredDelegationsHaveNoButton() throws Exception {
    signIn("sec1");

    String page = page();

    assertTrue(page.contains(">Süresi dolmuş (1)<"));
    assertTrue(has(page, "tbl-delegations-expired"));
    assertEquals(0, countOf(page, "btn-cancel-delegation-"));
  }

  @Test
  void dialogOffersTheOthersWithTheSameRole() throws Exception {
    signIn("mgr1");

    String page = page();

    assertAll(
        () -> assertTrue(page.contains(">Vekil (aynı rol: Yönetici)<")),
        () -> assertTrue(page.contains(">Selin Aydın (dir1)<")),
        () -> assertTrue(page.contains(">Elif Kaya (mgr2)<")),
        () -> assertFalse(page.contains("(mgr1)<")),
        () -> assertFalse(page.contains("(sec1)<")),
        () -> assertTrue(page.contains("name=\"role\" value=\"MANAGER\"")),
        () -> assertFalse(has(page, "select-delegation-role")),
        () -> assertTrue(tag(page, "input-delegation-start").contains("value=\"" + today())));
  }

  @Test
  void personWithSeveralApproverRolesPicksOne() throws Exception {
    addRole("mgr1", "SECURITY");
    signIn("mgr1");

    String page = page();
    assertAll(
        () -> assertTrue(has(page, "select-delegation-role")),
        () -> assertTrue(page.contains("<optgroup label=\"Güvenlik\"")),
        () -> assertTrue(page.contains("data-role=\"SECURITY\"")),
        () -> assertTrue(page.contains(">Kerem Öztürk (sec1)<")));

    // mgr1 has already given MANAGER away for these days, but not SECURITY.
    HttpResponse<String> response = create("sec2", "SECURITY", now, now.plusDays(2));
    assertEquals(302, response.statusCode(), response.body());
  }

  @Test
  void personWithoutColleaguesIsTold() throws Exception {
    jdbcTemplate.update("UPDATE users SET active = false WHERE username = 'owner2'");
    signIn("owner1");

    assertTrue(page().contains(">Bu rolde başka aktif kullanıcı yok.<"));
  }

  @Test
  void delegateIsAppointedAndTheDelegationCancelled() throws Exception {
    signIn("dir1");

    HttpResponse<String> created = create("mgr1", "MANAGER", now.plusDays(1), now.plusDays(31));

    assertEquals(302, created.statusCode(), created.body());
    assertTrue(location(created).endsWith(PATH));
    Long id = idOfDelegationFrom("dir1");
    String page = page();
    String row = row(page, "row-delegation-" + id);
    assertAll(
        () -> assertTrue(page.contains(">Burak Demir vekiliniz olarak atandı.<")),
        () -> assertTrue(page.contains(">Gelecek (1)<")),
        () -> assertTrue(has(page, "tbl-delegations-future")),
        () -> assertTrue(row.contains(">İptal et<")),
        () -> assertTrue(row.contains(now.plusDays(1) + "+03:00")));

    HttpResponse<String> cancelled = post(PATH + "/" + id + "/end", "");
    assertTrue(location(cancelled).endsWith(PATH), cancelled.body());
    String after = page();
    assertTrue(after.contains(">Burak Demir kişisine verdiğiniz bu vekâlet artık geçerli değil.<"));
    assertTrue(after.contains(">Gelecek (0)<"));
    assertFalse(has(page(), "toast-success"), "said once");
  }

  @ParameterizedTest(name = "{0}")
  @CsvSource({
    "DELEGATION_TOO_LONG, mgr1, 1, 32, 422, input-delegation-end,"
        + " Vekâlet en fazla 30 gün olabilir.",
    "DELEGATION_SELF, dir1, 1, 2, 422, user-picker-delegate, Kendinizi vekil olarak atayamazsınız.",
    "DELEGATION_INVALID_ROLE, sec1, 1, 2, 422, user-picker-delegate,"
        + " 'Vekâlet rolü, vekâlet verenin ve vekilin rolleriyle uyuşmuyor.'",
    "DELEGATION_OVERLAP, mgr1, 5, 7, 409, input-delegation-start,"
        + " Aynı rol için bu tarihlerle çakışan başka bir vekâlet var.",
    "order, mgr1, 2, 1, 400, input-delegation-end, 'Bitiş, başlangıçtan sonra olmalıdır.'",
    "past, mgr1, -2, -1, 400, input-delegation-end, 'Bitiş, gelecekte bir tarih olmalıdır.'"
  })
  void refusedDelegationOpensTheDialogAgain(
      String rule, String delegate, int from, int to, int status, String field, String text)
      throws Exception {
    signIn("dir1");
    if (rule.equals("DELEGATION_OVERLAP")) {
      assertEquals(302, create("mgr2", "MANAGER", now.plusDays(4), now.plusDays(6)).statusCode());
    }

    HttpResponse<String> response =
        create(delegate, "MANAGER", now.plusDays(from), now.plusDays(to));

    String page = response.body();
    assertAll(
        () -> assertEquals(status, response.statusCode()),
        () -> assertTrue(tag(page, "modal-delegation").contains("data-dialog-open")),
        () -> assertTrue(tag(page, field).contains("is-invalid")),
        () -> assertTrue(page.contains(">" + text + "<")),
        () ->
            assertTrue(
                tag(page, "input-delegation-end").contains("value=\"" + now.plusDays(to) + "\"")),
        () -> assertFalse(has(page, "alert-api-error")),
        () -> assertFalse(page.contains("??"), "missing message"));
    if (delegate.equals("mgr1")) {
      assertTrue(isSelected(page, idOf("mgr1").toString()));
    }
  }

  @Test
  void missingInputIsNamed() throws Exception {
    signIn("dir1");

    HttpResponse<String> response = post(PATH, "role=MANAGER&toUserId=&startsAt=&endsAt=");

    assertEquals(400, response.statusCode());
    assertTrue(response.body().contains(">Listeden bir vekil seçin.<"));
    assertTrue(response.body().contains(">Geçerli bir başlangıç tarihi girin.<"));
    assertTrue(response.body().contains(">Geçerli bir bitiş tarihi girin.<"));
  }

  @Test
  void delegationThatHasExpiredMeanwhileIsNotEndedAgain() throws Exception {
    Long id = idOfDelegationFrom("sec1");
    signIn("sec1");

    HttpResponse<String> response = post(PATH + "/" + id + "/end", "");

    String page = response.body();
    assertAll(
        () -> assertEquals(409, response.statusCode()),
        () -> assertTrue(has(page, "alert-api-error")),
        () -> assertTrue(page.contains(">INVALID_STATE_TRANSITION<")),
        () -> assertFalse(tag(page, "modal-delegation").contains("data-dialog-open")),
        () -> assertTrue(location(client.get(PATH + "/" + id + "/end")).endsWith(PATH)));
  }

  private HttpResponse<String> create(
      String delegate, String role, LocalDateTime startsAt, LocalDateTime endsAt) throws Exception {
    return post(
        PATH,
        "toUserId=%d&role=%s&startsAt=%s&endsAt=%s"
            .formatted(idOf(delegate), role, startsAt, endsAt));
  }

  private void signIn(String username) throws Exception {
    client = new HttpTestClient(port);
    assertEquals(302, client.login(username, HttpTestClient.SEED_PASSWORD).statusCode());
  }

  private String page() throws Exception {
    HttpResponse<String> response = client.get(PATH);
    assertEquals(200, response.statusCode());
    return response.body();
  }

  private HttpResponse<String> post(String path, String form) throws Exception {
    return client.postForm(path, form + "&_csrf=" + client.csrfToken());
  }

  private String today() {
    return now.toLocalDate().toString();
  }

  private Long idOf(String username) {
    return jdbcTemplate.queryForObject(
        "SELECT id FROM users WHERE username = ?", Long.class, username);
  }

  private Long idOfDelegationFrom(String username) {
    return jdbcTemplate.queryForObject(
        "SELECT max(id) FROM delegations WHERE from_user_id = ?", Long.class, idOf(username));
  }

  private void addRole(String username, String role) {
    jdbcTemplate.update(
        "INSERT INTO user_roles (user_id, role_id)"
            + " SELECT u.id, r.id FROM users u, roles r WHERE u.username = ? AND r.name = ?",
        username,
        role);
  }
}
