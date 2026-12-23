package com.muhurdar.core.preference;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.muhurdar.model.Theme;
import com.muhurdar.model.User;
import com.muhurdar.repository.AuditLogRepository;
import com.muhurdar.repository.UserRepository;
import com.muhurdar.support.HttpTestClient;
import com.muhurdar.support.MutableClock;
import java.net.http.HttpResponse;
import java.time.Duration;
import java.time.Instant;
import java.util.List;
import java.util.Optional;
import java.util.regex.Pattern;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.boot.test.web.server.LocalServerPort;
import org.springframework.boot.testcontainers.service.connection.ServiceConnection;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Import;
import org.springframework.context.annotation.Primary;
import org.springframework.test.context.ActiveProfiles;
import org.testcontainers.junit.jupiter.Container;
import org.testcontainers.junit.jupiter.Testcontainers;
import org.testcontainers.postgresql.PostgreSQLContainer;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;

/** Language and theme preferences on the web, in the API and across logins. */
@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT)
@ActiveProfiles("test")
@Import(PreferenceIT.ClockTestConfig.class)
@Testcontainers
class PreferenceIT {

  private static final String PASSWORD = HttpTestClient.SEED_PASSWORD;
  private static final String LOCALE_API = "/api/users/me/locale";
  private static final String THEME_API = "/api/users/me/theme";
  private static final String LOCALE_COOKIE = "muhurdar_locale";
  private static final String THEME_COOKIE = "muhurdar_theme";
  private static final String TURKISH_DENIED = "Bu işlemi yapma yetkiniz yok.";
  private static final String ENGLISH_DENIED = "You do not have permission to perform this action.";

  @Container @ServiceConnection
  static final PostgreSQLContainer POSTGRES = new PostgreSQLContainer("postgres:17-alpine");

  private static final JsonMapper JSON = JsonMapper.builder().build();

  @LocalServerPort private int port;

  @Autowired private MutableClock clock;
  @Autowired private UserRepository userRepository;
  @Autowired private AuditLogRepository auditLogRepository;

  private HttpTestClient client;

  @BeforeEach
  void resetData() throws Exception {
    client = new HttpTestClient(port);
    assertEquals(204, client.api("POST", "/api/test/reset", null, null).statusCode());
  }

  @Test
  void preferencesSurviveLogoutAndLoginInAnotherBrowser() throws Exception {
    client.login("emp1", PASSWORD);
    assertEquals(302, choose(client, "theme", "dark").statusCode());
    assertEquals(302, choose(client, "locale", "en").statusCode());
    assertProfile("emp1", "en", Theme.DARK);
    logout(client);

    HttpTestClient otherBrowser = new HttpTestClient(port);
    otherBrowser.login("emp1", PASSWORD);

    assertCookies(otherBrowser, "en", "dark");
    assertPageLanguage("en", otherBrowser);
  }

  @Test
  void choiceOnLoginPageIsWrittenToTheProfileAtLogin() throws Exception {
    assertEquals(302, choose(client, "theme", "dark").statusCode());
    assertEquals(302, choose(client, "locale", "en").statusCode());
    assertPageLanguage("en", client);
    assertProfile("emp1", "tr", Theme.SYSTEM);

    // A failed attempt does not lose the choice.
    client.login("emp1", "WrongPass999");
    client.login("emp1", PASSWORD);

    assertProfile("emp1", "en", Theme.DARK);
    assertCookies(client, "en", "dark");
  }

  @Test
  void localeAndThemeChoicesAreIndependent() throws Exception {
    setProfile("mgr2", "en", Theme.LIGHT);
    choose(client, "theme", "dark");

    client.login("mgr2", PASSWORD);

    assertProfile("mgr2", "en", Theme.DARK);
    assertCookies(client, "en", "dark");
  }

  @Test
  void profileReplacesAnOlderCookieWhenNothingWasChosen() throws Exception {
    choose(client, "theme", "dark");
    choose(client, "locale", "en");
    client.login("emp1", PASSWORD);
    logout(client);
    assertCookies(client, "en", "dark");
    setProfile("emp1", "tr", Theme.LIGHT);

    client.login("emp1", PASSWORD);

    assertProfile("emp1", "tr", Theme.LIGHT);
    assertCookies(client, "tr", "light");
  }

