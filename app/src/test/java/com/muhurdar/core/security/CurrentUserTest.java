package com.muhurdar.core.security;

import static org.junit.jupiter.api.Assertions.assertDoesNotThrow;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import com.muhurdar.core.exception.BusinessException;
import com.muhurdar.core.exception.ErrorCode;
import com.muhurdar.model.Role;
import com.muhurdar.model.User;
import java.util.Optional;
import java.util.Set;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.function.Executable;

class CurrentUserTest {

  private final CurrentActorProvider provider = mock(CurrentActorProvider.class);
  private final CurrentUser currentUser = new CurrentUser(provider);

  @Test
  void requireReturnsActiveUserAndRejectsMissingOrInactiveOne() {
    User user = new User();
    when(provider.currentUser()).thenReturn(Optional.of(user));
    assertSame(user, currentUser.require());

    user.setActive(false);
    assertCode(ErrorCode.USER_INACTIVE, currentUser::require);

    when(provider.currentUser()).thenReturn(Optional.empty());
    assertCode(ErrorCode.UNAUTHENTICATED, currentUser::require);
  }

  @Test
  void roleChecksUseTheRolesOfTheSignedInUser() {
    when(provider.currentRoles()).thenReturn(Set.of(Role.MANAGER));

    assertTrue(currentUser.hasAnyRole(Role.SECURITY, Role.MANAGER));
    assertFalse(currentUser.hasAnyRole(Role.ADMIN));
    assertDoesNotThrow(() -> currentUser.requireAnyRole(Role.MANAGER));
    assertCode(ErrorCode.ACCESS_DENIED, () -> currentUser.requireAnyRole(Role.ADMIN));
  }

  private static void assertCode(ErrorCode expected, Executable action) {
    assertEquals(expected, assertThrows(BusinessException.class, action).getErrorCode());
  }
}
