package com.muhurdar.core.i18n;

import com.muhurdar.core.preference.CurrentUserPreferences;
import com.muhurdar.dto.UserPreferences;
import jakarta.servlet.http.HttpServletRequest;
import java.util.Locale;
import java.util.Optional;
import org.springframework.stereotype.Component;

/** Supplies the language preference stored in the signed-in user's profile. */
@Component
public class UserLocaleProvider {

  private final CurrentUserPreferences currentUserPreferences;

  public UserLocaleProvider(CurrentUserPreferences currentUserPreferences) {
    this.currentUserPreferences = currentUserPreferences;
  }

  /** Language that overrides the cookie on web pages; empty for demo accounts and visitors. */
  public Optional<Locale> resolveCurrentUserLocale(HttpServletRequest request) {
    return currentUserPreferences
        .find(request)
        .filter(preferences -> !preferences.demo())
        .map(UserLocaleProvider::localeOf);
  }

  /** Language stored in the profile, demo accounts included; the API ignores the cookie. */
  public Optional<Locale> resolveProfileLocale(HttpServletRequest request) {
    return currentUserPreferences.find(request).map(UserLocaleProvider::localeOf);
  }

  private static Locale localeOf(UserPreferences preferences) {
    return Locale.of(preferences.locale());
  }
}