  @Test
  void choiceIsForgottenAfterTheLoginItWasMadeFor() throws Exception {
    choose(client, "theme", "dark");
    client.login("emp1", PASSWORD);
    setProfile("emp1", "tr", Theme.LIGHT);

    // The session is still open, so only removing the attribute keeps the old choice away.
    client.login("emp1", PASSWORD);

    assertProfile("emp1", "tr", Theme.LIGHT);
    assertCookies(client, "tr", "light");
  }

  @Test
  void loginKeepsTheRequestedPage() throws Exception {
    choose(client, "theme", "dark");
    client.get("/changes/new");

    HttpResponse<String> response = client.login("emp1", PASSWORD);

    assertEquals("/changes/new?continue", location(response));
  }

  @Test
  void profileLanguageWinsOverAnOutdatedCookieOnThePage() throws Exception {
    client.login("emp1", PASSWORD);
    assertPageLanguage("tr", client);

    patch("emp1", LOCALE_API, "{\"locale\":\"en\"}");

    assertEquals(Optional.of("tr"), client.cookie(LOCALE_COOKIE));
    assertPageLanguage("en", client);
  }

  @Test
  void apiStoresPreferencesAndSetsCookies() throws Exception {
    HttpResponse<String> locale = patch("emp1", LOCALE_API, "{\"locale\":\"en\"}");
    HttpResponse<String> theme = patch("emp1", THEME_API, "{\"theme\":\"DARK\"}");

    assertEquals(204, locale.statusCode());
    assertEquals(204, theme.statusCode());
    assertProfile("emp1", "en", Theme.DARK);
    assertPreferenceCookie("muhurdar_locale=en", locale);
    assertPreferenceCookie("muhurdar_theme=dark", theme);
    JsonNode me = JSON.readTree(client.api("GET", "/api/users/me", "emp1", PASSWORD).body());
    assertEquals("en", me.path("locale").stringValue());
    assertEquals("DARK", me.path("theme").stringValue());
  }

  @Test
  void apiPreferencesNeedAuthentication() throws Exception {
    assertEquals(401, client.patchJson(LOCALE_API, null, null, "{\"locale\":\"en\"}").statusCode());
    assertEquals(401, client.patchJson(THEME_API, null, null, "{\"theme\":\"DARK\"}").statusCode());
  }

  @ParameterizedTest
  @CsvSource(
      delimiter = '|',
      textBlock =
          """
          locale | {"locale":"de"}   | PATTERN
          locale | {"locale":"TR"}   | PATTERN
          locale | {"locale":""}     | PATTERN
          locale | {"locale":null}   | NOT_NULL
          locale | {}                | NOT_NULL
          theme  | {"theme":"BLUE"}  | PATTERN
          theme  | {"theme":"dark"}  | PATTERN
          theme  | {"theme":0}       | PATTERN
          theme  | {"theme":null}    | NOT_NULL
          theme  | {}                | NOT_NULL
          """)
  void apiRejectsInvalidValuesWithFieldErrors(String field, String json, String code)
      throws Exception {
    HttpResponse<String> response = patch("emp1", "/api/users/me/" + field, json);

    assertEquals(400, response.statusCode());
    JsonNode body = JSON.readTree(response.body());
    assertEquals("VALIDATION_FAILED", body.path("code").stringValue());
    assertEquals(1, body.path("errors").size());
    assertEquals(field, body.path("errors").get(0).path("field").stringValue());
    assertEquals(code, body.path("errors").get(0).path("code").stringValue());
    assertTrue(response.headers().firstValue("Set-Cookie").isEmpty());
    assertProfile("emp1", "tr", Theme.SYSTEM);
  }

