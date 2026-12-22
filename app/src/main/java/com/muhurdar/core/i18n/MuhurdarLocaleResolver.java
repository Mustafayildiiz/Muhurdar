package com.muhurdar.core.i18n;

import jakarta.servlet.http.Cookie;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import java.util.Collections;
import java.util.Locale;
import java.util.Optional;
import org.springframework.util.StringUtils;
import org.springframework.web.servlet.LocaleResolver;

/**
 * Resolves the request locale in this order: user profile, locale cookie, Accept-Language header,
 * Turkish. Only Turkish and English are supported.
 */
public class MuhurdarLocaleResolver implements LocaleResolver {

  public static final Locale LOCALE_TR = Locale.of("tr");
  public static final Locale LOCALE_EN = Locale.of("en");
  public static final String LOCALE_COOKIE_NAME = "muhurdar_locale";

  private static final int COOKIE_MAX_AGE_SECONDS = 31_536_000;

  private final UserLocaleProvider userLocaleProvider;

  public MuhurdarLocaleResolver(UserLocaleProvider userLocaleProvider) {
    this.userLocaleProvider = userLocaleProvider;
  }

  @Override
  public Locale resolveLocale(HttpServletRequest request) {
    Optional<Locale> fromProfile =
        userLocaleProvider.resolveCurrentUserLocale().flatMap(MuhurdarLocaleResolver::supported);
    if (fromProfile.isPresent()) {
      return fromProfile.get();
    }

    Optional<Locale> fromCookie = fromCookie(request);
    if (fromCookie.isPresent()) {
      return fromCookie.get();
    }

    Optional<Locale> fromHeader = fromAcceptLanguage(request);
    return fromHeader.orElse(LOCALE_TR);
  }

  @Override
  public void setLocale(HttpServletRequest request, HttpServletResponse response, Locale locale) {
    if (response == null) {
      return;
    }
    Optional<Locale> supportedLocale =
        Optional.ofNullable(locale).flatMap(MuhurdarLocaleResolver::supported);
    Cookie cookie =
        new Cookie(LOCALE_COOKIE_NAME, supportedLocale.map(Locale::getLanguage).orElse(""));
    cookie.setPath("/");
    cookie.setHttpOnly(true);
    cookie.setAttribute("SameSite", "Lax");
    cookie.setMaxAge(supportedLocale.isPresent() ? COOKIE_MAX_AGE_SECONDS : 0);
    response.addCookie(cookie);
  }

  private static Optional<Locale> fromCookie(HttpServletRequest request) {
    Cookie[] cookies = request.getCookies();
    if (cookies == null) {
      return Optional.empty();
    }
    for (Cookie cookie : cookies) {
      if (LOCALE_COOKIE_NAME.equals(cookie.getName())) {
        return supported(Locale.forLanguageTag(cookie.getValue()));
      }
    }
    return Optional.empty();
  }

  private static Optional<Locale> fromAcceptLanguage(HttpServletRequest request) {
    if (!StringUtils.hasText(request.getHeader("Accept-Language"))) {
      return Optional.empty();
    }
    for (Locale candidate : Collections.list(request.getLocales())) {
      Optional<Locale> match = supported(candidate);
      if (match.isPresent()) {
        return match;
      }
    }
    return Optional.empty();
  }

  private static Optional<Locale> supported(Locale locale) {
    String language = locale.getLanguage();
    if (LOCALE_TR.getLanguage().equals(language)) {
      return Optional.of(LOCALE_TR);
    }
    if (LOCALE_EN.getLanguage().equals(language)) {
      return Optional.of(LOCALE_EN);
    }
    return Optional.empty();
  }
}
