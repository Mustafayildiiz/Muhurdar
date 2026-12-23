package com.muhurdar.service;

import com.muhurdar.core.security.CurrentUser;
import com.muhurdar.dto.UserPreferences;
import com.muhurdar.dto.UserProfileResponse;
import com.muhurdar.model.Theme;
import com.muhurdar.model.User;
import com.muhurdar.repository.UserRepository;
import java.time.Clock;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * User related use cases shared by the web and REST controllers. Language and theme changes are not
 * audited (docs/13), and the shared demo accounts never store them in the profile.
 */
@Service
public class UserService {

  private final CurrentUser currentUser;
  private final UserRepository userRepository;
  private final Clock clock;

  public UserService(CurrentUser currentUser, UserRepository userRepository, Clock clock) {
    this.currentUser = currentUser;
    this.userRepository = userRepository;
    this.clock = clock;
  }

  @Transactional(readOnly = true)
  public UserProfileResponse currentProfile() {
    return UserProfileResponse.from(currentUser.require());
  }

  @Transactional
  public void changeLocale(String locale) {
    storeLocale(currentUser.require(), locale);
  }

  @Transactional
  public void changeTheme(Theme theme) {
    storeTheme(currentUser.require(), theme);
  }

  /**
   * Stores what the user picked on the login page; {@code null} means that nothing was picked.
   *
   * @return the preferences in force after the login
   */
  @Transactional
  public UserPreferences applyLoginChoices(String chosenLocale, Theme chosenTheme) {
    User user = currentUser.require();
    String locale = chosenLocale == null ? user.getLocale() : chosenLocale;
    Theme theme = chosenTheme == null ? user.getTheme() : chosenTheme;
    storeLocale(user, locale);
    storeTheme(user, theme);
    return new UserPreferences(locale, theme, user.isDemo());
  }

  private void storeLocale(User user, String locale) {
    if (!user.isDemo() && !user.getLocale().equals(locale)) {
      userRepository.updateLocale(user.getId(), locale, clock.instant());
    }
  }

  private void storeTheme(User user, Theme theme) {
    if (!user.isDemo() && user.getTheme() != theme) {
      userRepository.updateTheme(user.getId(), theme, clock.instant());
    }
  }
}
