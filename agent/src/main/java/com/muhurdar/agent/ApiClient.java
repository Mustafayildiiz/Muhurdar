package com.muhurdar.agent;

import java.io.IOException;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.util.Base64;
import java.util.HashMap;
import java.util.Map;
import java.util.Set;
import tools.jackson.core.JacksonException;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;
import tools.jackson.databind.node.JsonNodeFactory;

/** Sends requests as test users to an application on this computer. */
final class ApiClient {

  private static final JsonMapper JSON = JsonMapper.builder().build();
  private static final Duration TIMEOUT = Duration.ofSeconds(30);
  private static final Set<String> THIS_COMPUTER = Set.of("localhost", "127.0.0.1", "[::1]");

  private final HttpClient client =
      HttpClient.newBuilder()
          .connectTimeout(TIMEOUT)
          .followRedirects(HttpClient.Redirect.NEVER)
          .build();
  private final URI baseUrl;
  private final String password;

  /**
   * @param baseUrl must be on this computer: the agent never runs against the live demo
   */
  ApiClient(String baseUrl, String password) {
    this.baseUrl = URI.create(baseUrl);
    if (!THIS_COMPUTER.contains(this.baseUrl.getHost())) {
      throw new IllegalArgumentException("The agent only tests this computer, not " + baseUrl);
    }
    this.password = password;
  }

  /**
   * @param body a missing node when there is none
   */
  record Answer(int status, JsonNode body) {

    boolean isSuccess() {
      return status >= 200 && status < 300;
    }

    /** The error code, null for other answers. */
    String code() {
      JsonNode code = body.get("code");
      return isSuccess() || code == null ? null : code.asString();
    }
  }

  Answer send(String actor, String method, String path, JsonNode body) {
    String credentials = actor + ":" + password;
    HttpRequest.Builder request =
        HttpRequest.newBuilder(baseUrl.resolve(path))
            .timeout(TIMEOUT)
            .header("Accept", "application/json")
            .header(
                "Authorization",
                "Basic "
                    + Base64.getEncoder()
                        .encodeToString(credentials.getBytes(StandardCharsets.UTF_8)));
    if (body == null) {
      request.method(method, HttpRequest.BodyPublishers.noBody());
    } else {
      request
          .header("Content-Type", "application/json")
          .method(method, HttpRequest.BodyPublishers.ofString(JSON.writeValueAsString(body)));
    }
    return send(request.build());
  }

  /**
   * Puts the database back to the test data and makes sure that no record of an earlier scenario is
   * left.
   *
   * @return the ids of the test data by names such as {@code user.emp1}
   */
  Map<String, JsonNode> reset() {
    Answer reset =
        send(
            HttpRequest.newBuilder(baseUrl.resolve("/api/test/reset"))
                .timeout(TIMEOUT)
                .POST(HttpRequest.BodyPublishers.noBody())
                .build());
    if (reset.status() != 204) {
      throw new IllegalStateException(
          "Reset answered "
              + reset.status()
              + "; does the application run with the profile test or faultlab?");
    }
    int records = read("auditor1", "/api/changes?size=1").path("totalElements").asInt(-1);
    if (records != 0) {
      throw new IllegalStateException("Records after the reset: " + records);
    }
    Map<String, JsonNode> ids = new HashMap<>();
    for (JsonNode user : read("admin1", "/api/users?size=100").path("content")) {
      ids.put("user." + user.path("username").asString(), user.get("id"));
    }
    for (JsonNode system : read("admin1", "/api/systems")) {
      ids.put("system." + system.path("name").asString(), system.get("id"));
      for (JsonNode permission : system.path("permissions")) {
        ids.put("permission." + permission.path("code").asString(), permission.get("id"));
      }
    }
    return ids;
  }

  /** The OpenAPI definition of the application. */
  JsonNode openApi() {
    return read("admin1", "/v3/api-docs");
  }

  private JsonNode read(String actor, String path) {
    Answer answer = send(actor, "GET", path, null);
    if (answer.status() != 200) {
      throw new IllegalStateException(path + " answered " + answer.status());
    }
    return answer.body();
  }

  private Answer send(HttpRequest request) {
    try {
      HttpResponse<String> response =
          client.send(request, HttpResponse.BodyHandlers.ofString(StandardCharsets.UTF_8));
      return new Answer(response.statusCode(), parse(response.body()));
    } catch (IOException e) {
      throw new IllegalStateException("The application does not answer at " + baseUrl, e);
    } catch (InterruptedException e) {
      Thread.currentThread().interrupt();
      throw new IllegalStateException(e);
    }
  }

  private static JsonNode parse(String body) {
    if (body.isBlank()) {
      return JsonNodeFactory.instance.missingNode();
    }
    try {
      return JSON.readTree(body);
    } catch (JacksonException e) {
      return JsonNodeFactory.instance.stringNode(body);
    }
  }
}
