package com.muhurdar.web;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import com.muhurdar.core.preference.CurrentUserPreferences;
import com.muhurdar.dto.UserPreferences;
import com.muhurdar.model.Theme;
import jakarta.servlet.http.Cookie;
import java.util.Optional;
import org.junit.jupiter.api.Test;
import org.springframework.mock.web.MockHttpServletRequest;

class ThemeResolverTest {

  private final CurrentUserPreferences preferences = mock(CurrentUserPreferences.class);
  private final ThemeResolver themeResolver = new ThemeResolver(preferences);

  @Test
  void profileWinsOverCookie() {
    signIn(new UserPreferences("tr", Theme.LIGHT, false));

    assertEquals(Theme.LIGHT, themeResolver.resolve(requestWithCookie("dark")));
  }

  @Test
  void demoAccountUsesOnlyTheCookie() {
    signIn(new UserPreferences("tr", Theme.LIGHT, true));

    assertEquals(Theme.DARK, themeResolver.resolve(requestWithCookie("dark")));
    assertEquals(Theme.SYSTEM, themeResolver.resolve(new MockHttpServletRequest()));
  }

  @Test
  void anonymousVisitorUsesCookieAndFallsBackToSystem() {
    when(preferences.find(any())).thenReturn(Optional.empty());

    assertEquals(Theme.LIGHT, themeResolver.resolve(requestWithCookie("light")));
    assertEquals(Theme.SYSTEM, themeResolver.resolve(requestWithCookie("<script>")));
    assertEquals(Theme.SYSTEM, themeResolver.resolve(new MockHttpServletRequest()));
  }

  private void signIn(UserPreferences profile) {
    when(preferences.find(any())).thenReturn(Optional.of(profile));
  }

  private static MockHttpServletRequest requestWithCookie(String value) {
    MockHttpServletRequest request = new MockHttpServletRequest();
    request.setCookies(new Cookie("muhurdar_theme", value));
    return request;
  }
}
