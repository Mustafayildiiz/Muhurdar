package com.muhurdar.core.i18n;

import com.muhurdar.core.preference.PreferenceCookies;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import java.util.Collections;
import java.util.Locale;
import java.util.Optional;
import org.springframework.util.StringUtils;
import org.springframework.web.servlet.LocaleResolver;

/**
 * Resolves the locale of web pages in this order: user profile, locale cookie, Accept-Language
 * header, Turkish. The API follows docs/11 instead: Accept-Language header, user profile, Turkish.
 * Only Turkish and English are supported.
 */
public class MuhurdarLocaleResolver implements LocaleResolver {

  public static final Locale LOCALE_TR = Locale.of("tr");
  public static final Locale LOCALE_EN = Locale.of("en");
  public static final String LOCALE_COOKIE_NAME = PreferenceCookies.LOCALE_COOKIE_NAME;

  private static final String API_PATH = "/api/";

  private final UserLocaleProvider userLocaleProvider;

  public MuhurdarLocaleResolver(UserLocaleProvider userLocaleProvider) {
    this.userLocaleProvider = userLocaleProvider;
  }

  @Override
  public Locale resolveLocale(HttpServletRequest request) {
    if (request.getRequestURI().startsWith(request.getContextPath() + API_PATH)) {
      return fromAcceptLanguage(request)
          .or(
              () ->
                  userLocaleProvider
                      .resolveProfileLocale(request)
                      .flatMap(MuhurdarLocaleResolver::supported))
          .orElse(LOCALE_TR);
    }
    return userLocaleProvider
        .resolveCurrentUserLocale(request)
        .flatMap(MuhurdarLocaleResolver::supported)
        .or(() -> PreferenceCookies.readLocale(request))
        .or(() -> fromAcceptLanguage(request))
        .orElse(LOCALE_TR);
  }

  @Override
  public void setLocale(HttpServletRequest request, HttpServletResponse response, Locale locale) {
    if (response == null) {
      return;
    }
    Optional.ofNullable(locale)
        .flatMap(MuhurdarLocaleResolver::supported)
        .ifPresentOrElse(
            supported -> PreferenceCookies.writeLocale(request, response, supported.getLanguage()),
            () -> PreferenceCookies.clearLocale(request, response));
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
