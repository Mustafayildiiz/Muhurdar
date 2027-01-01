package com.muhurdar.core.security;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.muhurdar.model.AuditAction;
import com.muhurdar.model.AuditLog;
import com.muhurdar.model.User;
import com.muhurdar.repository.AuditLogRepository;
import com.muhurdar.repository.UserRepository;
import com.muhurdar.support.HttpTestClient;
import com.muhurdar.support.MutableClock;
import jakarta.servlet.ServletContext;
import java.net.http.HttpResponse;
import java.time.Duration;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.concurrent.Callable;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Tag;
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
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;

/** Login, account lock, session and header behaviour of the web and API security chains. */
@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT)
@ActiveProfiles("test")
@Import(LoginSecurityIT.ClockTestConfig.class)
@Testcontainers
class LoginSecurityIT {

  private static final String PASSWORD = HttpTestClient.SEED_PASSWORD;
  private static final String WRONG = "WrongPass999";
  private static final String ME = "/api/users/me";

  @Container @ServiceConnection
  static final PostgreSQLContainer POSTGRES = new PostgreSQLContainer("postgres:17-alpine");

  private static final JsonMapper JSON = JsonMapper.builder().build();

  @LocalServerPort private int port;

  @Autowired private MutableClock clock;
  @Autowired private UserRepository userRepository;
  @Autowired private AuditLogRepository auditLogRepository;
  @Autowired private ServletContext servletContext;

  private HttpTestClient client;

  @BeforeEach
  void resetData() throws Exception {
    client = new HttpTestClient(port);
    assertEquals(204, client.api("POST", "/api/test/reset", null, null).statusCode());
  }

  @Test
  void profileOfSignedInUserMatchesContract() throws Exception {
    HttpResponse<String> response = client.api("GET", ME, "mgr2", PASSWORD);

    assertEquals(200, response.statusCode());
    JsonNode body = JSON.readTree(response.body());
    Long id = userRepository.findByUsername("mgr2").orElseThrow().getId();
    assertEquals(
        JSON.valueToTree(
            Map.of(
                "id", id.intValue(),
                "username", "mgr2",
                "fullName", "Elif Kaya",
                "roles", List.of("MANAGER"),
                "locale", "en",
                "theme", "SYSTEM",
                "isDemo", false)),
        body);
  }

  @Test
  void apiWithoutCredentialsReturnsUnauthenticatedProblemDetail() throws Exception {
    HttpResponse<String> response = client.api("GET", ME, null, null);

    assertProblem(401, "UNAUTHENTICATED", response);
    JsonNode body = JSON.readTree(response.body());
    assertEquals(ME, body.path("instance").stringValue());
    assertEquals("about:blank", body.path("type").stringValue());
    assertEquals(
        "Kimlik doğrulaması gerekli veya bilgiler hatalı.", body.path("detail").stringValue());
    assertTrue(body.path("errors").isArray());
    assertTrue(
        response.headers().firstValue("Content-Type").orElse("").contains("application/problem"));
    assertTrue(response.headers().firstValue("WWW-Authenticate").orElse("").startsWith("Basic"));
  }

  @Test
  void apiIsStatelessAndNeedsNoCsrfToken() throws Exception {
    HttpResponse<String> response = client.api("POST", "/api/changes", "emp1", PASSWORD);

    assertFalse(List.of(401, 403).contains(response.statusCode()));
    assertTrue(response.headers().firstValue("Set-Cookie").isEmpty());
    assertProblem(401, "UNAUTHENTICATED", client.api("GET", ME, null, null));
  }

  @Test
  void webSessionDoesNotAuthenticateApiRequests() throws Exception {
    client.login("emp1", PASSWORD);

    assertProblem(401, "UNAUTHENTICATED", client.get(ME));
  }

  @Test
  void unknownUserIsRejectedWithoutAuditEvent() throws Exception {
    assertProblem(401, "UNAUTHENTICATED", client.api("GET", ME, "nobody", PASSWORD));
    assertProblem(401, "UNAUTHENTICATED", client.api("GET", ME, "emp1\0", PASSWORD));
    assertEquals(0L, auditLogRepository.count());
  }

