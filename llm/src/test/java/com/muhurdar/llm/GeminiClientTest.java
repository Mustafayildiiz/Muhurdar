package com.muhurdar.llm;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.muhurdar.llm.LlmException.Reason;
import com.sun.net.httpserver.HttpExchange;
import com.sun.net.httpserver.HttpServer;
import java.io.IOException;
import java.net.InetAddress;
import java.net.InetSocketAddress;
import java.net.URI;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Deque;
import java.util.List;
import java.util.Map;
import java.util.concurrent.locks.LockSupport;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;

class GeminiClientTest {

  private static final JsonMapper JSON = JsonMapper.builder().build();
  private static final String KEY = "secret-key";
  private static final LlmRequest QUESTION = new LlmRequest("Be brief", "What is it?", null);

  private final Deque<Answer> answers = new ArrayDeque<>();
  private final List<String> requests = new ArrayList<>();
  private final List<Duration> pauses = new ArrayList<>();
  private HttpServer server;
  private Duration delay = Duration.ZERO;
  private GeminiClient client;

  private record Answer(int status, String retryAfter, String body) {}

  @BeforeEach
  void start() throws IOException {
    server = HttpServer.create(new InetSocketAddress(InetAddress.getLoopbackAddress(), 0), 0);
    server.createContext("/", this::handle);
    server.start();
    client = client(Duration.ZERO);
  }

  @AfterEach
  void stop() {
    server.stop(0);
  }

  @Test
  void questionIsSentAndOnlyTheTextOfTheAnswerIsReturned() {
    answer(
        200,
        """
        {"candidates": [{"finishReason": "STOP", "content": {"role": "model", "parts": [
          {"text": "Let me think", "thought": true}, {"text": "A "}, {"text": "test"}]}}]}
        """);

    assertEquals("A test", client.generate(QUESTION));

    assertEquals("POST /v1beta/models/some-model:generateContent " + KEY, requests.get(0));
    JsonNode body = JSON.readTree(requests.get(1));
    assertEquals("Be brief", body.at("/systemInstruction/parts/0/text").asString());
    assertEquals("user", body.at("/contents/0/role").asString());
    assertEquals("What is it?", body.at("/contents/0/parts/0/text").asString());
    assertFalse(body.has("generationConfig"));
  }

  @Test
  void schemaAsksForJson() {
    answer(200, text("{}"));

    client.generate(new LlmRequest("", "", JSON.readTree("{\"type\": \"object\"}")));

    JsonNode config = JSON.readTree(requests.get(1)).get("generationConfig");
    assertEquals("application/json", config.get("responseMimeType").asString());
    assertEquals("object", config.at("/responseJsonSchema/type").asString());
  }

  @ParameterizedTest
  @ValueSource(ints = {408, 429, 500, 503, 504})
  void busyServiceIsAskedAgain(int status) {
    answer(status, "not JSON");
    answer(200, text("Now"));

    assertEquals("Now", client.generate(QUESTION));

    assertEquals(List.of(Duration.ofSeconds(5)), pauses);
    assertEquals(List.of("some-model", "some-model"), askedModels());
  }

  @Test
  void serviceThatStaysBusyIsGivenUp() {
    for (int i = 0; i < 2 * GeminiClient.MAX_ATTEMPTS; i++) {
      answer(503, "{\"error\": {\"status\": \"UNAVAILABLE\", \"message\": \"Overloaded\"}}");
    }

    LlmException error = failure();

    assertEquals(Reason.UNAVAILABLE, error.reason());
    assertEquals(
        "some-model: Gemini answered 503 UNAVAILABLE Overloaded;"
            + " other-model: Gemini answered 503 UNAVAILABLE Overloaded",
        error.getMessage());
    assertTrue(answers.isEmpty());
  }

  @Test
  void modelThatIsGoneMakesRoomForTheNextWhichIsThenAskedFirst() {
    answer(404, "{}");
    answer(200, text("1"));
    answer(200, text("2"));

    assertEquals("1", client.generate(QUESTION));
    assertEquals("other-model", client.model());
    assertEquals("2", client.generate(QUESTION));

    assertEquals(List.of("some-model", "other-model", "other-model"), askedModels());
    assertEquals(List.of(), pauses);
  }

  @Test
  void firstModelIsAskedAgainWhenTheOtherOneFails() {
    answer(404, "{}");
    answer(200, text("1"));
    answer(404, "{}");
    answer(200, text("2"));

    client.generate(QUESTION);
    assertEquals("2", client.generate(QUESTION));

    assertEquals("some-model", client.model());
  }

  @Test
  void slowModelIsNotAskedTwice() {
    client = client(Duration.ZERO, Duration.ofMillis(300));
    delay = Duration.ofMillis(900);
    answer(200, text("Too late"));
    answer(200, text("Too late"));

    LlmException error = failure();

    assertEquals(Reason.UNAVAILABLE, error.reason());
    assertTrue(error.getMessage().startsWith("some-model: No answer within"), error.getMessage());
    assertEquals(List.of(), pauses);
  }

