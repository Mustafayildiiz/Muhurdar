package com.muhurdar.e2e.support;

import java.io.IOException;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.charset.StandardCharsets;
import java.util.Base64;
import java.util.stream.StreamSupport;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;

/** Resets the data and looks up the ids that the forms use as values. */
public final class TestApi {

  private static final JsonMapper JSON = JsonMapper.builder().build();

  private final HttpClient client = HttpClient.newHttpClient();
  private final String baseUrl;

  public TestApi(String baseUrl) {
    this.baseUrl = baseUrl;
  }

  public void reset() {
    HttpResponse<String> response =
        send(
            HttpRequest.newBuilder(URI.create(baseUrl + "/api/test/reset"))
                .POST(HttpRequest.BodyPublishers.noBody()));
    if (response.statusCode() != 204) {
      throw new IllegalStateException(
          "Reset answered " + response.statusCode() + "; does the app run with the profile test?");
    }
  }

  public String systemId(String name) {
    return StreamSupport.stream(systems().spliterator(), false)
        .filter(system -> system.get("name").asString().equals(name))
        .map(system -> system.get("id").asString())
        .findFirst()
        .orElseThrow();
  }

  public String permissionId(String code) {
    return StreamSupport.stream(systems().spliterator(), false)
        .flatMap(system -> StreamSupport.stream(system.get("permissions").spliterator(), false))
        .filter(permission -> permission.get("code").asString().equals(code))
        .map(permission -> permission.get("id").asString())
        .findFirst()
        .orElseThrow();
  }

  public String userId(String username) {
    return get("/api/users/me", username).get("id").asString();
  }

  private JsonNode systems() {
    return get("/api/systems", "emp1");
  }

  private JsonNode get(String path, String username) {
    String credentials = username + ":" + Settings.PASSWORD;
    HttpResponse<String> response =
        send(
            HttpRequest.newBuilder(URI.create(baseUrl + path))
                .header(
                    "Authorization",
                    "Basic "
                        + Base64.getEncoder()
                            .encodeToString(credentials.getBytes(StandardCharsets.UTF_8))));
    if (response.statusCode() != 200) {
      throw new IllegalStateException(path + " answered " + response.statusCode());
    }
    return JSON.readTree(response.body());
  }

  private HttpResponse<String> send(HttpRequest.Builder request) {
    try {
      return client.send(request.build(), HttpResponse.BodyHandlers.ofString());
    } catch (IOException e) {
      throw new IllegalStateException("The application does not answer at " + baseUrl, e);
    } catch (InterruptedException e) {
      Thread.currentThread().interrupt();
      throw new IllegalStateException(e);
    }
  }
}
