package com.muhurdar.core.security;

import static org.junit.jupiter.api.Assertions.assertAll;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.muhurdar.support.HttpTestClient;
import java.net.http.HttpResponse;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.function.Executable;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.web.server.LocalServerPort;
import org.springframework.boot.testcontainers.service.connection.ServiceConnection;
import org.springframework.test.context.ActiveProfiles;
import org.testcontainers.junit.jupiter.Container;
import org.testcontainers.junit.jupiter.Testcontainers;
import org.testcontainers.postgresql.PostgreSQLContainer;

/**
 * Checks every URL level row of the role matrix (docs/06) with one seeded user per role. Most
 * endpoints are built in later phases, so "allowed" means that security lets the request pass.
 */
@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT)
@ActiveProfiles("test")
@Testcontainers
class RoleMatrixIT {

  private static final List<String> USERS =
      List.of("emp1", "mgr1", "owner1", "sec1", "auditor1", "admin1");
  private static final String ALL = "emp1 mgr1 owner1 sec1 auditor1 admin1";
  private static final String CREATORS = "emp1 mgr1 owner1 sec1";
  private static final String APPROVERS = "mgr1 owner1 sec1";
  private static final String OVERSIGHT = "sec1 auditor1";
  private static final String DIRECTORY = "sec1 auditor1 admin1";

  @Container @ServiceConnection
  static final PostgreSQLContainer POSTGRES = new PostgreSQLContainer("postgres:17-alpine");

  private static final Map<String, HttpTestClient> SESSIONS = new HashMap<>();

  @LocalServerPort private int port;

  @BeforeEach
  void signInOncePerRole() throws Exception {
    for (String user : USERS) {
      if (!SESSIONS.containsKey(user)) {
        HttpTestClient session = new HttpTestClient(port);
        assertEquals(302, session.login(user, HttpTestClient.SEED_PASSWORD).statusCode());
        SESSIONS.put(user, session);
      }
    }
  }

  @ParameterizedTest(name = "{0} {1}")
  @CsvSource({
    "GET, /api/dashboard, " + ALL,
    "GET, /api/notifications, " + ALL,
    "GET, /api/users/me, " + ALL,
    "GET, /api/users/lookup, " + ALL,
    "GET, /api/systems, " + ALL,
    // Record based: the services answer with NOT_FOUND, SELF_APPROVAL_FORBIDDEN, REVOKE_FORBIDDEN.
    "GET, /api/changes, " + ALL,
    "GET, /api/changes/1, " + ALL,
    "POST, /api/changes/1/approve, " + ALL,
    "POST, /api/changes/1/raise-risk, " + ALL,
    "POST, /api/changes/1/cancel, " + ALL,
    "POST, /api/changes/1/start, " + ALL,
    "POST, /api/changes/1/result, " + ALL,
    "POST, /api/changes/1/close, " + ALL,
    "GET, /api/changes/1/revisions, " + ALL,
    "GET, /api/changes/1/revisions/diff?from=1&to=2, " + ALL,
    "POST, /api/access-revocations, " + ALL,
    "POST, /api/changes, " + CREATORS,
    "POST, /api/access-requests, " + CREATORS,
    "GET, /api/approvals/pending, " + APPROVERS,
    "GET, /api/delegations, " + APPROVERS,
    "POST, /api/delegations, " + APPROVERS,
    "DELETE, /api/delegations/999, " + APPROVERS,
    "GET, /api/audit, " + OVERSIGHT,
    "GET, /api/reports/summary, " + OVERSIGHT,
    "GET, /api/reports/changes.csv, " + OVERSIGHT,
    "GET, /api/users, " + DIRECTORY,
    // Also open to the user and the manager, who are not among the users of this test.
    "GET, /api/users/1/permissions, " + DIRECTORY,
    "GET, /api/sod-rules, " + DIRECTORY,
    "POST, /api/users, admin1",
    "PATCH, /api/users/1, admin1",
    "POST, /api/users/1/roles, admin1",
    "POST, /api/systems, admin1",
    "PATCH, /api/systems/1, admin1",
    "POST, /api/systems/1/permissions, admin1",
    "POST, /api/sod-rules, admin1",
    "DELETE, /api/sod-rules/999, admin1"
  })
  void apiEndpointIsOpenOnlyToItsRoles(String method, String path, String allowedUsers)
      throws Exception {
    HttpTestClient client = new HttpTestClient(port);
    Set<String> allowed = Set.of(allowedUsers.split(" "));
    List<Executable> checks = new ArrayList<>();
    for (String user : USERS) {
      HttpResponse<String> response = client.api(method, path, user, HttpTestClient.SEED_PASSWORD);
      if (allowed.contains(user)) {
        checks.add(() -> assertPassedSecurity(user, response));
      } else {
        checks.add(() -> assertEquals(403, response.statusCode(), user));
        checks.add(() -> assertTrue(response.body().contains("\"ACCESS_DENIED\""), user));
      }
    }
    HttpResponse<String> anonymous = client.api(method, path, null, null);
    checks.add(() -> assertEquals(401, anonymous.statusCode(), "anonymous"));
    assertAll(checks);
  }

  @ParameterizedTest(name = "{0}")
  @CsvSource({
    "/, " + ALL,
    "/notifications, " + ALL,
    "/changes/1, " + ALL,
    "/changes/1/revisions, " + ALL,
    "/changes, " + CREATORS,
    "/changes/new, " + CREATORS,
    "/access-requests/new, " + CREATORS,
    "/access-requests/preview, " + CREATORS,
    "/approvals, " + APPROVERS,
    "/delegations, " + APPROVERS,
    "/reports, " + OVERSIGHT,
    "/reports/changes.csv, " + OVERSIGHT,
    "/audit, " + OVERSIGHT,
    "/admin/users, " + DIRECTORY,
    "/admin/roles, admin1",
    "/admin/systems, admin1",
    "/admin/sod-rules, admin1"
  })
  void webPageIsOpenOnlyToItsRoles(String path, String allowedUsers) throws Exception {
    Set<String> allowed = Set.of(allowedUsers.split(" "));
    List<Executable> checks = new ArrayList<>();
    for (String user : USERS) {
      HttpResponse<String> response = SESSIONS.get(user).get(path);
      if (allowed.contains(user)) {
        checks.add(() -> assertPassedSecurity(user, response));
      } else {
        checks.add(() -> assertEquals(403, response.statusCode(), user));
      }
    }
    HttpResponse<String> anonymous = new HttpTestClient(port).get(path);
    checks.add(() -> assertEquals(302, anonymous.statusCode(), "anonymous"));
    checks.add(
        () ->
            assertTrue(
                anonymous.headers().firstValue("Location").orElse("").endsWith("/login"),
                "anonymous is sent to the login page"));
    assertAll(checks);
  }

  @ParameterizedTest
  @CsvSource({"emp1", "sec1", "auditor1"})
  void adminUserPageIsReadOnlyForOtherRoles(String user) throws Exception {
    HttpTestClient session = new HttpTestClient(port);
    String token = session.csrfToken();
    session.postForm(
        "/login",
        "username=" + user + "&password=" + HttpTestClient.SEED_PASSWORD + "&_csrf=" + token);

    assertEquals(
        403, session.postForm("/admin/users", "_csrf=" + session.csrfToken()).statusCode());
  }

  private static void assertPassedSecurity(String user, HttpResponse<String> response) {
    assertFalse(
        Set.of(302, 401, 403).contains(response.statusCode()),
        user + " should pass but got " + response.statusCode());
  }
}
