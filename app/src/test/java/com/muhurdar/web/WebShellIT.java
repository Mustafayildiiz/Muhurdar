package com.muhurdar.web;

import static org.junit.jupiter.api.Assertions.assertAll;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.muhurdar.model.User;
import com.muhurdar.repository.UserRepository;
import com.muhurdar.support.HttpTestClient;
import java.net.http.HttpResponse;
import java.util.List;
import java.util.regex.Pattern;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.boot.test.web.server.LocalServerPort;
import org.springframework.boot.testcontainers.service.connection.ServiceConnection;
import org.springframework.context.annotation.Import;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Controller;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.web.bind.annotation.GetMapping;
import org.testcontainers.junit.jupiter.Container;
import org.testcontainers.junit.jupiter.Testcontainers;
import org.testcontainers.postgresql.PostgreSQLContainer;

/** Application shell, role based menu and error pages in the running application. */
@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT)
@ActiveProfiles("test")
@Import(WebShellIT.FailingPageConfig.class)
@Testcontainers
class WebShellIT {

  private static final String PASSWORD = HttpTestClient.SEED_PASSWORD;
  private static final Pattern NAV_LINK =
      Pattern.compile("<a class=\"md-nav-link\" href=\"([^\"]+)\"");
  private static final Pattern NAV_ITEM = Pattern.compile("data-testid=\"(nav-[a-z]+)\"");

  @Container @ServiceConnection
  static final PostgreSQLContainer POSTGRES = new PostgreSQLContainer("postgres:17-alpine");

  @LocalServerPort private int port;

  @Autowired private UserRepository userRepository;

  @Autowired private JdbcTemplate jdbcTemplate;

  private HttpTestClient client;

  @BeforeEach
  void newBrowser() {
    client = new HttpTestClient(port);
  }

  @ParameterizedTest
  @CsvSource({
    "emp1, dashboard changes notifications",
    "mgr1, dashboard changes approvals delegations notifications",
    "owner1, dashboard changes approvals delegations notifications",
    "sec1, dashboard changes approvals delegations notifications reports audit",
    "auditor1, dashboard notifications reports audit",
    "admin1, dashboard notifications users roles systems sod"
  })
  void menuShowsExactlyTheItemsOfTheRole(String username, String items) throws Exception {
    client.login(username, PASSWORD);

    HttpResponse<String> home = client.get("/");

    assertEquals(200, home.statusCode());
    List<String> expected = Pattern.compile(" ").splitAsStream(items).map("nav-"::concat).toList();
    assertEquals(
        expected, NAV_ITEM.matcher(home.body()).results().map(hit -> hit.group(1)).toList());
    List<String> links = NAV_LINK.matcher(home.body()).results().map(hit -> hit.group(1)).toList();
    assertEquals(expected.size(), links.size());
    // The search opens the record list.
    assertEquals(items.contains("changes"), home.body().contains("input-global-search"));
    for (String link : links) {
      // 404 until the page of the item exists, but never a page the role may not open.
      assertNotEquals(403, client.get(link).statusCode(), link);
    }
  }

  @Test
  void shellShowsTheUserAndMarksTheOpenPage() throws Exception {
    client.login("emp1", PASSWORD);

    String home = client.get("/").body();

    assertAll(
        () -> assertTrue(home.contains(">Can Yılmaz<")),
        () -> assertTrue(home.contains(">CY<")),
        () -> assertTrue(home.contains(">Çalışan<")),
        () -> assertEquals(1, home.split("aria-current=\"page\"", -1).length - 1),
        () ->
            assertTrue(
                Pattern.compile("<a[^>]*nav-dashboard[^>]*aria-current=\"page\"")
                    .matcher(home)
                    .find()));
    for (String testId :
        List.of(
            "btn-menu",
            "input-global-search",
            "btn-lang-tr",
            "btn-lang-en",
            "btn-theme-light",
            "btn-theme-dark",
            "btn-theme-system",
            "radio-theme-light",
            "radio-theme-dark",
            "radio-theme-system",
            "btn-notifications",
            "menu-user",
            "btn-logout")) {
      assertEquals(1, home.split("data-testid=\"" + testId + "\"", -1).length - 1, testId);
    }
  }

  @Test
  void pagesAreReadyForChangingTheThemeAndTheNextPageWithoutWaiting() throws Exception {
    client.login("emp1", PASSWORD);

    String home = client.get("/").body();

    assertAll(
        () -> assertEquals(2, home.split(" data-theme-switch", -1).length - 1),
        () -> assertEquals(1, home.split(" data-theme-icon", -1).length - 1),
        () -> assertTrue(home.contains("src=\"/js/prefetch-")));
  }