  @Test
  void fifthFailureLocksAccountUntilFifteenMinutesPassed() throws Exception {
    for (int i = 0; i < 5; i++) {
      assertProblem(401, "UNAUTHENTICATED", client.api("GET", ME, "emp1", WRONG));
    }

    assertProblem(423, "ACCOUNT_LOCKED", client.api("GET", ME, "emp1", PASSWORD));
    assertRedirect("/login?error=account_locked", client.login("emp1", PASSWORD));
    assertEquals(200, client.api("GET", ME, "emp2", PASSWORD).statusCode());

    clock.advance(Duration.ofMinutes(15).minusSeconds(1));
    assertProblem(423, "ACCOUNT_LOCKED", client.api("GET", ME, "emp1", PASSWORD));

    clock.advance(Duration.ofSeconds(1));
    assertProblem(401, "UNAUTHENTICATED", client.api("GET", ME, "emp1", WRONG));
    assertEquals(200, client.api("GET", ME, "emp1", PASSWORD).statusCode());
  }

  @Test
  @Tag("R7")
  void failuresAndLockAreAuditedWithoutActorOrSystemFlag() throws Exception {
    for (int i = 0; i < 6; i++) {
      client.api("GET", ME, "emp1", WRONG);
    }

    Long userId = userRepository.findByUsername("emp1").orElseThrow().getId();
    List<AuditLog> events = auditLogRepository.findAll();
    assertEquals(5, countOf(events, AuditAction.LOGIN_FAILED));
    assertEquals(1, countOf(events, AuditAction.ACCOUNT_LOCKED));
    assertEquals(6, events.size());
    for (AuditLog event : events) {
      assertNull(event.getActor());
      assertEquals("USER", event.getEntityType());
      assertEquals(userId, event.getEntityId());
      assertFalse(event.getNewValue().containsKey("system"));
      assertFalse(event.getNewValue().toString().contains(WRONG));
    }
  }

  @Test
  void webAndApiShareTheSameFailureCounter() throws Exception {
    for (int i = 0; i < 3; i++) {
      assertRedirect("/login?error=unauthenticated", client.login("emp1", WRONG));
    }
    for (int i = 0; i < 2; i++) {
      assertProblem(401, "UNAUTHENTICATED", client.api("GET", ME, "emp1", WRONG));
    }

    assertRedirect("/login?error=account_locked", client.login("emp1", PASSWORD));
    assertProblem(423, "ACCOUNT_LOCKED", client.api("GET", ME, "emp1", PASSWORD));
  }

  @Test
  void successfulLoginResetsTheCounter() throws Exception {
    for (int round = 0; round < 2; round++) {
      for (int i = 0; i < 4; i++) {
        client.api("GET", ME, "emp1", WRONG);
      }
      assertEquals(200, client.api("GET", ME, "emp1", PASSWORD).statusCode());
    }
  }

  @Test
  void failuresOlderThanFifteenMinutesAreForgotten() throws Exception {
    for (int i = 0; i < 4; i++) {
      client.api("GET", ME, "emp1", WRONG);
    }
    clock.advance(Duration.ofMinutes(15));
    client.api("GET", ME, "emp1", WRONG);

    assertEquals(200, client.api("GET", ME, "emp1", PASSWORD).statusCode());
  }

  @Test
  void parallelFailuresAreCountedExactlyOnceEach() throws Exception {
    List<Callable<Integer>> attempts = new ArrayList<>();
    for (int i = 0; i < 12; i++) {
      attempts.add(() -> new HttpTestClient(port).api("GET", ME, "emp1", WRONG).statusCode());
    }
    try (ExecutorService executor = Executors.newFixedThreadPool(12)) {
      int unauthenticated = 0;
      int locked = 0;
      for (Future<Integer> result : executor.invokeAll(attempts)) {
        unauthenticated += result.get() == 401 ? 1 : 0;
        locked += result.get() == 423 ? 1 : 0;
      }
      assertEquals(5, unauthenticated);
      assertEquals(7, locked);
    }
    List<AuditLog> events = auditLogRepository.findAll();
    assertEquals(5, countOf(events, AuditAction.LOGIN_FAILED));
    assertEquals(1, countOf(events, AuditAction.ACCOUNT_LOCKED));
  }

