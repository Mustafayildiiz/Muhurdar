package com.muhurdar.core.preference;

import com.muhurdar.model.Theme;
import jakarta.servlet.http.Cookie;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import java.util.Arrays;
import java.util.Locale;
import java.util.Optional;
import java.util.Set;

/** Reads and writes the language and theme cookies; unknown values count as a missing cookie. */
public final class PreferenceCookies {

  public static final String LOCALE_COOKIE_NAME = "muhurdar_locale";
  public static final String THEME_COOKIE_NAME = "muhurdar_theme";

  private static final Set<String> LANGUAGES = Set.of("tr", "en");
  private static final int MAX_AGE_SECONDS = 31_536_000;

  private PreferenceCookies() {}

  public static Optional<Locale> readLocale(HttpServletRequest request) {
    return read(request, LOCALE_COOKIE_NAME).filter(LANGUAGES::contains).map(Locale::of);
  }

  public static Optional<Theme> readTheme(HttpServletRequest request) {
    return read(request, THEME_COOKIE_NAME)
        .flatMap(
            value ->
                Arrays.stream(Theme.values())
                    .filter(theme -> cookieValue(theme).equals(value))
                    .findFirst());
  }

  public static void writeLocale(
      HttpServletRequest request, HttpServletResponse response, String language) {
    write(request, response, LOCALE_COOKIE_NAME, language, MAX_AGE_SECONDS);
  }

  public static void writeTheme(
      HttpServletRequest request, HttpServletResponse response, Theme theme) {
    write(request, response, THEME_COOKIE_NAME, cookieValue(theme), MAX_AGE_SECONDS);
  }

  public static void clearLocale(HttpServletRequest request, HttpServletResponse response) {
    write(request, response, LOCALE_COOKIE_NAME, "", 0);
  }

  private static String cookieValue(Theme theme) {
    return theme.name().toLowerCase(Locale.ROOT);
  }

  private static Optional<String> read(HttpServletRequest request, String name) {
    Cookie[] cookies = request.getCookies();
    if (cookies == null) {
      return Optional.empty();
    }
    return Arrays.stream(cookies)
        .filter(cookie -> name.equals(cookie.getName()))
        .map(Cookie::getValue)
        .findFirst();
  }

  private static void write(
      HttpServletRequest request,
      HttpServletResponse response,
      String name,
      String value,
      int maxAge) {
    Cookie cookie = new Cookie(name, value);
    cookie.setPath("/");
    cookie.setHttpOnly(true);
    cookie.setSecure(request.isSecure());
    cookie.setAttribute("SameSite", "Lax");
    cookie.setMaxAge(maxAge);
    response.addCookie(cookie);
  }
}
