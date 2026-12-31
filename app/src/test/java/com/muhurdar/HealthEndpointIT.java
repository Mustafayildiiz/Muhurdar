package com.muhurdar;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.io.IOException;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import org.junit.jupiter.api.Test;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.web.server.LocalServerPort;
import org.springframework.boot.testcontainers.service.connection.ServiceConnection;
import org.springframework.test.context.ActiveProfiles;
import org.testcontainers.junit.jupiter.Container;
import org.testcontainers.junit.jupiter.Testcontainers;
import org.testcontainers.postgresql.PostgreSQLContainer;

@SpringBootTest(
    webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT,
    properties = "APP_VERSION=0123abc")
@ActiveProfiles("test")
@Testcontainers
class HealthEndpointIT {

  @Container @ServiceConnection
  static final PostgreSQLContainer POSTGRES = new PostgreSQLContainer("postgres:17-alpine");

  @LocalServerPort private int port;

  @Test
  void actuatorHealthReturnsUpWithoutAuthentication() throws IOException, InterruptedException {
    HttpResponse<String> response = get("/actuator/health");

    assertEquals(200, response.statusCode());
    assertTrue(
        response.body().contains("\"UP\""),
        "Expected health response to contain UP, got: " + response.body());
  }

  /** The deployment compares the version; nothing else of the environment may be public. */
  @Test
  void infoShowsOnlyTheVersionWithoutAuthentication() throws IOException, InterruptedException {
    HttpResponse<String> response = get("/actuator/info");

    assertEquals(200, response.statusCode());
    assertEquals("{\"app\":{\"version\":\"0123abc\"}}", response.body());
    assertEquals(302, get("/actuator/env").statusCode());
  }

  private HttpResponse<String> get(String path) throws IOException, InterruptedException {
    try (HttpClient client = HttpClient.newHttpClient()) {
      HttpRequest request =
          HttpRequest.newBuilder().uri(URI.create("http://localhost:" + port + path)).build();
      return client.send(request, HttpResponse.BodyHandlers.ofString());
    }
  }
}
