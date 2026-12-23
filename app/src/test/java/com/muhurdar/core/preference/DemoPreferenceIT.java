package com.muhurdar.core.preference;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.muhurdar.model.Theme;
import com.muhurdar.model.User;
import com.muhurdar.repository.UserRepository;
import com.muhurdar.support.HttpTestClient;
import com.muhurdar.support.MutableClock;
import java.net.http.HttpResponse;
import java.time.Duration;
import java.time.Instant;
import java.util.Optional;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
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

/** The shared demo accounts keep language and theme only in the cookies of each visitor. */
@SpringBootTest(
    webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT,
    properties = "muhurdar.demo.password=DemoTest1234")
@ActiveProfiles("demo")
@Import(DemoPreferenceIT.ClockTestConfig.class)
@Testcontainers
class DemoPreferenceIT {

  private static final String PASSWORD = "DemoTest1234";

  /** The profile of this demo account is English with the system theme. */
  private static final String USERNAME = "mgr2";

  @Container @ServiceConnection
  static final PostgreSQLContainer POSTGRES = new PostgreSQLContainer("postgres:17-alpine");

  @LocalServerPort private int port;

  @Autowired private MutableClock clock;
  @Autowired private UserRepository userRepository;

  private HttpTestClient client;
  private Instant updatedAt;

  @BeforeEach
  void startNewRateLimitWindow() {
    client = new HttpTestClient(port);
    updatedAt = user().getUpdatedAt();
    clock.advance(Duration.ofMinutes(1));
  }

  @AfterEach
  void profileIsNeverWritten() {
    User user = user();
    assertTrue(user.isDemo());
    assertEquals("en", user.getLocale());
    assertEquals(Theme.SYSTEM, user.getTheme());
    assertEquals(updatedAt, user.getUpdatedAt());
  }

  @Test
  void signedInChangeOnlySetsTheCookies() throws Exception {
    client.login(USERNAME, PASSWORD);
    assertCookies("en", "system");

    assertEquals(302, choose("theme", "dark").statusCode());
    assertEquals(302, choose("locale", "tr").statusCode());

    assertCookies("tr", "dark");
    assertTrue(client.get("/login").body().contains("lang=\"tr\""));
  }

  @Test
  void apiChangeOnlySetsTheCookies() throws Exception {
    HttpResponse<String> theme =
        client.patchJson("/api/users/me/theme", USERNAME, PASSWORD, "{\"theme\":\"DARK\"}");
    HttpResponse<String> locale =
        client.patchJson("/api/users/me/locale", USERNAME, PASSWORD, "{\"locale\":\"tr\"}");

    assertEquals(204, theme.statusCode());
    assertEquals(204, locale.statusCode());
    assertCookies("tr", "dark");
  }

  @Test
  void choiceOnLoginPageStaysInTheCookie() throws Exception {
    choose("theme", "light");

    client.login(USERNAME, PASSWORD);

    // Only the theme was chosen, so the missing language cookie comes from the profile.
    assertCookies("en", "light");
  }

  @Test
  void existingCookiesWinAtTheNextLoginWithoutChoice() throws Exception {
    client.login(USERNAME, PASSWORD);
    choose("theme", "dark");
    choose("locale", "tr");
    client.postForm("/logout", "_csrf=" + client.csrfToken());

    client.login(USERNAME, PASSWORD);

    assertCookies("tr", "dark");
  }

  @Test
  void apiFallsBackToTheProfileLanguage() throws Exception {
    String english = "You do not have permission to perform this action.";

    assertTrue(client.api("GET", "/api/audit", USERNAME, PASSWORD).body().contains(english));
    choose("locale", "tr");
    assertTrue(client.api("GET", "/api/audit", USERNAME, PASSWORD).body().contains(english));
  }

  private HttpResponse<String> choose(String name, String value) throws Exception {
    return client.postForm(
        "/preferences/" + name, name + "=" + value + "&_csrf=" + client.csrfToken());
  }

  private void assertCookies(String locale, String theme) {
    assertEquals(Optional.of(locale), client.cookie("muhurdar_locale"));
    assertEquals(Optional.of(theme), client.cookie("muhurdar_theme"));
  }

  private User user() {
    return userRepository.findByUsername(USERNAME).orElseThrow();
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
