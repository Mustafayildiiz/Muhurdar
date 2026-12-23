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

import com.muhurdar.model.Role;
import com.muhurdar.support.HttpTestClient;
import java.net.URLEncoder;
import java.net.http.HttpResponse;
import java.nio.charset.StandardCharsets;
import java.util.List;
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

/** Role matrix, target systems and SoD rules in the running application (docs/05, screen 12). */
@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT)
@ActiveProfiles("test")
@Testcontainers
class AccessAdminWebIT {

  @Container @ServiceConnection
  static final PostgreSQLContainer POSTGRES = new PostgreSQLContainer("postgres:17-alpine");

  private static final String ROLES = "/admin/roles";
  private static final String SYSTEMS = "/admin/systems";
  private static final String SOD_RULES = "/admin/sod-rules";

  @LocalServerPort private int port;

  @Autowired private JdbcTemplate jdbcTemplate;

  private HttpTestClient client;

  @BeforeEach
  void resetDataAndSignIn() throws Exception {
    client = new HttpTestClient(port);
    assertEquals(204, client.api("POST", "/api/test/reset", null, null).statusCode());
    assertEquals(302, client.login("admin1", HttpTestClient.SEED_PASSWORD).statusCode());
  }

  @Test
  void matrixCountsTheUsersThatItsLinksShow() throws Exception {
    jdbcTemplate.update("UPDATE users SET active = FALSE WHERE username = 'mgr2'");

    String page = page(ROLES);

    assertAll(
        () -> assertTrue(has(page, "tbl-role-matrix")),
        () -> assertTrue(has(page, "alert-self-role")),
        () -> assertEquals(5, page.split("<li>\\s*<sup>", -1).length - 1),
        () -> assertFalse(page.contains("??"), "missing message"));
    for (Role role : Role.values()) {
      String link = tag(page, "link-role-users-" + RoleView.of(role).slug());
      assertTrue(link.contains("href=\"/admin/users?role=" + role + "\""), link);
      long users = countOf(page("/admin/users?role=" + role), "row-user-");
      assertTrue(page.contains(link + users + " kullanıcı<"), role + " " + users);
    }
  }

  @Test
  void systemsAreListedWithThePermissionsOfTheChosenOne() throws Exception {
    String first = page(SYSTEMS);
    assertEquals(5, countOf(first, "row-system-"));
    assertTrue(first.contains(">Sistemler (5)<"));
    assertTrue(first.contains(">İnsan Kaynakları (İK) yetkileri<"));

    Long erp = systemId("Muhasebe (ERP)");
    String page = page(SYSTEMS + "?system=" + erp);

    assertAll(
        () -> assertTrue(page.contains(">Muhasebe (ERP) yetkileri<")),
        () -> assertEquals(4, countOf(page, "row-permission-")),
        () -> assertTrue(row(page, "row-system-" + erp).contains(">Murat Çelik<")),
        () -> assertTrue(row(page, "row-system-" + erp).contains(">Yüksek<")),
        () -> assertTrue(tag(page, "btn-system-permissions-" + erp).contains("aria-current")),
        () -> assertEquals(1, page.split("aria-current=\"true\"", -1).length - 1),
        () -> assertFalse(page.contains("??"), "missing message"));
    assertEquals(404, client.get(SYSTEMS + "?system=999999").statusCode());
  }

  @Test
  void newSystemIsSavedAndGetsItsFirstPermission() throws Exception {
    String form = page(SYSTEMS + "/new");
    assertTrue(form.contains("(owner1)"));
    assertFalse(form.contains("(emp1)"));

    HttpResponse<String> saved =
        post(
            SYSTEMS + "/new",
            "name=" + encode("Ödeme Servisi") + "&riskLevel=MEDIUM&ownerId=" + userId("owner2"));

    Long id = systemId("Ödeme Servisi");
    assertEquals(302, saved.statusCode(), saved.body());
    assertTrue(location(saved).endsWith(SYSTEMS + "?system=" + id), location(saved));
    String page = page(SYSTEMS + "?system=" + id);
    assertTrue(has(page, "alert-system-saved"));
    assertTrue(has(page, "empty-permissions"));

    HttpResponse<String> defined =
        post(SYSTEMS + "/" + id + "/permissions", "code=PAY.TRANSFER&riskLevel=HIGH");
    assertEquals(302, defined.statusCode(), defined.body());
    assertTrue(location(defined).endsWith("?system=" + id + "#permissions"), location(defined));
    String after = page(SYSTEMS + "?system=" + id);
    assertTrue(has(after, "alert-permission-saved"));
    assertEquals(1, countOf(after, "row-permission-"));
  }

