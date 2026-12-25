package com.muhurdar.web;

import static com.muhurdar.support.HtmlPage.countOf;
import static com.muhurdar.support.HtmlPage.has;
import static com.muhurdar.support.HtmlPage.isSelected;
import static com.muhurdar.support.HtmlPage.location;
import static com.muhurdar.support.HtmlPage.tag;
import static org.junit.jupiter.api.Assertions.assertAll;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.muhurdar.support.HtmlPage;
import com.muhurdar.support.HttpTestClient;
import java.net.URLEncoder;
import java.net.http.HttpResponse;
import java.nio.charset.StandardCharsets;
import java.util.List;
import org.junit.jupiter.api.BeforeEach;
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

/** User list and user form in the running application (docs/05, screen 12). */
@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT)
@ActiveProfiles("test")
@Testcontainers
class UserAdminWebIT {

  @Container @ServiceConnection
  static final PostgreSQLContainer POSTGRES = new PostgreSQLContainer("postgres:17-alpine");

  private static final String LIST = "/admin/users";
  private static final String NEW_PASSWORD = "Yeniparola1";

  @LocalServerPort private int port;

  @Autowired private JdbcTemplate jdbcTemplate;

  private HttpTestClient client;

  @BeforeEach
  void resetData() throws Exception {
    client = new HttpTestClient(port);
    assertEquals(204, client.api("POST", "/api/test/reset", null, null).statusCode());
  }

  @Test
  void adminSeesAllUsersWithTheActions() throws Exception {
    signIn("admin1");

    String page = page(LIST);

    assertEquals(11, countOf(page, "row-user-"));
    assertEquals(11, countOf(page, "btn-edit-user-"));
    assertTrue(has(page, "btn-new-user"));
    assertTrue(page.contains(">1–11 / 11 kullanıcı<"), page);
    assertTrue(row(page, "emp1").contains(">Burak Demir<"));
    assertTrue(row(page, "dir1").contains(">—<"));
  }

  @ParameterizedTest
  @ValueSource(strings = {"sec1", "auditor1"})
  void oversightRolesSeeTheListWithoutActions(String username) throws Exception {
    signIn(username);

    String page = page(LIST);

    assertEquals(11, countOf(page, "row-user-"));
    assertEquals(0, countOf(page, "btn-edit-user-"));
    assertFalse(has(page, "btn-new-user"));
    assertEquals(403, client.get(LIST + "/new").statusCode());
    assertEquals(403, client.get(LIST + "/" + idOf("emp1")).statusCode());
    assertEquals(403, post(LIST + "/" + idOf("emp1"), "fullName=X&managerId=0").statusCode());
    assertEquals("Can Yılmaz", nameOf("emp1"));
  }

  @Test
  void filtersNarrowTheListAndStayVisible() throws Exception {
    signIn("admin1");
    jdbcTemplate.update("UPDATE users SET active = FALSE WHERE username = 'sec2'");

    String page = page(LIST + "?q=koç&role=SECURITY&active=false".replace("ç", "%C3%A7"));

    assertEquals(1, countOf(page, "row-user-"));
    assertTrue(row(page, "sec2").contains(">Pasif<"));
    assertAll(
        () -> assertTrue(tag(page, "input-filter-text").contains("value=\"koç\"")),
        () -> assertTrue(isSelected(page, "SECURITY")),
        () -> assertTrue(isSelected(page, "false")),
        () -> assertTrue(has(page, "btn-clear-filters")),
        () -> assertFalse(has(page, "empty-state")));

    String empty = page(LIST + "?q=yok-boyle-biri");
    assertTrue(has(empty, "empty-state"));
    assertFalse(has(empty, "tbl-users"));
    assertFalse(has(page(LIST + "?q=&role=&active="), "btn-clear-filters"));
  }

