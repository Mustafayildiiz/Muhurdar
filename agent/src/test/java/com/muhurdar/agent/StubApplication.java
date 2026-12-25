package com.muhurdar.agent;

import com.sun.net.httpserver.HttpExchange;
import com.sun.net.httpserver.HttpServer;
import java.io.IOException;
import java.net.InetAddress;
import java.net.InetSocketAddress;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.Base64;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/** Stands in for the application: fixed answers, and a list of the requests that arrived. */
final class StubApplication implements AutoCloseable {

  private static final String TEST_DATA_PATHS = "/api/users?size=100 /api/systems";

  private final HttpServer server;
  private final Map<String, Answer> answers = new HashMap<>();
  private final List<String> requests = new ArrayList<>();

  private record Answer(int status, String body) {}

  StubApplication() throws IOException {
    server = HttpServer.create(new InetSocketAddress(InetAddress.getLoopbackAddress(), 0), 0);
    server.createContext("/", this::handle);
    server.start();
    answer("POST /api/test/reset", 204, "");
    answer("GET /api/changes?size=1", 200, "{\"totalElements\": 0}");
    answer("GET /api/users?size=100", 200, "{\"content\": [{\"id\": 5, \"username\": \"emp1\"}]}");
    answer(
        "GET /api/systems",
        200,
        "[{\"id\": 7, \"name\": \"CRM\", \"permissions\": [{\"id\": 9, \"code\": \"CRM.VIEW\"}]}]");
  }

  void answer(String request, int status, String body) {
    answers.put(request, new Answer(status, body));
  }

  String url() {
    return "http://localhost:" + server.getAddress().getPort();
  }

  /** What arrived, as {@code emp1 POST /api/changes {"title":"x"}}; lookups of ids are left out. */
  List<String> requests() {
    return requests.stream()
        .filter(request -> !TEST_DATA_PATHS.contains(request.split(" ")[2]))
        .toList();
  }

  private synchronized void handle(HttpExchange exchange) throws IOException {
    String request = exchange.getRequestMethod() + " " + exchange.getRequestURI();
    String body = new String(exchange.getRequestBody().readAllBytes(), StandardCharsets.UTF_8);
    requests.add((actor(exchange) + " " + request + " " + body).trim());
    Answer answer = answers.getOrDefault(request, new Answer(404, "{\"code\": \"NOT_FOUND\"}"));
    byte[] bytes = answer.body().getBytes(StandardCharsets.UTF_8);
    exchange.sendResponseHeaders(answer.status(), bytes.length == 0 ? -1 : bytes.length);
    exchange.getResponseBody().write(bytes);
    exchange.close();
  }

  private static String actor(HttpExchange exchange) {
    String header = exchange.getRequestHeaders().getFirst("Authorization");
    if (header == null) {
      return "anonymous";
    }
    byte[] credentials = Base64.getDecoder().decode(header.substring("Basic ".length()));
    return new String(credentials, StandardCharsets.UTF_8).split(":")[0];
  }

  @Override
  public void close() {
    server.stop(0);
  }
}
