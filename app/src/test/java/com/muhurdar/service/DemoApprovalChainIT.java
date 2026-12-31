package com.muhurdar.service;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.muhurdar.support.ChangeFixture;
import com.muhurdar.support.HttpTestClient;
import com.muhurdar.support.MutableClock;
import java.net.http.HttpResponse;
import java.time.Duration;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.Set;
import java.util.regex.MatchResult;
import java.util.regex.Pattern;
import java.util.stream.Collectors;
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
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.context.ActiveProfiles;
import org.testcontainers.junit.jupiter.Container;
import org.testcontainers.junit.jupiter.Testcontainers;
import org.testcontainers.postgresql.PostgreSQLContainer;

/** Visitors of the demo can finish what they start with the accounts of the login page. */
@SpringBootTest(
    webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT,
    properties = "muhurdar.demo.password=DemoTest1234")
@ActiveProfiles("demo")
@Import(DemoApprovalChainIT.ClockTestConfig.class)
@Testcontainers
class DemoApprovalChainIT {

  private static final String PASSWORD = "DemoTest1234";
  private static final Pattern OFFERED = Pattern.compile("data-demo-username=\"([^\"]+)\"");

  @Container @ServiceConnection
  static final PostgreSQLContainer POSTGRES = new PostgreSQLContainer("postgres:17-alpine");

  @LocalServerPort private int port;

  @Autowired private MutableClock clock;
  @Autowired private SeedService seedService;
  @Autowired private JdbcTemplate jdbcTemplate;

  private HttpTestClient client;
  private ChangeFixture fixture;
  private List<String> systems;

  @BeforeEach
  void resetData() {
    client = new HttpTestClient(port);
    fixture = new ChangeFixture(jdbcTemplate);
    seedService.resetAndSeed();
    systems =
        jdbcTemplate.queryForList("SELECT name FROM target_systems ORDER BY id", String.class);
    assertEquals(5, systems.size());
  }

  /** All are open together, so that the security steps are shared between sec1 and sec2. */
  @Test
  void oneAccountPerRoleApprovesTheChangesOfTheEmployeeOnEverySystem() throws Exception {
    List<Long> changes = submitOnEverySystem("emp1");
    assertEquals(
        Set.of("sec1", "sec2"), Set.copyOf(approversOf(changes, "SECURITY")), "both have steps");

    for (String approver : List.of("mgr1", "owner1", "sec1")) {
      startNewRateLimitWindow();
      for (Long id : changes) {
        call(id, "approve", approver);
      }
    }

    for (Long id : changes) {
      assertEquals(
          "APPROVED",
          jdbcTemplate.queryForObject("SELECT status FROM changes WHERE id = ?", String.class, id));
    }
  }

  @Test
  void loginPageOffersEveryApproverThatItsOwnAccountsCanGet() throws Exception {
    Set<String> offered =
        OFFERED
            .matcher(client.get("/login").body())
            .results()
            .map((MatchResult match) -> match.group(1))
            .collect(Collectors.toSet());

    for (String requester : List.of("emp1", "mgr1", "owner1", "sec1")) {
      List<String> approvers = approversOf(submitOnEverySystem(requester), null);
      assertEquals(15, approvers.size(), requester);
      assertTrue(offered.containsAll(approvers), requester + ": " + approvers);
    }
  }

  private List<Long> submitOnEverySystem(String requester) throws Exception {
    startNewRateLimitWindow();
    List<Long> changes = new ArrayList<>();
    for (String system : systems) {
      Long id = fixture.completeSystemChange(requester, system, "HIGH");
      call(id, "submit", requester);
      changes.add(id);
    }
    return changes;
  }

  private void call(Long id, String action, String username) throws Exception {
    Long version =
        jdbcTemplate.queryForObject("SELECT version FROM changes WHERE id = ?", Long.class, id);
    HttpResponse<String> response =
        client.postJson(
            "/api/changes/" + id + "/" + action,
            username,
            PASSWORD,
            "{\"version\": " + version + "}");
    assertEquals(200, response.statusCode(), username + ": " + response.body());
  }

  /**
   * @param role null for the approvers of all steps
   */
  private List<String> approversOf(List<Long> changes, String role) {
    List<String> approvers = new ArrayList<>();
    for (Long id : changes) {
      approvers.addAll(
          jdbcTemplate.queryForList(
              "SELECT u.username FROM approval_steps s JOIN users u ON u.id = s.approver_id"
                  + " WHERE s.change_id = ? AND s.required_role = COALESCE(?, s.required_role)",
              String.class,
              id,
              role));
    }
    return approvers;
  }

  private void startNewRateLimitWindow() {
    clock.advance(Duration.ofMinutes(1));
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
