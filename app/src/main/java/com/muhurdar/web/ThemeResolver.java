package com.muhurdar.web;

import com.muhurdar.core.preference.CurrentUserPreferences;
import com.muhurdar.core.preference.PreferenceCookies;
import com.muhurdar.dto.UserPreferences;
import com.muhurdar.model.Theme;
import jakarta.servlet.http.HttpServletRequest;
import org.springframework.stereotype.Component;

/** Chooses the theme of a page: user profile (except demo accounts), theme cookie, system theme. */
@Component
public class ThemeResolver {

  private final CurrentUserPreferences currentUserPreferences;

  public ThemeResolver(CurrentUserPreferences currentUserPreferences) {
    this.currentUserPreferences = currentUserPreferences;
  }

  public Theme resolve(HttpServletRequest request) {
    return currentUserPreferences
        .find(request)
        .filter(preferences -> !preferences.demo())
        .map(UserPreferences::theme)
        .or(() -> PreferenceCookies.readTheme(request))
        .orElse(Theme.SYSTEM);
  }
}
