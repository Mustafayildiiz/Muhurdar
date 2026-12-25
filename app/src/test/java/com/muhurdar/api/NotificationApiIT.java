package com.muhurdar.api;

import static org.junit.jupiter.api.Assertions.assertAll;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.muhurdar.support.ChangeFixture;
import com.muhurdar.support.HttpTestClient;
import java.net.http.HttpResponse;
import java.time.LocalDate;
import java.time.OffsetDateTime;
import java.time.ZoneId;
import java.util.List;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.web.server.LocalServerPort;
import org.springframework.boot.testcontainers.service.connection.ServiceConnection;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.context.ActiveProfiles;
import org.testcontainers.junit.jupiter.Container;
import org.testcontainers.junit.jupiter.Testcontainers;
import org.testcontainers.postgresql.PostgreSQLContainer;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;

/** In the seed mgr2 stands in for mgr1; mgr2 and sec2 have chosen English. */
@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT)
@ActiveProfiles("test")
@Testcontainers
class NotificationApiIT {

  @Container @ServiceConnection
  static final PostgreSQLContainer POSTGRES = new PostgreSQLContainer("postgres:17-alpine");

  private static final JsonMapper JSON = JsonMapper.builder().build();
  private static final String PASSWORD = HttpTestClient.SEED_PASSWORD;
  private static final String CRM = "Müşteri Yönetimi (CRM)";

  @LocalServerPort private int port;

  @Autowired private JdbcTemplate jdbcTemplate;

  private HttpTestClient client;
  private ChangeFixture fixture;

  @BeforeEach
  void resetData() throws Exception {
    client = new HttpTestClient(port);
    assertEquals(204, client.api("POST", "/api/test/reset", null, null).statusCode());
    fixture = new ChangeFixture(jdbcTemplate);
  }

  @Test
  void approverAndDelegateHearOfTheirTurnInTheirLanguage() throws Exception {
    Long id = submitted();

    assertEquals(List.of("Sıra sizde: CHG-" + id + " onayınızı bekliyor."), messages("mgr1"));
    assertEquals(
        List.of("Your turn as a delegate: CHG-" + id + " is waiting for approval."),
        messages("mgr2"));
    assertEquals(List.of(), messages("owner1"), "not yet the turn of the second step");
    assertEquals(List.of(), messages("emp1"));

    act(id, "approve", "mgr1", "");
    assertEquals(List.of("Sıra sizde: CHG-" + id + " onayınızı bekliyor."), messages("owner1"));
    assertEquals(1, messages("mgr1").size());

    act(id, "approve", "owner1", "");
    assertEquals(List.of("CHG-" + id + " için tüm onaylar tamamlandı."), messages("emp1"));
  }

  @Test
  void delegateWhoAskedForTheRecordIsNotTold() throws Exception {
    // emp1 would stand in for the own manager.
    jdbcTemplate.update("DELETE FROM delegations");
    jdbcTemplate.update(
        "INSERT INTO user_roles (user_id, role_id) SELECT u.id, r.id FROM users u, roles r"
            + " WHERE u.username = 'emp1' AND r.name = 'MANAGER'");
    jdbcTemplate.update(
        "INSERT INTO delegations (from_user_id, to_user_id, role, starts_at, ends_at)"
            + " VALUES ((SELECT id FROM users WHERE username = 'mgr1'),"
            + " (SELECT id FROM users WHERE username = 'emp1'), 'MANAGER',"
            + " NOW() - INTERVAL '1 hour', NOW() + INTERVAL '1 day')");

    submitted();

    assertEquals(1, messages("mgr1").size());
    assertEquals(List.of(), messages("emp1"));
  }

  @Test
  @Tag("R10")
  void endedAndFutureDelegatesAreNotTold() throws Exception {
    jdbcTemplate.update("DELETE FROM delegations");
    for (String period :
        List.of(
            "NOW() - INTERVAL '2 days', NOW() - INTERVAL '1 minute'",
            "NOW() + INTERVAL '1 hour', NOW() + INTERVAL '1 day'")) {
      jdbcTemplate.update(
          "INSERT INTO delegations (from_user_id, to_user_id, role, starts_at, ends_at)"
              + " VALUES ((SELECT id FROM users WHERE username = 'mgr1'),"
              + " (SELECT id FROM users WHERE username = 'mgr2'), 'MANAGER', "
              + period
              + ")");
    }

    submitted();

    assertEquals(1, messages("mgr1").size());
    assertEquals(List.of(), messages("mgr2"));
  }

