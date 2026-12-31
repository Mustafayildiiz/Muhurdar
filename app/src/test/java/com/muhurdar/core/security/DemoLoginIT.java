package com.muhurdar.core.security;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.muhurdar.model.AuditAction;
import com.muhurdar.repository.AuditLogRepository;
import com.muhurdar.support.HttpTestClient;
import com.muhurdar.support.MutableClock;
import java.net.http.HttpResponse;
import java.time.Duration;
import java.time.Instant;
import java.util.List;
import java.util.Map;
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

/** Demo accounts are never locked; the demo profile limits logins per IP instead. */
@SpringBootTest(
    webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT,
    properties = "muhurdar.demo.password=DemoTest1234")
@ActiveProfiles("demo")
@Import(DemoLoginIT.ClockTestConfig.class)
@Testcontainers
class DemoLoginIT {

  private static final String PASSWORD = "DemoTest1234";
  private static final String WRONG = "WrongPass999";
  private static final String ME = "/api/users/me";

  @Container @ServiceConnection
  static final PostgreSQLContainer POSTGRES = new PostgreSQLContainer("postgres:17-alpine");

  @LocalServerPort private int port;

  @Autowired private MutableClock clock;
  @Autowired private AuditLogRepository auditLogRepository;

  private HttpTestClient client;

  @BeforeEach
  void startNewRateLimitWindow() {
    client = new HttpTestClient(port);
    clock.advance(Duration.ofMinutes(1));
  }

  @Test
  void demoAccountIsNotLockedByWrongPasswords() throws Exception {
    long before = failedLoginEvents();
    for (int i = 0; i < 8; i++) {
      assertEquals(401, client.api("GET", ME, "emp1", WRONG).statusCode());
    }

    assertEquals(200, client.api("GET", ME, "emp1", PASSWORD).statusCode());
    assertEquals(before + 8, failedLoginEvents());
    assertTrue(
        auditLogRepository.findAll().stream()
            .noneMatch(event -> event.getAction() == AuditAction.ACCOUNT_LOCKED));
  }

  @Test
  void twentyFirstLoginWithinOneMinuteIsRejectedOnApiAndWeb() throws Exception {
    for (int i = 0; i < 20; i++) {
      assertEquals(200, client.api("GET", ME, "emp1", PASSWORD).statusCode());
    }

    HttpResponse<String> api = client.api("GET", ME, "emp1", PASSWORD);
    assertEquals(429, api.statusCode());
    assertTrue(api.body().contains("\"TOO_MANY_REQUESTS\""));
    HttpResponse<String> web = client.login("emp1", PASSWORD);
    assertEquals(429, web.statusCode());
    assertTrue(web.body().contains("data-testid=\"error-state\""));

    clock.advance(Duration.ofMinutes(1));
    assertEquals(302, client.login("emp1", PASSWORD).statusCode());
  }

  @Test
  void loginPageOffersOneAccountPerRoleWithThePassword() throws Exception {
    String page = client.get("/login").body();

    assertTrue(page.contains("data-demo-password=\"" + PASSWORD + "\""));
    assertTrue(page.contains("data-testid=\"alert-demo-reset\""));
    Map<String, String> accounts =
        Map.of(
            "employee", "emp1",
            "manager", "mgr1",
            "system-owner", "owner1",
            "security", "sec1",
            "auditor", "auditor1",
            "admin", "admin1");
    for (Map.Entry<String, String> account : accounts.entrySet()) {
      assertTrue(page.contains("data-testid=\"demo-account-" + account.getKey() + "\""));
      assertTrue(page.contains("data-demo-username=\"" + account.getValue() + "\""));
      assertEquals(302, client.login(account.getValue(), PASSWORD).statusCode());
      String home = client.get("/").body();
      assertTrue(home.contains("data-testid=\"menu-user\""), account.getValue());
    }
  }

  @Test
  void loginPageAlsoOffersTheOtherApprovers() throws Exception {
    String page = client.get("/login").body();

    for (String username : List.of("dir1", "mgr2", "owner2", "sec2")) {
      assertTrue(page.contains("data-testid=\"demo-account-" + username + "\""), username);
      assertTrue(page.contains("data-demo-username=\"" + username + "\""), username);
      assertEquals(302, client.login(username, PASSWORD).statusCode());
    }
  }

  private long failedLoginEvents() {
    return auditLogRepository.findAll().stream()
        .filter(event -> event.getAction() == AuditAction.LOGIN_FAILED)
        .count();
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
