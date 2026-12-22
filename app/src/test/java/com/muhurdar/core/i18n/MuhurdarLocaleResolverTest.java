package com.muhurdar.core.i18n;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;

import jakarta.servlet.http.Cookie;
import java.util.Locale;
import java.util.Optional;
import org.junit.jupiter.api.Test;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.mock.web.MockHttpServletResponse;

class MuhurdarLocaleResolverTest {

  private static final Locale TR = Locale.of("tr");
  private static final Locale EN = Locale.of("en");

  private static MuhurdarLocaleResolver resolver(Locale profileLocale) {
    return new MuhurdarLocaleResolver(() -> Optional.ofNullable(profileLocale));
  }

  @Test
  void profileLocaleWinsOverCookieAndHeader() {
    MockHttpServletRequest request = new MockHttpServletRequest();
    request.setCookies(new Cookie(MuhurdarLocaleResolver.LOCALE_COOKIE_NAME, "tr"));
    request.addHeader("Accept-Language", "tr");

    assertEquals(EN, resolver(EN).resolveLocale(request));
  }

  @Test
  void cookieWinsOverAcceptLanguageWhenNoProfileLocale() {
    MockHttpServletRequest request = new MockHttpServletRequest();
    request.setCookies(new Cookie(MuhurdarLocaleResolver.LOCALE_COOKIE_NAME, "en"));
    request.addHeader("Accept-Language", "tr");

    assertEquals(EN, resolver(null).resolveLocale(request));
  }

  @Test
  void acceptLanguageIsUsedWhenNoProfileAndNoCookie() {
    MockHttpServletRequest request = new MockHttpServletRequest();
    request.addHeader("Accept-Language", "en-US,en;q=0.9");

    assertEquals(EN, resolver(null).resolveLocale(request));
  }

  @Test
  void firstSupportedAcceptLanguageIsPicked() {
    MockHttpServletRequest request = new MockHttpServletRequest();
    request.addHeader("Accept-Language", "fr, en;q=0.5");

    assertEquals(EN, resolver(null).resolveLocale(request));
  }

  @Test
  void fallsBackToTurkishWithoutAnyPreference() {
    assertEquals(TR, resolver(null).resolveLocale(new MockHttpServletRequest()));
  }

  @Test
  void unsupportedLanguagesFallBackToTurkish() {
    MockHttpServletRequest request = new MockHttpServletRequest();
    request.setCookies(new Cookie(MuhurdarLocaleResolver.LOCALE_COOKIE_NAME, "de"));
    request.addHeader("Accept-Language", "de, fr");

    assertEquals(TR, resolver(Locale.GERMAN).resolveLocale(request));
  }

  @Test
  void setLocaleWritesSupportedLocaleCookie() {
    MockHttpServletResponse response = new MockHttpServletResponse();

    resolver(null).setLocale(new MockHttpServletRequest(), response, EN);

    Cookie cookie = response.getCookie(MuhurdarLocaleResolver.LOCALE_COOKIE_NAME);
    assertNotNull(cookie);
    assertEquals("en", cookie.getValue());
    assertEquals("/", cookie.getPath());
  }

  @Test
  void setLocaleWithNullClearsCookie() {
    MockHttpServletResponse response = new MockHttpServletResponse();

    resolver(null).setLocale(new MockHttpServletRequest(), response, null);

    Cookie cookie = response.getCookie(MuhurdarLocaleResolver.LOCALE_COOKIE_NAME);
    assertNotNull(cookie);
    assertEquals(0, cookie.getMaxAge());
  }
}