  @ParameterizedTest(name = "{0} -> {1}")
  @CsvSource(
      delimiter = ';',
      value = {
        "name=&ownerId=OWNER&riskLevel=LOW; error-system-name",
        "name=Veri+Ambar%C4%B1&ownerId=OWNER&riskLevel=LOW; error-system-name",
        "name=X&ownerId=&riskLevel=LOW; error-system-owner",
        "name=X&ownerId=OTHER&riskLevel=LOW; error-system-owner",
        "name=X&ownerId=OWNER&riskLevel=; error-system-risk"
      })
  void invalidSystemIsShownAgain(String form, String errorTestId) throws Exception {
    HttpResponse<String> response =
        post(
            SYSTEMS + "/new",
            form.replace("OWNER", userId("owner1").toString())
                .replace("OTHER", userId("emp1").toString()));

    assertRejected(response, errorTestId);
    assertEquals(5, count("target_systems"));
  }

  @Test
  void invalidPermissionIsShownAgainWithItsSystem() throws Exception {
    Long erp = systemId("Muhasebe (ERP)");
    String url = SYSTEMS + "/" + erp + "/permissions";

    HttpResponse<String> taken = post(url, "code=CRM.EXPORT&riskLevel=HIGH");
    HttpResponse<String> lowerCase = post(url, "code=erp.x&riskLevel=HIGH");

    assertRejected(taken, "error-permission-code");
    assertRejected(lowerCase, "error-permission-code");
    assertAll(
        () -> assertTrue(taken.body().contains("Bu yetki kodu kullanılıyor.")),
        () -> assertTrue(taken.body().contains(">Muhasebe (ERP) yetkileri<")),
        () ->
            assertTrue(tag(taken.body(), "input-permission-code").contains("value=\"CRM.EXPORT\"")),
        () -> assertTrue(isSelected(taken.body(), "HIGH")));
    assertRejected(post(url, "code=ERP.X&riskLevel="), "error-permission-risk");
    assertEquals(
        404, post(SYSTEMS + "/999999/permissions", "code=ERP.X&riskLevel=LOW").statusCode());
  }

  @Test
  void ruleIsAddedOnceAndDeleted() throws Exception {
    Long view = permissionId("CRM.CUSTOMER_VIEW");
    Long edit = permissionId("CRM.CUSTOMER_EDIT");
    assertEquals(4, countOf(page(SOD_RULES), "row-sod-rule-"));

    HttpResponse<String> added = post(SOD_RULES, rule(view, edit, "Dört göz ilkesi"));
    assertEquals(302, added.statusCode(), added.body());
    String page = page(SOD_RULES);
    assertTrue(page.contains("Kural eklendi: CRM.CUSTOMER_VIEW ve CRM.CUSTOMER_EDIT"), page);
    assertEquals(5, countOf(page, "row-sod-rule-"));

    HttpResponse<String> reversed = post(SOD_RULES, rule(edit, view, "Yine"));
    assertRejected(reversed, "error-sod-second");
    assertTrue(reversed.body().contains("Bu çift için zaten bir kural var."));
    assertTrue(tag(reversed.body(), "input-sod-description").contains("value=\"Yine\""));
    assertTrue(isSelected(reversed.body(), edit.toString()));

    Long id =
        jdbcTemplate.queryForObject(
            "SELECT id FROM sod_rules WHERE description = 'Dört göz ilkesi'", Long.class);
    assertTrue(has(page, "btn-delete-sod-rule-" + id));
    assertEquals(302, post(SOD_RULES + "/" + id + "/delete", "").statusCode());
    String after = page(SOD_RULES);
    assertTrue(has(after, "alert-sod-deleted"));
    assertEquals(4, countOf(after, "row-sod-rule-"));
    assertEquals(404, post(SOD_RULES + "/" + id + "/delete", "").statusCode());
  }