  @Test
  void requesterHearsOfTheRejection() throws Exception {
    Long id = submitted();

    act(id, "reject", "mgr1", ", \"comment\": \"Eksik\"");

    assertEquals(List.of("CHG-" + id + " gerekçeyle reddedildi."), messages("emp1"));
  }

  @Test
  void requesterHearsThatARaisedRiskReturnedTheRecord() throws Exception {
    LocalDate until = LocalDate.now(ZoneId.of("Europe/Istanbul")).plusDays(60);
    Long id = fixture.accessRequest("emp1", "emp1", "ERP.REPORT_VIEW", "MEDIUM", until);
    act(id, "submit", "emp1", "");

    act(id, "raise-risk", "mgr1", ", \"riskLevel\": \"HIGH\"");

    assertEquals("DRAFT", status(id));
    assertEquals(
        List.of(
            "ACR-"
                + id
                + " taslağa döndü: riski yükseltildiği için yetki en fazla 30 gün istenebilir."),
        messages("emp1"));
  }

  @Test
  void onlyThoseWhoHaveDealtWithTheRecordHearOfItsCancellation() throws Exception {
    Long id = submitted();
    act(id, "cancel", "emp1", "");

    assertEquals("CHG-" + id + " iptal edildi.", messages("mgr1").getFirst());
    assertEquals("CHG-" + id + " was cancelled.", messages("mgr2").getFirst());
    assertEquals(List.of(), messages("owner1"));
    assertEquals(List.of(), messages("emp1"), "cancelled it");

    Long approved = submitted();
    act(approved, "approve", "mgr1", "");
    act(approved, "approve", "owner1", "");
    act(approved, "cancel", "emp1", "");
    assertEquals("CHG-" + approved + " iptal edildi.", messages("mgr1").getFirst());
    assertEquals("CHG-" + approved + " iptal edildi.", messages("owner1").getFirst());

    Long draft = fixture.completeSystemChange("emp1", CRM, "LOW");
    long before = count("SELECT count(*) FROM notifications");
    act(draft, "cancel", "emp1", "");
    assertEquals(before, count("SELECT count(*) FROM notifications"));
  }

  @Test
  void targetUserHearsOfTheGrantAndOfTheRevocation() throws Exception {
    Long id = fixture.accessRequest("mgr1", "emp1", "ERP.REPORT_VIEW");
    act(id, "submit", "mgr1", "");
    approveAll(id);

    assertEquals("CLOSED", status(id));
    assertEquals(List.of("Size ERP.REPORT_VIEW yetkisi tanımlandı."), messages("emp1"));
    assertEquals("ACR-" + id + " için tüm onaylar tamamlandı.", messages("mgr1").getFirst());

    revoke("owner1", id);
    assertEquals("ERP.REPORT_VIEW yetkiniz geri alındı.", messages("emp1").getFirst());
    assertEquals(2, messages("emp1").size());
  }

  @Test
  void whoGivesAPermissionBackIsNotTold() throws Exception {
    revoke("emp1", fixture.grantedAccessRequest("emp1", "emp1", "ERP.REPORT_VIEW", 10));

    assertEquals(List.of(), messages("emp1"));
  }

  @Test
  void requesterHearsOfAFailedGrant() throws Exception {
    Long id = fixture.accessRequest("emp1", "emp1", "ERP.REPORT_VIEW");
    act(id, "submit", "emp1", "");
    jdbcTemplate.update(
        "INSERT INTO sod_rules (permission_a_id, permission_b_id, description)"
            + " SELECT LEAST(a.id, b.id), GREATEST(a.id, b.id), 'Test' FROM permissions a,"
            + " permissions b WHERE a.code = 'ERP.REPORT_VIEW' AND b.code = 'ERP.INVOICE_CREATE'");
    approveAll(id);

    assertEquals("CLOSED", status(id));
    assertEquals(
        List.of(
            "ACR-"
                + id
                + ": Onaylar tamamlandı ama ERP.REPORT_VIEW yetkisi tanımlanamadı."
                + " Nedeni kaydın sonucunda yazıyor.",
            "ACR-" + id + " için tüm onaylar tamamlandı."),
        messages("emp1"));
  }

