package com.muhurdar.web;

import static org.junit.jupiter.api.Assertions.assertEquals;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.mock.web.MockHttpServletRequest;

/** Return address after a language or theme switch; the switches are covered by PreferenceIT. */
class PreferenceControllerTest {

  @ParameterizedTest
  @CsvSource({
    "https://app.test/login?error=account_locked, /login?error=account_locked",
    "https://APP.test:443/changes?q=a%20b&page=2, /changes?q=a%20b&page=2",
    "https://app.test/changes/1#audit, /changes/1",
    "https://app.test/, /"
  })
  void returnsToPageOfThisSite(String referer, String expected) {
    assertEquals(expected, target(request(referer)));
  }

  @ParameterizedTest
  @ValueSource(
      strings = {
        "",
        "https://evil.test/login",
        "https://app.test.evil.test/login",
        "https://app.test@evil.test/login",
        "https://app.test:8443/login",
        "http://app.test/login",
        "https://app.test//evil.test/login",
        "https://app.test/\\evil.test",
        "https://app.test",
        "//evil.test/login",
        "//app.test/login",
        "/login",
        "javascript:alert(1)",
        "https://app.test/%zz",
        "not a url",
        "https://app.test/preferences/theme",
        "https://app.test/%70references/theme"
      })
  void returnsHomeForAnythingElse(String referer) {
    assertEquals("/", target(request(referer)));
  }

  @Test
  void returnsHomeWithoutReferer() {
    MockHttpServletRequest request = request("");
    request.removeHeader("Referer");

    assertEquals("/", target(request));
  }

  @Test
  void contextPathIsKeptExactlyOnce() {
    MockHttpServletRequest request = request("https://app.test/muhurdar/login");
    request.setContextPath("/muhurdar");
    assertEquals("/muhurdar/login", target(request));

    MockHttpServletRequest otherApplication = request("https://app.test/other/login");
    otherApplication.setContextPath("/muhurdar");
    assertEquals("/muhurdar/", target(otherApplication));
  }

  private static String target(MockHttpServletRequest request) {
    return PreferenceController.returnTarget(request).toString();
  }

  private static MockHttpServletRequest request(String referer) {
    MockHttpServletRequest request = new MockHttpServletRequest("POST", "/preferences/theme");
    request.setScheme("https");
    request.setServerName("app.test");
    request.setServerPort(443);
    request.addHeader("Referer", referer);
    return request;
  }
}
