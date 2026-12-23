package com.muhurdar.core.i18n;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import com.muhurdar.core.preference.CurrentUserPreferences;
import com.muhurdar.core.security.CurrentActorProvider;
import com.muhurdar.model.User;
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
    return resolver(profileLocale, false);
  }

  private static MuhurdarLocaleResolver resolver(Locale profileLocale, boolean demo) {
    CurrentActorProvider actorProvider = mock(CurrentActorProvider.class);
    if (profileLocale != null) {
      User user = new User();
      user.setLocale(profileLocale.getLanguage());
      user.setDemo(demo);
      when(actorProvider.currentUser()).thenReturn(Optional.of(user));
    }
    return new MuhurdarLocaleResolver(
        new UserLocaleProvider(new CurrentUserPreferences(actorProvider)));
  }

  private static MockHttpServletRequest apiRequest() {
    return new MockHttpServletRequest("GET", "/api/users/me");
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
  void cookieWinsOverProfileOfDemoAccount() {
    MockHttpServletRequest request = new MockHttpServletRequest();
    assertEquals(TR, resolver(EN, true).resolveLocale(request));

    request.setCookies(new Cookie(MuhurdarLocaleResolver.LOCALE_COOKIE_NAME, "en"));
    assertEquals(EN, resolver(TR, true).resolveLocale(request));
  }

  @Test
  void apiPrefersAcceptLanguageOverProfile() {
    MockHttpServletRequest request = apiRequest();
    request.addHeader("Accept-Language", "de, tr;q=0.5");

    assertEquals(TR, resolver(EN).resolveLocale(request));
  }

  @Test
  void apiFallsBackToProfileAlsoForDemoAccountsAndIgnoresTheCookie() {
    MockHttpServletRequest request = apiRequest();
    request.setCookies(new Cookie(MuhurdarLocaleResolver.LOCALE_COOKIE_NAME, "tr"));

    assertEquals(EN, resolver(EN).resolveLocale(request));
    assertEquals(EN, resolver(EN, true).resolveLocale(request));

    MockHttpServletRequest unsupported = apiRequest();
    unsupported.addHeader("Accept-Language", "de");
    assertEquals(EN, resolver(EN).resolveLocale(unsupported));
  }

  @Test
  void apiFallsBackToTurkishForAnonymousRequests() {
    MockHttpServletRequest request = apiRequest();
    request.setCookies(new Cookie(MuhurdarLocaleResolver.LOCALE_COOKIE_NAME, "en"));

    assertEquals(TR, resolver(null).resolveLocale(request));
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