  @ParameterizedTest
  @ValueSource(strings = {"", "null", "[]", "{\"theme\":"})
  void apiRejectsMissingOrMalformedBody(String json) throws Exception {
    HttpResponse<String> response = patch("emp1", THEME_API, json);

    assertEquals(400, response.statusCode());
    assertEquals("VALIDATION_FAILED", JSON.readTree(response.body()).path("code").stringValue());
  }

  @ParameterizedTest
  @CsvSource({"locale, de", "locale, TR", "locale, ''", "theme, blue", "theme, ''"})
  void webRejectsInvalidValues(String preference, String value) throws Exception {
    assertEquals(400, choose(client, preference, value).statusCode());
    assertEquals(
        400,
        client.postForm("/preferences/" + preference, "_csrf=" + client.csrfToken()).statusCode());

    assertTrue(client.cookie(LOCALE_COOKIE).isEmpty());
    assertTrue(client.cookie(THEME_COOKIE).isEmpty());
    client.login("emp1", PASSWORD);
    assertProfile("emp1", "tr", Theme.SYSTEM);
  }

  @Test
  void webThemeIsCaseInsensitiveAndCookieIsProtected() throws Exception {
    HttpResponse<String> theme = choose(client, "theme", "DARK");
    HttpResponse<String> locale = choose(client, "locale", "en");

    assertPreferenceCookie("muhurdar_theme=dark", theme);
    assertPreferenceCookie("muhurdar_locale=en", locale);
  }

  @Test
  void webPreferencesRequireCsrfToken() throws Exception {
    assertEquals(403, client.postForm("/preferences/theme", "theme=dark").statusCode());
    assertEquals(403, client.postForm("/preferences/locale", "locale=en").statusCode());
    client.login("emp1", PASSWORD);

    assertEquals(403, client.postForm("/preferences/theme", "theme=dark").statusCode());
    assertEquals(403, client.postForm("/preferences/locale", "locale=en").statusCode());
    assertProfile("emp1", "tr", Theme.SYSTEM);
    assertCookies(client, "tr", "system");
  }

  @Test
  void webReturnsToTheReferringPageButNeverToAnotherSite() throws Exception {
    String site = "http://localhost:" + port;

    assertEquals(
        "/login?error=unauthenticated", returnTarget(site + "/login?error=unauthenticated"));
    assertEquals("/", returnTarget("http://evil.test/login"));
    assertEquals("/", returnTarget(site + "//evil.test/login"));
    assertEquals("/", returnTarget("//evil.test"));
    assertEquals("/", returnTarget(site + "/preferences/theme"));
    assertEquals("/", location(choose(client, "theme", "dark")));
  }

  @Test
  void deactivatedUserWithOpenSessionCannotChangeTheProfile() throws Exception {
    client.login("emp1", PASSWORD);
    String form = "theme=dark&_csrf=" + client.csrfToken();
    User user = user("emp1");
    user.setActive(false);
    userRepository.saveAndFlush(user);

    HttpResponse<String> response = client.postForm("/preferences/theme", form);
    assertEquals(302, response.statusCode());
    assertTrue(
        response
            .headers()
            .firstValue("Location")
            .orElseThrow()
            .endsWith("/login?error=user_inactive"));

    assertProfile("emp1", "tr", Theme.SYSTEM);
    assertEquals(Optional.of("system"), client.cookie(THEME_COOKIE));
  }

  @Test
  void changesSetUpdatedAtOnlyWhenNeededAndAreNotAudited() throws Exception {
    client.login("emp2", PASSWORD);
    Instant seeded = user("emp2").getUpdatedAt();
    clock.advance(Duration.ofMinutes(5));

    choose(client, "theme", "system");
    choose(client, "locale", "tr");
    assertEquals(seeded, user("emp2").getUpdatedAt(), "nothing changed");

    choose(client, "theme", "dark");
    assertEquals(clock.instant(), user("emp2").getUpdatedAt());
    clock.advance(Duration.ofMinutes(5));
    choose(client, "locale", "en");
    assertEquals(clock.instant(), user("emp2").getUpdatedAt());
    assertEquals(0L, auditLogRepository.count());
  }

