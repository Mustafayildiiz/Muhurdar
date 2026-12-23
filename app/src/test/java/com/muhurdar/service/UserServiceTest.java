package com.muhurdar.service;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.verifyNoMoreInteractions;
import static org.mockito.Mockito.when;

import com.muhurdar.core.security.CurrentUser;
import com.muhurdar.dto.UserPreferences;
import com.muhurdar.model.Theme;
import com.muhurdar.model.User;
import com.muhurdar.repository.UserRepository;
import com.muhurdar.support.MutableClock;
import java.time.Instant;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

class UserServiceTest {

  private static final Instant NOW = Instant.parse("2026-12-22T09:00:00Z");

  private final CurrentUser currentUser = mock(CurrentUser.class);
  private final UserRepository userRepository = mock(UserRepository.class);
  private final UserService userService =
      new UserService(currentUser, userRepository, new MutableClock(NOW));
  private final User user = new User();

  @BeforeEach
  void signIn() {
    user.setId(7L);
    user.setLocale("tr");
    user.setTheme(Theme.LIGHT);
    when(currentUser.require()).thenReturn(user);
  }

  @Test
  void changedPreferencesAreStoredWithTheCurrentTime() {
    userService.changeLocale("en");
    userService.changeTheme(Theme.DARK);

    verify(userRepository).updateLocale(7L, "en", NOW);
    verify(userRepository).updateTheme(7L, Theme.DARK, NOW);
  }

  @Test
  void unchangedPreferencesAreNotWritten() {
    userService.changeLocale("tr");
    userService.changeTheme(Theme.LIGHT);

    verifyNoInteractions(userRepository);
  }

  @Test
  void demoAccountIsNeverWritten() {
    user.setDemo(true);

    userService.changeLocale("en");
    userService.changeTheme(Theme.DARK);
    assertEquals(
        new UserPreferences("en", Theme.DARK, true),
        userService.applyLoginChoices("en", Theme.DARK));

    verifyNoInteractions(userRepository);
  }

  @Test
  void loginChoicesAreAppliedIndependently() {
    assertEquals(
        new UserPreferences("tr", Theme.DARK, false),
        userService.applyLoginChoices(null, Theme.DARK));
    verify(userRepository).updateTheme(7L, Theme.DARK, NOW);
    verifyNoMoreInteractions(userRepository);

    assertEquals(
        new UserPreferences("en", Theme.LIGHT, false), userService.applyLoginChoices("en", null));
    verify(userRepository).updateLocale(7L, "en", NOW);
    verifyNoMoreInteractions(userRepository);
  }

  @Test
  void loginWithoutChoiceKeepsTheProfile() {
    assertEquals(
        new UserPreferences("tr", Theme.LIGHT, false), userService.applyLoginChoices(null, null));

    verifyNoInteractions(userRepository);
  }
}
