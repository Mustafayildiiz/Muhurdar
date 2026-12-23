package com.muhurdar.core.preference;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import com.muhurdar.core.security.CurrentActorProvider;
import com.muhurdar.dto.UserPreferences;
import com.muhurdar.model.Theme;
import com.muhurdar.model.User;
import java.util.Optional;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.dao.DataAccessResourceFailureException;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.transaction.CannotCreateTransactionException;

class CurrentUserPreferencesTest {

  private final CurrentActorProvider actorProvider = mock(CurrentActorProvider.class);
  private final CurrentUserPreferences preferences = new CurrentUserPreferences(actorProvider);
  private final MockHttpServletRequest request = new MockHttpServletRequest();

  @Test
  void userIsLoadedOncePerRequest() {
    when(actorProvider.currentUser()).thenReturn(Optional.of(new User()));
    UserPreferences expected = new UserPreferences("tr", Theme.SYSTEM, false);

    assertEquals(Optional.of(expected), preferences.find(request));
    assertEquals(Optional.of(expected), preferences.find(request));
    verify(actorProvider, times(1)).currentUser();

    preferences.find(new MockHttpServletRequest());
    verify(actorProvider, times(2)).currentUser();
  }

  @Test
  void lookupBeforeAuthenticationIsNotRemembered() {
    when(actorProvider.currentUser()).thenReturn(Optional.empty());
    assertEquals(Optional.empty(), preferences.find(request));

    when(actorProvider.currentUser()).thenReturn(Optional.of(new User()));
    assertEquals("tr", preferences.find(request).orElseThrow().locale());
  }

  @ParameterizedTest
  @ValueSource(booleans = {true, false})
  void databaseFailureCountsAsNoPreferenceAndIsNotRetried(boolean whileConnecting) {
    when(actorProvider.currentUser())
        .thenThrow(
            whileConnecting
                ? new CannotCreateTransactionException("down")
                : new DataAccessResourceFailureException("down"));

    assertEquals(Optional.empty(), preferences.find(request));
    assertEquals(Optional.empty(), preferences.find(request));
    verify(actorProvider, times(1)).currentUser();
  }
}
