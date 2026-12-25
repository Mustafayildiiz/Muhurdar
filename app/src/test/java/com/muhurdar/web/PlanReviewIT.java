package com.muhurdar.web;

import static com.muhurdar.support.HtmlPage.has;
import static com.muhurdar.support.HtmlPage.item;
import static com.muhurdar.support.HtmlPage.location;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.muhurdar.llm.LlmClient;
import com.muhurdar.llm.LlmException;
import com.muhurdar.llm.LlmRequest;
import com.muhurdar.support.HttpTestClient;
import java.net.URLEncoder;
import java.net.http.HttpResponse;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.util.UUID;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.Timeout;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.boot.test.web.server.LocalServerPort;
import org.springframework.boot.testcontainers.service.connection.ServiceConnection;
import org.springframework.context.annotation.Bean;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.context.ActiveProfiles;
import org.testcontainers.junit.jupiter.Container;
import org.testcontainers.junit.jupiter.Testcontainers;
import org.testcontainers.postgresql.PostgreSQLContainer;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;

/** The advice of a fake model: shown when it is there, and never in the way when it is not. */
@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT)
@ActiveProfiles("test")
@Testcontainers
@Timeout(90)
class PlanReviewIT {

  @Container @ServiceConnection
  static final PostgreSQLContainer POSTGRES = new PostgreSQLContainer("postgres:17-alpine");

  private static final JsonMapper JSON = JsonMapper.builder().build();
  private static final String PASSWORD = HttpTestClient.SEED_PASSWORD;
  private static final String CRM = "Müşteri Yönetimi (CRM)";
  private static final String WARNING = "Yedek <b>doğrulanmıyor</b>.";

  @TestConfiguration
  static class FakeModel {

    @Bean
    Model model() {
      return new Model();
    }
  }

  /** Answers when it is told to. */
  static class Model implements LlmClient {

    private volatile CountDownLatch mayAnswer = new CountDownLatch(0);
    private volatile CountDownLatch asked = new CountDownLatch(1);
    private volatile boolean broken;

    @Override
    public String generate(LlmRequest request) {
      asked.countDown();
      try {
        mayAnswer.await();
      } catch (InterruptedException e) {
        Thread.currentThread().interrupt();
        throw new LlmException(LlmException.Reason.UNAVAILABLE, "Interrupted");
      }
      if (broken) {
        throw new LlmException(LlmException.Reason.UNAVAILABLE, "Out of order");
      }
      return "{\"warnings\": [\"" + WARNING + "\", \"Süre yazmıyor.\"]}";
    }
  }

  @LocalServerPort private int port;

  @Autowired private JdbcTemplate jdbcTemplate;
  @Autowired private Model model;

  private HttpTestClient client;

  /** Reviews are kept for as long as the application runs, so every test has a plan of its own. */
  private final String plan = "Yedekten dön " + UUID.randomUUID();

  @BeforeEach
  void resetData() throws Exception {
    client = new HttpTestClient(port);
    assertEquals(204, client.api("POST", "/api/test/reset", null, null).statusCode());
    model.broken = false;
    model.asked = new CountDownLatch(1);
    model.mayAnswer = new CountDownLatch(0);
  }

  @AfterEach
  void letTheModelGo() {
    model.mayAnswer.countDown();
  }

  @Test
  void everyActionWorksWhileTheModelDoesNotAnswer() throws Exception {
    model.mayAnswer = new CountDownLatch(1);

    JsonNode approved = createdSubmittedAndApproved();

    assertTrue(model.asked.await(10, TimeUnit.SECONDS), "the model was asked");
    assertEquals("APPROVED", approved.get("status").asString());
    assertEquals("[]", approved.get("planWarnings").toString());
    signIn("emp1");
    assertFalse(has(client.get("/changes/" + approved.get("id")).body(), "card-ai-review"));

    model.mayAnswer.countDown();
    assertEquals(2, awaitWarnings(approved.get("id").asLong()).size());
  }

  @Test
  void everyActionWorksWhenTheModelFails() throws Exception {
    model.broken = true;

    JsonNode approved = createdSubmittedAndApproved();

    assertTrue(model.asked.await(10, TimeUnit.SECONDS), "the model was asked");
    assertEquals("APPROVED", approved.get("status").asString());
    assertEquals("[]", detail(approved.get("id").asLong()).get("planWarnings").toString());
  }