  @Test
  void pagesAreLinkedAndAPageBeyondTheEndLeadsToTheLastOne() throws Exception {
    jdbcTemplate.update(
        "INSERT INTO users (username, password_hash, full_name)"
            + " SELECT 'ek' || n, 'x', 'Ek Kişi ' || n FROM generate_series(1, 35) n");
    signIn("admin1");

    String second = page(LIST + "?q=ek&page=1");
    assertEquals(15, countOf(second, "row-user-"));
    assertTrue(tag(second, "btn-page-prev").contains("href=\"/admin/users?q=ek&amp;page=0\""));
    assertTrue(tag(second, "btn-page-2").contains("aria-current=\"page\""));
    assertFalse(has(second, "btn-page-next"));

    HttpResponse<String> beyond = client.get(LIST + "?q=ek&page=9");
    assertEquals(302, beyond.statusCode());
    assertTrue(location(beyond).endsWith("/admin/users?q=ek&page=1"), location(beyond));
  }

  @Test
  void newUserIsSavedAndAnnounced() throws Exception {
    signIn("admin1");
    String form = page(LIST + "/new");
    assertTrue(tag(form, "checkbox-role-employee").contains("checked"));
    assertTrue(tag(form, "radio-status-active").contains("checked"));

    HttpResponse<String> saved = post(LIST + "/new", newUser("ece.yildirim", "mgr1", "true"));

    assertEquals(302, saved.statusCode(), saved.body());
    assertTrue(location(saved).endsWith(LIST), location(saved));
    String list = page(LIST);
    assertTrue(has(list, "alert-user-saved"));
    assertTrue(list.contains("Ece Yıldırım kaydedildi."));
    assertTrue(row(list, "ece.yildirim").contains(">Sistem sahibi<"));
    assertFalse(has(page(LIST), "alert-user-saved"));
    assertEquals(302, new HttpTestClient(port).login("ece.yildirim", NEW_PASSWORD).statusCode());
  }

  @Test
  void newUserCanStartInactive() throws Exception {
    signIn("admin1");

    assertEquals(302, post(LIST + "/new", newUser("pasif.kisi", "mgr1", "false")).statusCode());

    assertTrue(row(page(LIST), "pasif.kisi").contains(">Pasif<"));
  }

  @ParameterizedTest(name = "{0} -> {3}")
  @CsvSource(
      delimiter = ';',
      value = {
        "username=emp1; 409; USERNAME_TAKEN; error-username",
        "username=Buyuk; 400; VALIDATION_FAILED; error-username",
        "fullName=; 400; VALIDATION_FAILED; error-full-name",
        "password=kisa1; 422; WEAK_PASSWORD; error-password",
        "managerId=; 400; VALIDATION_FAILED; error-manager",
        "managerId=99999; 400; VALIDATION_FAILED; error-manager",
        "roles=; 400; VALIDATION_FAILED; error-roles",
        "locale=de; 400; VALIDATION_FAILED; error-locale"
      })
  void invalidInputIsShownAgainWithTheError(
      String change, int status, String code, String errorTestId) throws Exception {
    signIn("admin1");
    String field = change.substring(0, change.indexOf('='));
    String form =
        newUser("ece.yildirim", "mgr1", "true").replaceAll("(^|&)" + field + "=[^&]*", "")
            + "&"
            + change;

    HttpResponse<String> response = post(LIST + "/new", form);

    assertEquals(status, response.statusCode());
    String page = response.body();
    assertAll(
        () -> assertTrue(has(page, "alert-api-error")),
        () -> assertTrue(page.contains(">" + code + "<")),
        () -> assertEquals(1, countOf(page, "error-(?!code)")),
        () -> assertTrue(has(page, errorTestId)),
        () -> assertFalse(page.contains(NEW_PASSWORD)),
        () -> assertFalse(page.contains("??"), "missing message"));
    if ("managerId".equals(field)) {
      assertTrue(isSelected(page, ""), "nothing chosen instead of the option \"no manager\"");
    }
    if (!"fullName".equals(field)) {
      assertTrue(tag(page, "input-full-name").contains("value=\"Ece Yıldırım\""));
    }
  }

