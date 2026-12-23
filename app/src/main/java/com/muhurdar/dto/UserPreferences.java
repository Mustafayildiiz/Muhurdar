package com.muhurdar.dto;

import com.muhurdar.model.Theme;
import com.muhurdar.model.User;

/** Language ({@code tr} or {@code en}) and theme of a user; demo accounts keep both in cookies. */
public record UserPreferences(String locale, Theme theme, boolean demo) {

  public static UserPreferences from(User user) {
    return new UserPreferences(user.getLocale(), user.getTheme(), user.isDemo());
  }
}