  @Test
  void warningsAreShownOnTheRecordAndInItsForm() throws Exception {
    Long id = created();
    assertEquals(WARNING, awaitWarnings(id).get(0).asString());
    signIn("emp1");

    for (String path : new String[] {"/changes/" + id, "/changes/" + id + "/edit"}) {
      String page = client.get(path).body();
      assertTrue(has(page, "card-ai-review"), path);
      assertTrue(page.contains(">Geri dönüş planı önerileri</h2>"), path);
      assertTrue(page.contains("Otomatik öneri · gönderimi engellemez"), path);
      assertTrue(item(page, "ai-warning-1").contains("Yedek &lt;b&gt;doğrulanmıyor"), path);
      assertTrue(item(page, "ai-warning-2").contains("Süre yazmıyor."), path);
      assertFalse(has(page, "ai-warning-3"), path);
    }
    String token = client.csrfToken();
    client.postForm("/preferences/locale", "locale=en&_csrf=" + token);
    for (String path : new String[] {"/changes/" + id, "/changes/" + id + "/edit"}) {
      String page = client.get(path).body();
      assertTrue(page.contains(">Suggestions for the backout plan</h2>"), path);
      assertTrue(page.contains("does not block the submission"), path);
    }
  }

  /** Nothing is stored, but the form has the same plan again. */
  @Test
  void refusedFormHasTheWarningsAboutItsOwnText() throws Exception {
    signIn("emp1");
    String form =
        "title=&description=x&backoutPlan="
            + URLEncoder.encode(plan, StandardCharsets.UTF_8)
            + "&andSubmit=true&_csrf=";

    String first = client.postForm("/changes/new", form + client.csrfToken()).body();
    assertFalse(has(first, "card-ai-review"));

    String later = first;
    for (int i = 0; i < 100 && !has(later, "card-ai-review"); i++) {
      Thread.sleep(100);
      later = client.postForm("/changes/new", form + client.csrfToken()).body();
    }
    assertTrue(has(later, "card-ai-review"));
    assertFalse(has(client.get("/changes/new").body(), "card-ai-review"));
  }

  /** Nobody can change the plan any more, so nobody needs advice. */
  @Test
  void cancelledRecordHasNoWarnings() throws Exception {
    Long id = created();
    awaitWarnings(id);

    jdbcTemplate.update("UPDATE changes SET status = 'CANCELLED' WHERE id = ?", id);

    assertEquals("[]", detail(id).get("planWarnings").toString());
  }

  private JsonNode createdSubmittedAndApproved() throws Exception {
    Long id = created();
    String change = "/api/changes/" + id;
    JsonNode draft = detail(id);
    ok(
        client.putJson(
            change, "emp1", PASSWORD, body(draft.get("version").asLong(), "Yeni başlık")));
    ok(post(change + "/submit", "emp1", "{\"version\": " + versionOf(id) + "}"));
    JsonNode current = detail(id);
    while (current.get("status").asString().equals("PENDING_APPROVAL")) {
      String approver =
          current
              .get("approvalSteps")
              .valueStream()
              .filter(step -> step.get("decision").asString().equals("PENDING"))
              .findFirst()
              .orElseThrow()
              .get("approver")
              .get("username")
              .asString();
      ok(post(change + "/approve", approver, "{\"version\": " + versionOf(id) + "}"));
      current = detail(id);
    }
    return current;
  }

  private Long created() throws Exception {
    HttpResponse<String> response = post("/api/changes", "emp1", body(null, "Bakım"));
    assertEquals(201, response.statusCode(), response.body());
    return JSON.readTree(response.body()).get("id").asLong();
  }

  private String body(Long version, String title) {
    Long system =
        jdbcTemplate.queryForObject(
            "SELECT id FROM target_systems WHERE name = ?", Long.class, CRM);
    return """
        {"title": "%s", "description": "Açıklama", "targetSystemId": %d, "steps": "Yükselt",
         "backoutPlan": "%s", "checklist": ["Yedek alındı"], "riskLevel": "LOW", "version": %s,
         "plannedAt": "2099-12-18T23:00:00+03:00"}
        """
        .formatted(title, system, plan, version);
  }

  private long versionOf(Long id) throws Exception {
    return detail(id).get("version").asLong();
  }

  private JsonNode awaitWarnings(Long id) throws Exception {
    long end = System.nanoTime() + Duration.ofSeconds(20).toNanos();
    JsonNode warnings = detail(id).get("planWarnings");
    while (warnings.isEmpty() && System.nanoTime() < end) {
      Thread.sleep(100);
      warnings = detail(id).get("planWarnings");
    }
    assertFalse(warnings.isEmpty(), "warnings arrived");
    return warnings;
  }

  private JsonNode detail(Long id) throws Exception {
    return ok(client.api("GET", "/api/changes/" + id, "emp1", PASSWORD));
  }

  private HttpResponse<String> post(String path, String user, String body) throws Exception {
    return client.postJson(path, user, PASSWORD, body);
  }

  private static JsonNode ok(HttpResponse<String> response) {
    assertEquals(200, response.statusCode(), response.body());
    return JSON.readTree(response.body());
  }

  private void signIn(String user) throws Exception {
    String token = client.csrfToken();
    HttpResponse<String> response =
        client.postForm("/login", "username=" + user + "&password=" + PASSWORD + "&_csrf=" + token);
    assertEquals(302, response.statusCode());
    assertFalse(location(response).contains("error"));
  }
}