  @Test
  void inactiveUserCannotSignInOnWebOrApi() throws Exception {
    User user = userRepository.findByUsername("emp2").orElseThrow();
    user.setActive(false);
    userRepository.saveAndFlush(user);

    assertProblem(403, "USER_INACTIVE", client.api("GET", ME, "emp2", PASSWORD));
    assertRedirect("/login?error=user_inactive", client.login("emp2", PASSWORD));
    assertRedirect("/login", client.get("/"));
    // The inactive state is not revealed to somebody who does not know the password.
    assertProblem(401, "UNAUTHENTICATED", client.api("GET", ME, "emp2", WRONG));
  }

  @Test
  void loginPageShowsTranslatedErrorAndTestIds() throws Exception {
    String page = client.get("/login?error=account_locked").body();

    assertTrue(page.contains("hesap kilitlendi"));
    for (String testId :
        List.of("alert-login-error", "input-username", "input-password", "btn-login")) {
      assertTrue(page.contains("data-testid=\"" + testId + "\""), testId);
    }
    String unknownCode = client.get("/login?error=%3Cscript%3E").body();
    assertTrue(unknownCode.contains("Kullanıcı adı veya parola hatalı."));
    assertFalse(unknownCode.contains("<script>"));
    assertFalse(client.get("/login").body().contains("alert-login-error"));
  }

  @Test
  void webLoginOpensSessionAndLogoutEndsIt() throws Exception {
    assertRedirect("/login", client.get("/"));
    // "?continue" is how Spring Security marks a return to the page requested before login.
    assertRedirect("/?continue", client.login("emp1", PASSWORD));
    assertEquals(200, client.get("/").statusCode());

    assertRedirect("/login", client.postForm("/logout", "_csrf=" + client.csrfToken()));
    assertRedirect("/login", client.get("/"));
  }

  @Test
  void webFormsRequireCsrfToken() throws Exception {
    HttpResponse<String> response = client.postForm("/login", "username=emp1&password=" + PASSWORD);

    assertEquals(403, response.statusCode());
    assertRedirect("/login", client.get("/"));
  }

  @Test
  void securityHeadersAreSentByWebAndApi() throws Exception {
    for (HttpResponse<String> response :
        List.of(client.get("/login"), client.api("GET", ME, "emp1", PASSWORD))) {
      assertEquals("DENY", response.headers().firstValue("X-Frame-Options").orElse(""));
      assertEquals("nosniff", response.headers().firstValue("X-Content-Type-Options").orElse(""));
      String csp = response.headers().firstValue("Content-Security-Policy").orElse("");
      assertTrue(csp.contains("default-src 'self'"));
      assertTrue(csp.contains("script-src 'self' 'inline-speculation-rules';"));
      assertFalse(csp.contains("unsafe"));
    }
  }

  @Test
  void staticAssetsNeedNoLogin() throws Exception {
    for (String path :
        List.of("/css/x", "/js/x", "/fonts/x", "/img/x", "/webjars/x", "/favicon.svg")) {
      assertNotEquals(302, client.get(path).statusCode(), path);
    }
  }

  @Test
  void sessionExpiresAfterThirtyMinutes() {
    assertEquals(30, servletContext.getSessionTimeout());
  }

  private static long countOf(List<AuditLog> events, AuditAction action) {
    return events.stream().filter(event -> event.getAction() == action).count();
  }

  private static void assertProblem(int status, String code, HttpResponse<String> response) {
    assertEquals(status, response.statusCode());
    assertEquals(code, JSON.readTree(response.body()).path("code").stringValue());
  }

  private static void assertRedirect(String target, HttpResponse<String> response) {
    assertEquals(302, response.statusCode());
    String location = response.headers().firstValue("Location").orElse("");
    assertEquals(target, location.replaceFirst("^http://localhost:\\d+", ""));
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
