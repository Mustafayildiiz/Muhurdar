package com.muhurdar.support;

import java.io.IOException;
import java.net.CookieManager;
import java.net.HttpCookie;
import java.net.URI;
import java.net.URLEncoder;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.charset.StandardCharsets;
import java.util.Base64;
import java.util.Optional;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/** Talks to the running application like a browser (cookies, no redirects) or an API client. */
public class HttpTestClient {

  public static final String SEED_PASSWORD = "Muhurdar123";

  private static final Pattern CSRF = Pattern.compile("name=\"_csrf\"[^>]*value=\"([^\"]+)\"");

  private final CookieManager cookies = new CookieManager();
  private final HttpClient client =
      HttpClient.newBuilder()
          .cookieHandler(cookies)
          .followRedirects(HttpClient.Redirect.NEVER)
          .build();
  private final String baseUrl;

  public HttpTestClient(int port) {
    this.baseUrl = "http://localhost:" + port;
  }

  public static String basic(String username, String password) {
    String credentials = username + ":" + password;
    return "Basic "
        + Base64.getEncoder().encodeToString(credentials.getBytes(StandardCharsets.UTF_8));
  }

  /**
   * Sends a request without a body; {@code username} may be null for an anonymous call. Extra
   * headers are name and value pairs.
   */
  public HttpResponse<String> api(
      String method, String path, String username, String password, String... headers)
      throws IOException, InterruptedException {
    return send(
        apiRequest(path, username, password, headers)
            .method(method, HttpRequest.BodyPublishers.noBody()));
  }

  /** Sends a JSON body like {@link #api}. */
  public HttpResponse<String> patchJson(
      String path, String username, String password, String json, String... headers)
      throws IOException, InterruptedException {
    return send(
        apiRequest(path, username, password, headers)
            .header("Content-Type", "application/json")
            .method("PATCH", HttpRequest.BodyPublishers.ofString(json)));
  }

  public HttpResponse<String> putJson(String path, String username, String password, String json)
      throws IOException, InterruptedException {
    return send(
        apiRequest(path, username, password)
            .header("Content-Type", "application/json")
            .PUT(HttpRequest.BodyPublishers.ofString(json)));
  }

  public HttpResponse<String> postJson(String path, String username, String password, String json)
      throws IOException, InterruptedException {
    return post(path, username, password, "application/json", json);
  }

  /** Sends a body of any type. */
  public HttpResponse<String> post(
      String path, String username, String password, String contentType, String body)
      throws IOException, InterruptedException {
    return send(
        apiRequest(path, username, password)
            .header("Content-Type", contentType)
            .POST(HttpRequest.BodyPublishers.ofString(body)));
  }

  public HttpResponse<String> get(String path) throws IOException, InterruptedException {
    return send(request(path).header("Accept", "text/html").GET());
  }

  /** Extra headers are name and value pairs, for example a Referer. */
  public HttpResponse<String> postForm(String path, String form, String... headers)
      throws IOException, InterruptedException {
    return send(
        withHeaders(request(path), headers)
            .header("Accept", "text/html")
            .header("Content-Type", "application/x-www-form-urlencoded")
            .POST(HttpRequest.BodyPublishers.ofString(form)));
  }

  /** Reads a fresh CSRF token from the login page of the current session. */
  public String csrfToken() throws IOException, InterruptedException {
    Matcher matcher = CSRF.matcher(get("/login").body());
    if (!matcher.find()) {
      throw new IllegalStateException("Login page contains no CSRF token");
    }
    return encode(matcher.group(1));
  }

  public HttpResponse<String> login(String username, String password)
      throws IOException, InterruptedException {
    return postForm(
        "/login",
        "username=" + encode(username) + "&password=" + encode(password) + "&_csrf=" + csrfToken());
  }

  /** Value of a cookie currently kept by this client. */
  public Optional<String> cookie(String name) {
    return cookies.getCookieStore().getCookies().stream()
        .filter(cookie -> cookie.getName().equals(name))
        .map(HttpCookie::getValue)
        .findFirst();
  }

  private HttpRequest.Builder apiRequest(
      String path, String username, String password, String... headers) {
    HttpRequest.Builder builder = withHeaders(request(path), headers);
    return username == null ? builder : builder.header("Authorization", basic(username, password));
  }

  private static HttpRequest.Builder withHeaders(HttpRequest.Builder builder, String... headers) {
    return headers.length == 0 ? builder : builder.headers(headers);
  }

  private HttpRequest.Builder request(String path) {
    return HttpRequest.newBuilder().uri(URI.create(baseUrl + path));
  }

  private HttpResponse<String> send(HttpRequest.Builder builder)
      throws IOException, InterruptedException {
    return client.send(builder.build(), HttpResponse.BodyHandlers.ofString());
  }

  private static String encode(String value) {
    return URLEncoder.encode(value, StandardCharsets.UTF_8);
  }
}