  @Test
  void newApproverHearsOfTheReassignment() throws Exception {
    Long id = submitted();
    deactivate("owner1");
    assertEquals(
        List.of(
            "CHG-"
                + id
                + " kaydının bir onay adımı size devredildi; sırası gelince haber verilir."),
        messages("owner2"));

    deactivate("mgr1");
    assertEquals(
        List.of("Sıra sizde: CHG-" + id + " kaydının onayı size devredildi."), messages("dir1"));

    act(id, "approve", "dir1", "");
    assertEquals("Sıra sizde: CHG-" + id + " onayınızı bekliyor.", messages("owner2").getFirst());
  }

  @Test
  void administratorHearsOfAStepNobodyCanTake() throws Exception {
    Long id = submitted();
    deactivate("owner2");

    deactivate("owner1");

    assertEquals(
        List.of(
            "CHG-"
                + id
                + ": Pasife alınan Murat Çelik yerine uygun bir onaylayıcı bulunamadı;"
                + " onay adımı bekliyor."),
        messages("admin1"));
  }

  @Test
  void refusedSubmissionLeavesNoNotification() throws Exception {
    Long id = fixture.systemChange("emp1", CRM);

    HttpResponse<String> refused = post(id, "submit", "emp1", "");

    assertEquals(422, refused.statusCode(), refused.body());
    assertEquals(0, count("SELECT count(*) FROM notifications"));
  }

  @Test
  void listIsPagedAndCountsAllUnreadOnes() throws Exception {
    Long first = submitted();
    Long second = submitted();
    Long third = submitted();

    HttpResponse<String> response = get("mgr1", "?size=2");
    JsonNode page = JSON.readTree(response.body());
    JsonNode newest = page.get("content").get(0);
    assertAll(
        () -> assertEquals("3", unreadCount(response)),
        () -> assertEquals(3, page.get("totalElements").asInt()),
        () -> assertEquals(2, page.get("content").size()),
        () -> assertEquals(third.longValue(), newest.get("changeId").asLong()),
        () -> assertEquals("CHG-" + third, newest.get("displayNo").asString()),
        () -> assertTrue(newest.get("createdAt").asString().endsWith("+03:00")),
        () -> assertNotNull(OffsetDateTime.parse(newest.get("createdAt").asString())),
        () -> assertTrue(newest.get("readAt").isNull()));

    assertEquals(204, markRead("mgr1", newest.get("id").asLong()).statusCode());

    HttpResponse<String> unread = get("mgr1", "?unread=true&size=1");
    JsonNode rest = JSON.readTree(unread.body());
    assertAll(
        () -> assertEquals("2", unreadCount(unread)),
        () -> assertEquals(2, rest.get("totalElements").asInt()),
        () -> assertEquals(second.longValue(), changeOf(rest, 0)),
        () -> assertEquals(3, messages("mgr1").size(), "the read one stays in the list"),
        () ->
            assertEquals(
                first.longValue(),
                changeOf(JSON.readTree(get("mgr1", "?unread=true&size=1&page=1").body()), 0)));
  }

  @Test
  void languageIsTheOneOfTheReceiverAndNotOfTheRequest() throws Exception {
    Long id = submitted();

    HttpResponse<String> response =
        client.api("GET", "/api/notifications", "mgr1", PASSWORD, "Accept-Language", "en");

    assertEquals(
        "Sıra sizde: CHG-" + id + " onayınızı bekliyor.",
        JSON.readTree(response.body()).get("content").get(0).get("message").asString());
  }