  @Test
  void demandedWaitIsKept() {
    answers.add(new Answer(429, "7", "{}"));
    answer(200, text("1"));
    answer(429, "{\"error\": {\"details\": [{}, {\"retryDelay\": \"12.5s\"}]}}");
    answer(200, text("2"));

    client.generate(QUESTION);
    client.generate(QUESTION);

    assertEquals(List.of(Duration.ofSeconds(8), Duration.ofSeconds(13)), pauses);
  }

  @Test
  void nobodyWaitsForTomorrow() {
    answer(429, "{\"error\": {\"details\": [{\"retryDelay\": \"3600s\"}]}}");
    answer(200, text("Now"));

    assertEquals("Now", client.generate(QUESTION));
    assertEquals(List.of(), pauses);
    assertEquals(List.of("some-model", "other-model"), askedModels());
  }

  @ParameterizedTest
  @ValueSource(ints = {400, 403})
  void refusedRequestIsNotRepeatedAndTheKeyStaysSecret(int status) {
    answer(status, "{\"error\": {\"status\": \"NO\", \"message\": \"Key " + KEY + " is bad\"}}");

    LlmException error = failure();

    assertEquals(Reason.REFUSED, error.reason());
    assertEquals("Gemini answered " + status + " NO Key *** is bad", error.getMessage());
  }

  @ParameterizedTest
  @ValueSource(
      strings = {
        "{\"promptFeedback\": {\"blockReason\": \"SAFETY\"}}",
        "{\"candidates\": [{\"finishReason\": \"MAX_TOKENS\","
            + " \"content\": {\"parts\": [{\"text\": \"Half an ans\"}]}}]}",
        "{\"candidates\": [{\"finishReason\": \"STOP\"}]}",
        "{}",
        "<html>"
      })
  void incompleteAnswerIsNone(String body) {
    answer(200, body);

    assertEquals(Reason.NO_ANSWER, failure().reason());
  }

  @Test
  void unreachableServiceIsUnavailable() {
    server.stop(0);

    LlmException error = failure();

    assertEquals(Reason.UNAVAILABLE, error.reason());
    assertNull(error.getCause());
    assertEquals(2 * (GeminiClient.MAX_ATTEMPTS - 1), pauses.size());
  }

  @Test
  void requestsKeepTheirDistance() {
    client = client(Duration.ofHours(1));
    answer(200, text("1"));
    answer(200, text("2"));

    client.generate(QUESTION);
    assertEquals(List.of(), pauses);
    client.generate(QUESTION);

    assertEquals(1, pauses.size());
    assertTrue(pauses.getFirst().compareTo(Duration.ofMinutes(59)) > 0);
  }

  @Test
  void clientNeedsAKey() {
    assertTrue(GeminiClient.from(Map.of()).isEmpty());
    assertTrue(GeminiClient.from(Map.of("GEMINI_API_KEY", " ")).isEmpty());
    assertTrue(GeminiClient.from(Map.of("GEMINI_API_KEY", "k", "GEMINI_MODEL", "")).isPresent());
    LlmClient chosen =
        GeminiClient.from(Map.of("GEMINI_API_KEY", "k", "GEMINI_MODEL", " a , b")).orElseThrow();
    assertEquals("a", chosen.model());
    Map<String, String> wrongModel = Map.of("GEMINI_API_KEY", "k", "GEMINI_MODEL", "../x");
    assertThrows(IllegalArgumentException.class, () -> GeminiClient.from(wrongModel));
  }

  private GeminiClient client(Duration distance) {
    return client(distance, Duration.ofSeconds(10));
  }

  private GeminiClient client(Duration distance, Duration timeout) {
    return new GeminiClient(
        URI.create("http://localhost:" + server.getAddress().getPort()),
        KEY,
        List.of("some-model", "other-model"),
        timeout,
        distance,
        pauses::add);
  }

  private List<String> askedModels() {
    return requests.stream()
        .filter(request -> request.startsWith("POST "))
        .map(request -> request.replaceAll(".*/models/|:generateContent.*", ""))
        .toList();
  }

  private LlmException failure() {
    return assertThrows(LlmException.class, () -> client.generate(QUESTION));
  }

  private void answer(int status, String body) {
    answers.add(new Answer(status, null, body));
  }

  private static String text(String text) {
    return "{\"candidates\": [{\"finishReason\": \"STOP\", \"content\": {\"parts\": [{\"text\": \""
        + text
        + "\"}]}}]}";
  }

  private void handle(HttpExchange exchange) throws IOException {
    requests.add(
        exchange.getRequestMethod()
            + " "
            + exchange.getRequestURI()
            + " "
            + exchange.getRequestHeaders().getFirst("x-goog-api-key"));
    requests.add(new String(exchange.getRequestBody().readAllBytes(), StandardCharsets.UTF_8));
    Answer answer = answers.remove();
    if (delay.isPositive()) {
      LockSupport.parkNanos(delay.toNanos());
    }
    if (answer.retryAfter() != null) {
      exchange.getResponseHeaders().add("Retry-After", answer.retryAfter());
    }
    byte[] body = answer.body().getBytes(StandardCharsets.UTF_8);
    exchange.sendResponseHeaders(answer.status(), body.length);
    exchange.getResponseBody().write(body);
    exchange.close();
  }
}
