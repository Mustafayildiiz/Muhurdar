package com.muhurdar.llm;

import com.muhurdar.llm.LlmException.Reason;
import java.io.IOException;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.net.http.HttpTimeoutException;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import tools.jackson.core.JacksonException;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;
import tools.jackson.databind.node.JsonNodeFactory;
import tools.jackson.databind.node.ObjectNode;

/**
 * Asks Gemini through its REST API. Requests keep a distance from each other, because the free tier
 * allows only a few per minute. Each model has its own quota and its own load, so the next one is
 * asked when a model is busy, used up or gone.
 */
public final class GeminiClient implements LlmClient {

  public static final String KEY_VARIABLE = "GEMINI_API_KEY";
  public static final String MODEL_VARIABLE = "GEMINI_MODEL";

  /**
   * Stable and part of the free tier (January 2027). The first one writes the best plans, the
   * others answer faster and are less busy.
   */
  static final List<String> DEFAULT_MODELS =
      List.of("gemini-3.6-flash", "gemini-3.5-flash-lite", "gemini-3.1-flash-lite");

  /** For each model. */
  static final int MAX_ATTEMPTS = 2;

  /** Whoever is told to wait longer has used up the day. */
  static final Duration MAX_WAIT = Duration.ofSeconds(60);

  private static final URI GOOGLE = URI.create("https://generativelanguage.googleapis.com");
  private static final Duration TIMEOUT = Duration.ofSeconds(120);
  private static final Duration DISTANCE = Duration.ofSeconds(6);
  private static final Duration FIRST_WAIT = Duration.ofSeconds(5);
  private static final Pattern MODEL = Pattern.compile("[A-Za-z0-9.-]+");
  private static final Pattern SECONDS = Pattern.compile("(\\d{1,9})(\\.\\d+)?s?");
  private static final JsonMapper JSON = JsonMapper.builder().build();

  private final HttpClient client;
  private final URI server;
  private final List<String> models;
  private final String key;
  private final Duration timeout;
  private final Duration distance;
  private final Pause pause;
  private long lastRequest;
  private boolean asked;

  /** The model that gave the last answer; it is asked first. */
  private int current;

  /** Waits; a test only takes notes. */
  @FunctionalInterface
  interface Pause {
    void sleep(Duration duration) throws InterruptedException;
  }

  GeminiClient(
      URI server,
      String key,
      List<String> models,
      Duration timeout,
      Duration distance,
      Pause pause) {
    for (String model : models) {
      if (!MODEL.matcher(model).matches()) {
        throw new IllegalArgumentException("Not the name of a model: " + model);
      }
    }
    this.server = server;
    this.models = List.copyOf(models);
    this.key = key;
    this.timeout = timeout;
    this.distance = distance;
    this.pause = pause;
    this.client = HttpClient.newBuilder().connectTimeout(timeout).build();
  }

  /**
   * The client for the key in {@value #KEY_VARIABLE}; empty when there is none. {@value
   * #MODEL_VARIABLE} chooses other models, separated by commas.
   */
  public static Optional<LlmClient> from(Map<String, String> environment) {
    // A secret that is not set reaches a CI job as an empty text.
    String key = environment.getOrDefault(KEY_VARIABLE, "").strip();
    String models = environment.getOrDefault(MODEL_VARIABLE, "").strip();
    return key.isEmpty()
        ? Optional.empty()
        : Optional.of(
            new GeminiClient(
                GOOGLE,
                key,
                models.isEmpty() ? DEFAULT_MODELS : List.of(models.split("\\s*,\\s*")),
                TIMEOUT,
                DISTANCE,
                Thread::sleep));
  }

  @Override
  public synchronized String generate(LlmRequest request) {
    String body = JSON.writeValueAsString(body(request));
    List<String> problems = new ArrayList<>();
    try {
      for (int i = 0; i < models.size(); i++) {
        int next = (current + i) % models.size();
        try {
          String answer = ask(models.get(next), body);
          current = next;
          return answer;
        } catch (LlmException e) {
          if (e.reason() != Reason.UNAVAILABLE) {
            throw e;
          }
          problems.add(models.get(next) + ": " + e.getMessage());
        }
      }
    } catch (InterruptedException e) {
      Thread.currentThread().interrupt();
      throw new LlmException(Reason.UNAVAILABLE, "Interrupted");
    }
    throw new LlmException(Reason.UNAVAILABLE, String.join("; ", problems));
  }

  @Override
  public synchronized String model() {
    return models.get(current);
  }