  @Test
  void onlyTheReceiverReadsANotification() throws Exception {
    submitted();
    long id = JSON.readTree(get("mgr1", "").body()).get("content").get(0).get("id").asLong();

    for (String other : List.of("owner1", "sec1", "admin1")) {
      HttpResponse<String> refused = markRead(other, id);
      assertEquals(404, refused.statusCode(), other);
      assertEquals("NOT_FOUND", JSON.readTree(refused.body()).get("code").asString());
    }
    assertEquals(404, markRead("mgr1", 999_999).statusCode());
    assertEquals("1", unreadCount(get("mgr1", "")));
    assertEquals(401, client.api("GET", "/api/notifications", null, null).statusCode());

    assertEquals(204, markRead("mgr1", id).statusCode());
    String readAt = readAt(id);
    assertEquals("0", unreadCount(get("mgr1", "")));
    assertEquals(204, markRead("mgr1", id).statusCode());
    assertEquals(readAt, readAt(id), "keeps the time of the first reading");
  }

  /** A change of emp1 in the CRM that waits for mgr1 and then for owner1. */
  private Long submitted() throws Exception {
    Long id = fixture.completeSystemChange("emp1", CRM, "LOW");
    act(id, "submit", "emp1", "");
    return id;
  }

  private void approveAll(Long id) throws Exception {
    while ("PENDING_APPROVAL".equals(status(id))) {
      String approver =
          jdbcTemplate.queryForObject(
              "SELECT u.username FROM approval_steps s JOIN users u ON u.id = s.approver_id"
                  + " WHERE s.change_id = ? AND s.decision = 'PENDING'"
                  + " ORDER BY s.step_order LIMIT 1",
              String.class,
              id);
      act(id, "approve", approver, "");
    }
  }

  private void act(Long id, String action, String user, String more) throws Exception {
    HttpResponse<String> response = post(id, action, user, more);
    assertEquals(200, response.statusCode(), response.body());
  }

  private HttpResponse<String> post(Long id, String action, String user, String more)
      throws Exception {
    Long version =
        jdbcTemplate.queryForObject("SELECT version FROM changes WHERE id = ?", Long.class, id);
    return client.postJson(
        "/api/changes/" + id + "/" + action,
        user,
        PASSWORD,
        "{\"version\": " + version + more + "}");
  }

  private void revoke(String user, Long request) throws Exception {
    Long held =
        jdbcTemplate.queryForObject(
            "SELECT id FROM user_permissions WHERE granted_by_change_id = ?", Long.class, request);
    HttpResponse<String> response =
        client.postJson(
            "/api/access-revocations",
            user,
            PASSWORD,
            "{\"userPermissionId\": " + held + ", \"reason\": \"Görev değişti\"}");
    assertEquals(201, response.statusCode(), response.body());
  }

  private void deactivate(String username) throws Exception {
    Long user =
        jdbcTemplate.queryForObject(
            "SELECT id FROM users WHERE username = ?", Long.class, username);
    HttpResponse<String> response =
        client.patchJson("/api/users/" + user, "admin1", PASSWORD, "{\"active\": false}");
    assertEquals(200, response.statusCode(), response.body());
  }

  private HttpResponse<String> get(String user, String query) throws Exception {
    HttpResponse<String> response = client.api("GET", "/api/notifications" + query, user, PASSWORD);
    assertEquals(200, response.statusCode(), response.body());
    return response;
  }

  private HttpResponse<String> markRead(String user, long id) throws Exception {
    return client.api("POST", "/api/notifications/" + id + "/read", user, PASSWORD);
  }

  /** The newest one first. */
  private List<String> messages(String user) throws Exception {
    return JSON.readTree(get(user, "").body())
        .get("content")
        .valueStream()
        .map(notification -> notification.get("message").asString())
        .toList();
  }

  private static String unreadCount(HttpResponse<String> response) {
    return response.headers().firstValue("X-Unread-Count").orElseThrow();
  }

  private static long changeOf(JsonNode page, int index) {
    return page.get("content").get(index).get("changeId").asLong();
  }

  private String status(Long id) {
    return jdbcTemplate.queryForObject("SELECT status FROM changes WHERE id = ?", String.class, id);
  }

  private String readAt(long id) {
    return jdbcTemplate.queryForObject(
        "SELECT read_at::text FROM notifications WHERE id = ?", String.class, id);
  }

  private long count(String sql) {
    return jdbcTemplate.queryForObject(sql, Long.class);
  }
}
