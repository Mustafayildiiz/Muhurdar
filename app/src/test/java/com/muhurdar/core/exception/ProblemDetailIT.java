package com.muhurdar.core.exception;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.muhurdar.support.HttpTestClient;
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
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;

@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT)
@ActiveProfiles("test")
@Testcontainers
class ProblemDetailIT {

  @Container @ServiceConnection
  static final PostgreSQLContainer POSTGRES = new PostgreSQLContainer("postgres:17-alpine");

  private static final JsonMapper JSON = JsonMapper.builder().build();

  @LocalServerPort private int port;

  @Test
  void businessExceptionReturnsProblemDetailInTurkishByDefault() throws Exception {
    HttpResponse<String> response = send("GET", "/api/test-support/business-error", null, null);
    JsonNode body = JSON.readTree(response.body());

    assertEquals(403, response.statusCode());
    assertTrue(response.headers().firstValue("Content-Type").orElse("").contains("problem+json"));
    assertEquals("\"about:blank\"", body.path("type").toString());
    assertEquals("\"Self approval forbidden\"", body.path("title").toString());
    assertEquals(403, body.path("status").intValue());
    assertEquals("\"SELF_APPROVAL_FORBIDDEN\"", body.path("code").toString());
    assertEquals("\"/api/test-support/business-error\"", body.path("instance").toString());
    assertEquals(0, body.path("errors").size());
    assertTrue(body.path("detail").toString().contains("onaylayamazs"));
  }

  @Test
  void acceptLanguageEnglishReturnsEnglishDetail() throws Exception {
    HttpResponse<String> response = send("GET", "/api/test-support/business-error", null, "en");
    JsonNode body = JSON.readTree(response.body());

    assertEquals(403, response.statusCode());
    assertEquals("\"You cannot approve your own record.\"", body.path("detail").toString());
  }

  @Test
  void validationFailureListsFieldErrors() throws Exception {
    HttpResponse<String> response =
        send("POST", "/api/test-support/validate", "{\"title\":\"\"}", "en");
    JsonNode body = JSON.readTree(response.body());

    assertEquals(400, response.statusCode());
    assertEquals("\"VALIDATION_FAILED\"", body.path("code").toString());
    assertEquals(1, body.path("errors").size());
    assertEquals("\"title\"", body.path("errors").get(0).path("field").toString());
    assertEquals("\"NOT_BLANK\"", body.path("errors").get(0).path("code").toString());
  }

  @Test
  void unexpectedExceptionReturnsInternalErrorWithoutLeakingDetails() throws Exception {
    HttpResponse<String> response = send("GET", "/api/test-support/unexpected", null, "en");
    JsonNode body = JSON.readTree(response.body());

    assertEquals(500, response.statusCode());
    assertEquals("\"INTERNAL_ERROR\"", body.path("code").toString());
    assertFalse(response.body().contains("secret-stack-info"));
  }

  private HttpResponse<String> send(String method, String path, String json, String language)
      throws IOException, InterruptedException {
    HttpRequest.Builder builder =
        HttpRequest.newBuilder()
            .uri(URI.create("http://localhost:" + port + path))
            .header("Authorization", HttpTestClient.basic("emp1", HttpTestClient.SEED_PASSWORD));
    if (json == null) {
      builder.method(method, HttpRequest.BodyPublishers.noBody());
    } else {
      builder.method(method, HttpRequest.BodyPublishers.ofString(json));
      builder.header("Content-Type", "application/json");
    }
    if (language != null) {
      builder.header("Accept-Language", language);
    }
    return HttpClient.newHttpClient().send(builder.build(), HttpResponse.BodyHandlers.ofString());
  }
}