  @Test
  void editFormChangesEverythingButUsernameAndLanguage() throws Exception {
    signIn("admin1");
    String url = LIST + "/" + idOf("emp1");
    String form = page(url);
    assertAll(
        () -> assertFalse(tag(form, "input-full-name").contains("disabled")),
        () -> assertTrue(tag(form, "input-username").contains("disabled")),
        () -> assertTrue(tag(form, "select-locale").contains("disabled")),
        () -> assertFalse(tag(form, "checkbox-list-roles").contains("disabled")),
        () -> assertTrue(tag(form, "checkbox-role-employee").contains("checked")),
        () -> assertFalse(has(form, "input-password")),
        () -> assertTrue(isSelected(form, idOf("mgr1").toString())),
        () -> assertFalse(form.contains("<option value=\"" + idOf("emp1") + "\"")));

    HttpResponse<String> saved =
        post(
            url,
            "fullName=Can+Kara&managerId=0&active=false&username=hile&locale=en"
                + "&roles=MANAGER&roles=AUDITOR");

    assertEquals(302, saved.statusCode(), saved.body());
    assertEquals(
        List.of("emp1", "Can Kara", false, "tr"),
        jdbcTemplate.queryForObject(
            "SELECT username, full_name, active, locale FROM users"
                + " WHERE username = 'emp1' AND manager_id IS NULL",
            (row, number) ->
                List.of(row.getString(1), row.getString(2), row.getBoolean(3), row.getString(4))));
    String after = page(url);
    assertFalse(tag(after, "checkbox-role-employee").contains("checked"));
    assertTrue(tag(after, "checkbox-role-manager").contains("checked"));
    assertTrue(tag(after, "checkbox-role-auditor").contains("checked"));
  }

  @Test
  void rejectedRolesAreExplainedAndNothingIsSaved() throws Exception {
    signIn("admin1");
    String url = LIST + "/" + idOf("admin1");

    HttpResponse<String> selfApprover =
        post(url, "fullName=Yeni+Ad&managerId=0&active=true&roles=ADMIN&roles=SECURITY");
    HttpResponse<String> noRole = post(url, "fullName=Yeni+Ad&managerId=0&active=true");

    assertEquals(422, selfApprover.statusCode());
    String page = selfApprover.body();
    assertAll(
        () -> assertTrue(page.contains(">ADMIN_SELF_APPROVER_ROLE<")),
        () -> assertTrue(has(page, "error-roles")),
        () -> assertTrue(tag(page, "checkbox-role-security").contains("checked")),
        () -> assertTrue(tag(page, "input-full-name").contains("value=\"Yeni Ad\"")));
    assertEquals(400, noRole.statusCode());
    assertTrue(has(noRole.body(), "error-roles"));
    assertEquals("Onur Kurt", nameOf("admin1"));
    assertEquals(0, jdbcTemplate.queryForObject("SELECT count(*) FROM audit_logs", Integer.class));
  }

  @Test
  void lastAdministratorIsExplainedAtTheField() throws Exception {
    signIn("admin1");
    String url = LIST + "/" + idOf("admin1");

    String passive = post(url, "fullName=Onur+Kurt&managerId=0&active=false&roles=ADMIN").body();
    String otherRole =
        post(url, "fullName=Onur+Kurt&managerId=0&active=true&roles=EMPLOYEE").body();

    assertTrue(has(passive, "error-active"));
    assertTrue(passive.contains("Son aktif admin"));
    assertTrue(has(otherRole, "error-roles"));
    assertTrue(otherRole.contains("Son aktif admin"));
    assertEquals(0, jdbcTemplate.queryForObject("SELECT count(*) FROM audit_logs", Integer.class));
  }