  @Test
  void invalidRuleIsShownAgain() throws Exception {
    Long export = permissionId("DWH.EXPORT");

    HttpResponse<String> same = post(SOD_RULES, rule(export, export, "x"));
    assertRejected(same, "error-sod-second");
    assertTrue(same.body().contains("Birinci yetkiden farklı bir yetki seçin."));
    assertRejected(post(SOD_RULES, rule(null, export, "x")), "error-sod-first");
    assertRejected(post(SOD_RULES, rule(export, null, "x")), "error-sod-second");
    assertRejected(
        post(SOD_RULES, rule(export, permissionId("ERP.REPORT_VIEW"), " ")),
        "error-sod-description");

    HttpResponse<String> unknown = post(SOD_RULES, rule(export, 999999L, "x"));
    assertEquals(422, unknown.statusCode());
    assertTrue(unknown.body().contains(">PERMISSION_NOT_FOUND<"));
    assertEquals(4, count("sod_rules"));
  }

  @Test
  void pagesExplainThatNothingExistsYet() throws Exception {
    jdbcTemplate.update("DELETE FROM sod_rules");
    assertTrue(has(page(SOD_RULES), "empty-state"));
    assertFalse(has(page(SOD_RULES), "tbl-sod-rules"));

    jdbcTemplate.update("DELETE FROM user_permissions");
    jdbcTemplate.update("DELETE FROM permissions");
    jdbcTemplate.update("DELETE FROM target_systems");
    String systems = page(SYSTEMS);
    assertTrue(has(systems, "empty-state"));
    assertFalse(has(systems, "btn-add-permission"));
  }

  @Test
  void pagesAreTranslatedAndClosedToOthers() throws Exception {
    post("/preferences/locale", "locale=en");
    for (String path : List.of(ROLES, SYSTEMS, SYSTEMS + "/new", SOD_RULES)) {
      String page = page(path);
      assertFalse(page.contains("??"), path);
    }
    assertTrue(page(ROLES).contains(">1 user<"));
    assertTrue(page(ROLES).contains(">2 users<"));

    client = new HttpTestClient(port);
    client.login("sec1", HttpTestClient.SEED_PASSWORD);
    for (String path : List.of(ROLES, SYSTEMS, SYSTEMS + "/new", SOD_RULES)) {
      assertEquals(403, client.get(path).statusCode(), path);
    }
    assertEquals(403, post(SOD_RULES + "/1/delete", "").statusCode());
  }

  private static void assertRejected(HttpResponse<String> response, String errorTestId) {
    assertEquals(400, response.statusCode());
    String page = response.body();
    assertAll(
        () -> assertTrue(has(page, "alert-api-error")),
        () -> assertTrue(page.contains(">VALIDATION_FAILED<")),
        () -> assertEquals(1, countOf(page, "error-(?!code)")),
        () -> assertTrue(has(page, errorTestId), errorTestId),
        () -> assertFalse(page.contains("??"), "missing message"));
  }

  private static String rule(Long first, Long second, String description) {
    return "permissionAId="
        + (first == null ? "" : first)
        + "&permissionBId="
        + (second == null ? "" : second)
        + "&description="
        + encode(description);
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

  private Integer count(String table) {
    return jdbcTemplate.queryForObject("SELECT count(*) FROM " + table, Integer.class);
  }

  private Long systemId(String name) {
    return jdbcTemplate.queryForObject(
        "SELECT id FROM target_systems WHERE name = ?", Long.class, name);
  }

  private Long permissionId(String code) {
    return jdbcTemplate.queryForObject(
        "SELECT id FROM permissions WHERE code = ?", Long.class, code);
  }

  private Long userId(String username) {
    return jdbcTemplate.queryForObject(
        "SELECT id FROM users WHERE username = ?", Long.class, username);
  }
}