  @ParameterizedTest(name = "{0} with Accept-Language {1}")
  @CsvSource({
    "mgr2, , en",
    "mgr2, tr, tr",
    "mgr2, fr, en",
    "emp1, , tr",
    "emp1, en, en",
    "emp1, fr, tr",
    "emp1, *, tr"
  })
  void apiUsesAcceptLanguageThenProfileLanguage(
      String username, String acceptLanguage, String expected) throws Exception {
    // A contradicting language cookie of the same client must not matter.
    choose(client, "locale", "en".equals(expected) ? "tr" : "en");
    String[] headers =
        acceptLanguage == null ? new String[0] : new String[] {"Accept-Language", acceptLanguage};

    // Rejected by the security filters.
    HttpResponse<String> denied = client.api("GET", "/api/audit", username, PASSWORD, headers);
    assertEquals(403, denied.statusCode());
    assertEquals("en".equals(expected) ? ENGLISH_DENIED : TURKISH_DENIED, detail(denied));
    // Rejected by the controller.
    HttpResponse<String> invalid = client.patchJson(LOCALE_API, username, PASSWORD, "{}", headers);
    assertEquals(400, invalid.statusCode());
    assertEquals(
        "en".equals(expected)
            ? "The request contains invalid fields."
            : "İstekteki bazı alanlar geçersiz.",
        detail(invalid));
  }

  private String returnTarget(String referer) throws Exception {
    return location(
        client.postForm(
            "/preferences/theme", "theme=dark&_csrf=" + client.csrfToken(), "Referer", referer));
  }

  private static HttpResponse<String> choose(HttpTestClient client, String name, String value)
      throws Exception {
    return client.postForm(
        "/preferences/" + name, name + "=" + value + "&_csrf=" + client.csrfToken());
  }

  private static void logout(HttpTestClient client) throws Exception {
    assertEquals(302, client.postForm("/logout", "_csrf=" + client.csrfToken()).statusCode());
  }

  private HttpResponse<String> patch(String username, String path, String json) throws Exception {
    return new HttpTestClient(port).patchJson(path, username, PASSWORD, json);
  }

  private User user(String username) {
    return userRepository.findByUsername(username).orElseThrow();
  }

  private void setProfile(String username, String locale, Theme theme) {
    User user = user(username);
    user.setLocale(locale);
    user.setTheme(theme);
    userRepository.saveAndFlush(user);
  }

  private void assertProfile(String username, String locale, Theme theme) {
    User user = user(username);
    assertEquals(locale, user.getLocale());
    assertEquals(theme, user.getTheme());
  }

  private static void assertCookies(HttpTestClient client, String locale, String theme) {
    assertEquals(Optional.of(locale), client.cookie(LOCALE_COOKIE));
    assertEquals(Optional.of(theme), client.cookie(THEME_COOKIE));
  }

  private static void assertPreferenceCookie(String pair, HttpResponse<String> response) {
    List<String> cookies = response.headers().allValues("Set-Cookie");
    String cookie =
        cookies.stream().filter(value -> value.startsWith(pair + ";")).findFirst().orElse("");
    for (String attribute : List.of("Path=/", "HttpOnly", "SameSite=Lax", "Max-Age=31536000")) {
      assertTrue(cookie.contains(attribute), attribute + " is missing in " + cookies);
    }
  }

  private static void assertPageLanguage(String language, HttpTestClient client) throws Exception {
    Pattern html = Pattern.compile("<html[^>]*\\blang=\"" + language + "\"");
    assertTrue(html.matcher(client.get("/login").body()).find(), language);
  }

  private static String location(HttpResponse<String> response) {
    assertEquals(302, response.statusCode());
    return response
        .headers()
        .firstValue("Location")
        .orElse("")
        .replaceFirst("^http://localhost:\\d+", "");
  }

  private static String detail(HttpResponse<String> response) {
    return JSON.readTree(response.body()).path("detail").stringValue();
  }

  @TestConfiguration
  static class ClockTestConfig {

    @Bean
    @Primary
    MutableClock mutableClock() {
      return new MutableClock(Instant.parse("2026-12-22T09:00:00Z"));
    }
  }
}