  @Test
  void loginPageHasNoDemoPanelOutsideTheDemoProfile() throws Exception {
    String page = client.get("/login").body();

    assertTrue(page.contains("data-testid=\"btn-login\""));
    assertTrue(page.contains("data-testid=\"radio-theme-system\""));
    assertFalse(page.contains("demo-panel"));
    assertFalse(page.contains(PASSWORD));
  }

  @ParameterizedTest
  @CsvSource({
    "unauthenticated, Kullanıcı adı veya parola hatalı., true",
    "account_locked, Çok fazla hatalı giriş nedeniyle hesap kilitlendi., false",
    "user_inactive, Bu kullanıcı hesabı pasif., false"
  })
  void onlyWrongCredentialsMarkTheFields(String error, String message, boolean marked)
      throws Exception {
    String page = client.get("/login?error=" + error).body();

    assertTrue(page.contains("data-testid=\"alert-login-error\""));
    assertTrue(page.contains(message));
    assertEquals(marked, page.contains("is-invalid"));
  }

  @ParameterizedTest
  @CsvSource({
    "tr, /admin/roles, 403, Bu sayfaya erişim yetkiniz yok",
    "tr, /no-such-page, 404, Sayfa bulunamadı",
    "tr, /test/failure, 500, Bir şeyler ters gitti",
    "en, /admin/roles, 403, You do not have access to this page",
    "en, /no-such-page, 404, Page not found",
    "en, /test/failure, 500, Something went wrong"
  })
  void errorPagesFollowTheChosenLanguage(String language, String path, int status, String title)
      throws Exception {
    client.postForm("/preferences/locale", "locale=" + language + "&_csrf=" + client.csrfToken());
    client.login("emp1", PASSWORD);

    HttpResponse<String> page = client.get(path);

    assertEquals(status, page.statusCode());
    assertTrue(page.body().contains(title));
    assertTrue(page.body().contains("lang=\"" + language + "\""));
    assertTrue(page.body().contains("data-testid=\"btn-go-home\""));
    assertEquals(status == 500, page.body().contains("data-testid=\"error-trace\""));
    assertFalse(page.body().contains("secret detail"));
  }

  @Test
  void errorPageKeepsTheChosenTheme() throws Exception {
    client.postForm("/preferences/theme", "theme=dark&_csrf=" + client.csrfToken());
    client.login("emp2", PASSWORD);

    String page = client.get("/no-such-page").body();

    assertTrue(page.contains("data-bs-theme=\"dark\""));
    assertTrue(page.contains("data-theme-preference=\"dark\""));
  }

  @Test
  void roleTakenAwayDuringTheSessionIsLostAtOnce() throws Exception {
    client.login("sec2", PASSWORD);
    assertEquals(200, client.get("/admin/users").statusCode());
    setRole("sec2", "EMPLOYEE");
    try {
      assertEquals(403, client.get("/admin/users").statusCode());
      String home = client.get("/").body();
      assertTrue(home.contains("href=\"/changes\""), home);
      assertFalse(home.contains("href=\"/audit\""), home);
    } finally {
      setRole("sec2", "SECURITY");
    }
    assertEquals(200, client.get("/admin/users").statusCode());
  }

  @Test
  void roleGivenDuringTheSessionWorksWithoutANewLogin() throws Exception {
    client.login("emp2", PASSWORD);
    assertEquals(403, client.get("/admin/users").statusCode());
    setRole("emp2", "AUDITOR");
    try {
      assertEquals(200, client.get("/admin/users").statusCode());
    } finally {
      setRole("emp2", "EMPLOYEE");
    }
  }

  @Test
  void userDeactivatedDuringTheSessionIsSignedOut() throws Exception {
    client.login("owner2", PASSWORD);
    assertEquals(200, client.get("/").statusCode());
    setActive("owner2", false);
    try {
      HttpResponse<String> response = client.get("/");

      assertEquals(302, response.statusCode());
      String location = response.headers().firstValue("Location").orElseThrow();
      assertTrue(location.endsWith("/login?error=user_inactive"), location);
      assertEquals(200, client.get("/login?error=user_inactive").statusCode());
    } finally {
      setActive("owner2", true);
    }
    assertEquals(302, client.get("/").statusCode());
  }

  private void setActive(String username, boolean active) {
    User user = userRepository.findByUsername(username).orElseThrow();
    user.setActive(active);
    userRepository.save(user);
  }

  @TestConfiguration
  @Import(FailingPage.class)
  static class FailingPageConfig {}

  @Controller
  static class FailingPage {

    @GetMapping("/test/failure")
    String fail() {
      throw new IllegalStateException("secret detail");
    }
  }

  private void setRole(String username, String role) {
    jdbcTemplate.update(
        "UPDATE user_roles SET role_id = (SELECT id FROM roles WHERE name = ?)"
            + " WHERE user_id = (SELECT id FROM users WHERE username = ?)",
        role,
        username);
  }
}
