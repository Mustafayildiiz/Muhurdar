package com.muhurdar.core.preference;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.muhurdar.model.Theme;
import jakarta.servlet.http.Cookie;
import java.util.Locale;
import java.util.Optional;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.EnumSource;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.mock.web.MockHttpServletResponse;

class PreferenceCookiesTest {

  private final MockHttpServletRequest request = new MockHttpServletRequest();
  private final MockHttpServletResponse response = new MockHttpServletResponse();

  @ParameterizedTest
  @EnumSource(Theme.class)
  void writtenThemeCanBeReadBack(Theme theme) {
    PreferenceCookies.writeTheme(request, response, theme);

    Cookie cookie = response.getCookie("muhurdar_theme");
    assertEquals(theme.name().toLowerCase(Locale.ROOT), cookie.getValue());
    request.setCookies(cookie);
    assertEquals(Optional.of(theme), PreferenceCookies.readTheme(request));
  }

  @ParameterizedTest
  @ValueSource(booleans = {true, false})
  void cookiesAreSecureOnlyOnSecureRequests(boolean secure) {
    request.setSecure(secure);
    PreferenceCookies.writeLocale(request, response, "en");
    PreferenceCookies.writeTheme(request, response, Theme.DARK);

    for (Cookie cookie : response.getCookies()) {
      assertEquals(secure, cookie.getSecure());
      assertTrue(cookie.isHttpOnly());
      assertEquals("Lax", cookie.getAttribute("SameSite"));
      assertEquals("/", cookie.getPath());
      assertEquals(31_536_000, cookie.getMaxAge());
    }
    assertEquals(2, response.getCookies().length);
  }

  @Test
  void missingOrUnknownCookiesAreEmpty() {
    assertEquals(Optional.empty(), PreferenceCookies.readLocale(request));
    assertEquals(Optional.empty(), PreferenceCookies.readTheme(request));

    request.setCookies(new Cookie("muhurdar_locale", "de"), new Cookie("muhurdar_theme", "blue"));

    assertEquals(Optional.empty(), PreferenceCookies.readLocale(request));
    assertEquals(Optional.empty(), PreferenceCookies.readTheme(request));
  }
}