  @Test
  void managerCycleIsExplainedAtTheField() throws Exception {
    signIn("admin1");

    HttpResponse<String> response =
        post(
            LIST + "/" + idOf("mgr1"),
            "fullName=Yeni+Ad&active=true&roles=MANAGER&managerId=" + idOf("emp1"));

    assertEquals(422, response.statusCode());
    String page = response.body();
    assertAll(
        () -> assertTrue(page.contains(">MANAGER_CYCLE<")),
        () -> assertTrue(page.contains("Bu seçim yönetici döngüsü oluşturur.")),
        () -> assertTrue(tag(page, "select-manager").contains("is-invalid")),
        () -> assertTrue(isSelected(page, idOf("emp1").toString())),
        () -> assertTrue(tag(page, "input-full-name").contains("value=\"Yeni Ad\"")),
        () -> assertTrue(tag(page, "input-username").contains("value=\"mgr1\"")));
    assertEquals("Burak Demir", nameOf("mgr1"));
  }

  @Test
  void savingKeepsAnInactiveManager() throws Exception {
    jdbcTemplate.update("UPDATE users SET active = FALSE WHERE username = 'mgr1'");
    signIn("admin1");

    assertTrue(isSelected(page(LIST + "/" + idOf("emp1")), idOf("mgr1").toString()));
    assertFalse(page(LIST + "/" + idOf("emp2")).contains("(mgr1)"));
  }

  @Test
  void demoAccountIsShownLocked() throws Exception {
    signIn("admin1");
    jdbcTemplate.update("UPDATE users SET is_demo = TRUE WHERE username = 'emp1'");
    String url = LIST + "/" + idOf("emp1");

    String form = page(url);
    assertTrue(has(form, "alert-demo-locked"));
    for (String testId :
        List.of(
            "input-full-name",
            "input-username",
            "select-manager",
            "checkbox-list-roles",
            "select-locale",
            "btn-save-user")) {
      assertTrue(tag(form, testId).contains("disabled"), testId);
    }
    assertTrue(form.contains(">Çalışan (atanmış)<"));

    HttpResponse<String> forced = post(url, "fullName=X&managerId=0&active=false&roles=ADMIN");
    assertEquals(403, forced.statusCode());
    assertTrue(forced.body().contains(">DEMO_ACCOUNT_LOCKED<"));
    assertTrue(tag(forced.body(), "input-full-name").contains("value=\"Can Yılmaz\""));
    assertEquals("Can Yılmaz", nameOf("emp1"));
  }

  @Test
  void unknownUserIsNotFound() throws Exception {
    signIn("admin1");

    assertEquals(404, client.get(LIST + "/999999").statusCode());
    assertEquals(404, post(LIST + "/999999", "fullName=X&managerId=0&roles=ADMIN").statusCode());
  }

  @Test
  void pagesAreTranslated() throws Exception {
    client.login("sec2", HttpTestClient.SEED_PASSWORD);
    assertTrue(page(LIST).contains(">1–11 of 11 users<"));

    signIn("admin1");
    post("/preferences/locale", "locale=en");
    String form = page(LIST + "/new");
    assertTrue(form.contains(">Initial password<"));
    assertFalse(form.contains("??"));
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

  private HttpResponse<String> post(String path, String form) throws Exception {
    return client.postForm(path, form + "&_csrf=" + client.csrfToken());
  }

  private String newUser(String username, String manager, String active) {
    return "fullName="
        + URLEncoder.encode("Ece Yıldırım", StandardCharsets.UTF_8)
        + "&username="
        + username
        + "&password="
        + NEW_PASSWORD
        + "&managerId="
        + idOf(manager)
        + "&roles=EMPLOYEE&roles=SYSTEM_OWNER&locale=tr&active="
        + active;
  }

  private String row(String page, String username) {
    return HtmlPage.row(page, "row-user-" + idOf(username));
  }

  private Long idOf(String username) {
    return jdbcTemplate.queryForObject(
        "SELECT id FROM users WHERE username = ?", Long.class, username);
  }

  private String nameOf(String username) {
    return jdbcTemplate.queryForObject(
        "SELECT full_name FROM users WHERE username = ?", String.class, username);
  }
}