  private String ask(String model, String body) throws InterruptedException {
    HttpRequest request =
        HttpRequest.newBuilder(server.resolve("/v1beta/models/" + model + ":generateContent"))
            .timeout(timeout)
            .header("Content-Type", "application/json")
            .header("x-goog-api-key", key)
            .POST(HttpRequest.BodyPublishers.ofString(body))
            .build();
    for (int attempt = 1; ; attempt++) {
      String problem;
      Optional<Duration> demanded = Optional.empty();
      try {
        keepDistance();
        HttpResponse<String> response =
            client.send(request, HttpResponse.BodyHandlers.ofString(StandardCharsets.UTF_8));
        JsonNode answer = parse(response.body());
        int status = response.statusCode();
        if (status == 200) {
          return text(answer);
        }
        problem = "Gemini answered " + status + " " + describe(answer);
        if (status == 404) {
          // Models are taken out of service; another one may still be there.
          throw new LlmException(Reason.UNAVAILABLE, problem);
        }
        if (status != 408 && status != 429 && status < 500) {
          throw new LlmException(Reason.REFUSED, problem);
        }
        demanded = demandedWait(response, answer);
      } catch (HttpTimeoutException e) {
        // Asking again would cost as much time again.
        throw new LlmException(
            Reason.UNAVAILABLE, "No answer within " + timeout.toSeconds() + " seconds");
      } catch (IOException e) {
        problem = "Gemini cannot be reached: " + e.getClass().getSimpleName();
      }
      Duration next = demanded.orElse(FIRST_WAIT);
      if (attempt == MAX_ATTEMPTS || next.compareTo(MAX_WAIT) > 0) {
        throw new LlmException(Reason.UNAVAILABLE, problem);
      }
      pause.sleep(next);
    }
  }

  private void keepDistance() throws InterruptedException {
    Duration passed = Duration.ofNanos(System.nanoTime() - lastRequest);
    if (asked && passed.compareTo(distance) < 0) {
      pause.sleep(distance.minus(passed));
    }
    asked = true;
    lastRequest = System.nanoTime();
  }

  private static ObjectNode body(LlmRequest request) {
    ObjectNode body = JsonNodeFactory.instance.objectNode();
    body.putObject("systemInstruction")
        .putArray("parts")
        .addObject()
        .put("text", request.instructions());
    ObjectNode content = body.putArray("contents").addObject().put("role", "user");
    content.putArray("parts").addObject().put("text", request.input());
    if (request.schema() != null) {
      body.putObject("generationConfig")
          .put("responseMimeType", "application/json")
          .set("responseJsonSchema", request.schema());
    }
    return body;
  }

  /** The text of a complete answer, without the thoughts of the model. */
  private static String text(JsonNode answer) {
    String blocked = answer.path("promptFeedback").path("blockReason").asString("");
    JsonNode candidate = answer.path("candidates").path(0);
    String finished = candidate.path("finishReason").asString("");
    if (!blocked.isEmpty() || !"STOP".equals(finished)) {
      throw new LlmException(
          Reason.NO_ANSWER,
          "Gemini gave no complete answer: " + (blocked.isEmpty() ? finished : blocked));
    }
    StringBuilder text = new StringBuilder();
    for (JsonNode part : candidate.path("content").path("parts")) {
      if (!part.path("thought").asBoolean(false)) {
        text.append(part.path("text").asString(""));
      }
    }
    if (text.toString().isBlank()) {
      throw new LlmException(Reason.NO_ANSWER, "Gemini gave an empty answer");
    }
    return text.toString();
  }

  private String describe(JsonNode answer) {
    JsonNode error = answer.path("error");
    String text = error.path("status").asString("") + " " + error.path("message").asString("");
    String safe = text.replace(key, "***").replaceAll("\\s+", " ").strip();
    return safe.length() > 300 ? safe.substring(0, 300) + "…" : safe;
  }

  /** The wait that the service asks for, in the header or in the details of the error. */
  private static Optional<Duration> demandedWait(HttpResponse<String> response, JsonNode answer) {
    String wait = response.headers().firstValue("Retry-After").orElse("");
    for (JsonNode detail : answer.path("error").path("details")) {
      wait = detail.path("retryDelay").asString(wait);
    }
    Matcher seconds = SECONDS.matcher(wait);
    return seconds.matches()
        ? Optional.of(Duration.ofSeconds(Long.parseLong(seconds.group(1)) + 1))
        : Optional.empty();
  }

  private static JsonNode parse(String body) {
    try {
      return JSON.readTree(body);
    } catch (JacksonException e) {
      return JsonNodeFactory.instance.missingNode();
    }
  }
}
