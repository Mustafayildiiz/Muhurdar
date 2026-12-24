package com.muhurdar.web;

import static org.junit.jupiter.api.Assertions.assertAll;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.muhurdar.support.ChangeFixture;
import com.muhurdar.support.HtmlPage;
import com.muhurdar.support.HttpTestClient;
import java.net.http.HttpResponse;
import java.util.List;
import org.junit.jupiter.api.BeforeEach;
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

@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT)
@ActiveProfiles("test")
@Testcontainers
class NotificationPagesIT {

  @Container @ServiceConnection
  static final PostgreSQLContainer POSTGRES = new PostgreSQLContainer("postgres:17-alpine");

  @LocalServerPort private int port;

  @Autowired private JdbcTemplate jdbcTemplate;

  private HttpTestClient client;

  /** A draft of emp1, whose manager is mgr1. */
  private Long change;

  @BeforeEach
  void resetData() throws Exception {
    client = new HttpTestClient(port);
    assertEquals(204, client.api("POST", "/api/test/reset", null, null).statusCode());
    change = new ChangeFixture(jdbcTemplate).systemChange("emp1", "İnsan Kaynakları (İK)");
  }

  @Test
  void bellShowsTheCountAndTheThreeNewest() throws Exception {
    List<Long> ids = List.of(turn("mgr1"), turn("mgr1"), turn("mgr1"), turn("mgr1"));
    login("mgr1");

    String page = client.get("/").body();

    assertAll(
        () -> assertTrue(page.contains(">4</span>")),
        () -> assertTrue(page.contains("Bildirimler (4 yeni)")),
        () -> assertTrue(HtmlPage.has(page, "dropdown-notifications")),
        () -> assertTrue(HtmlPage.has(page, "link-all-notifications")),
        () -> assertEquals(3, HtmlPage.countOf(page, "notification-item-")),
        () -> assertFalse(HtmlPage.has(page, "notification-item-" + ids.getFirst())),
        () ->
            assertTrue(
                HtmlPage.item(page, "notification-item-" + ids.getLast())
                    .contains("Sıra sizde: CHG-" + change + " onayınızı bekliyor.")));
  }

  @Test
  void readingOpensTheRecord() throws Exception {
    Long id = turn("sec1");
    login("sec1");
    String before = client.get("/notifications").body();
    assertTrue(HtmlPage.item(before, "notification-item-" + id).contains(">Yeni<"));
    assertFalse(HtmlPage.has(before, "dropdown-notifications"), "the list is there already");

    HttpResponse<String> opened = open(id);

    assertEquals(302, opened.statusCode());
    assertTrue(HtmlPage.location(opened).endsWith("/changes/" + change));
    String after = client.get("/notifications").body();
    assertAll(
        () -> assertFalse(HtmlPage.item(after, "notification-item-" + id).contains(">Yeni<")),
        () -> assertFalse(HtmlPage.has(after, "badge-notifications")));
  }

  @Test
  void recordTheReceiverMayNotSeeIsNotOpened() throws Exception {
    Long id = turn("admin1");
    login("admin1");

    HttpResponse<String> opened = open(id);

    assertEquals(302, opened.statusCode());
    assertTrue(HtmlPage.location(opened).endsWith("/notifications"));
    assertEquals(200, client.get("/notifications").statusCode());
  }

  @Test
  void notificationsOfOthersAreNeitherShownNorOpened() throws Exception {
    Long id = turn("mgr1");
    login("owner1");

    String page = client.get("/notifications").body();

    assertTrue(HtmlPage.has(page, "empty-state"));
    assertFalse(HtmlPage.has(page, "notification-item-" + id));
    assertEquals(404, open(id).statusCode());
    assertEquals(
        1,
        jdbcTemplate.queryForObject(
            "SELECT count(*) FROM notifications WHERE read_at IS NULL", Integer.class));
  }

  @Test
  void pageIsInTheLanguageOfTheReceiver() throws Exception {
    Long id = turn("mgr2");
    login("mgr2");

    String page = client.get("/notifications").body();

    assertAll(
        () -> assertTrue(page.contains("Notifications (1 new)")),
        () ->
            assertTrue(
                HtmlPage.item(page, "notification-item-" + id)
                    .contains("Your turn: CHG-" + change + " is waiting for your approval.")),
        () -> assertTrue(page.contains("1–1 of 1 notifications")));
  }

  @Test
  void longListsHavePages() throws Exception {
    for (int i = 0; i < 21; i++) {
      turn("mgr1");
    }
    login("mgr1");

    assertEquals(20, HtmlPage.countOf(client.get("/notifications").body(), "notification-item-"));
    String last = client.get("/notifications?page=1").body();
    assertEquals(1, HtmlPage.countOf(last, "notification-item-"));
    assertTrue(last.contains("21–21 / 21 bildirim"));
    HttpResponse<String> beyond = client.get("/notifications?page=7");
    assertEquals(302, beyond.statusCode());
    assertTrue(HtmlPage.location(beyond).endsWith("/notifications?page=1"));
  }

  private Long turn(String receiver) {
    return jdbcTemplate.queryForObject(
        "INSERT INTO notifications (user_id, change_id, message_key, message_args)"
            + " VALUES ((SELECT id FROM users WHERE username = ?), ?, 'notification.turn',"
            + " jsonb_build_array(?::text)) RETURNING id",
        Long.class,
        receiver,
        change,
        "CHG-" + change);
  }

  private void login(String username) throws Exception {
    assertEquals(302, client.login(username, HttpTestClient.SEED_PASSWORD).statusCode());
  }

  private HttpResponse<String> open(Long id) throws Exception {
    return client.postForm("/notifications/" + id + "/read", "_csrf=" + client.csrfToken());
  }
}
