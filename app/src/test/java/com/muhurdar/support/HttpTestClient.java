package com.muhurdar.support;

import java.io.IOException;
import java.net.CookieManager;
import java.net.URI;
import java.net.URLEncoder;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.charset.StandardCharsets;
import java.util.Base64;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/** Talks to the running application like a browser (cookies, no redirects) or an API client. */
public class HttpTestClient {

  public static final String SEED_PASSWORD = "Muhurdar123";

  private static final Pattern CSRF = Pattern.compile("name=\"_csrf\"[^>]*value=\"([^\"]+)\"");

  private final HttpClient client =
      HttpClient.newBuilder()
          .cookieHandler(new CookieManager())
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

  /** Sends a request without a body; {@code username} may be null for an anonymous call. */
  public HttpResponse<String> api(String method, String path, String username, String password)
      throws IOException, InterruptedException {
    HttpRequest.Builder builder = request(path);
    if (username != null) {
      builder.header("Authorization", basic(username, password));
    }
    return send(builder.method(method, HttpRequest.BodyPublishers.noBody()));
  }

  public HttpResponse<String> get(String path) throws IOException, InterruptedException {
    return send(request(path).header("Accept", "text/html").GET());
  }

  public HttpResponse<String> postForm(String path, String form)
      throws IOException, InterruptedException {
    return send(
        request(path)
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
