package com.muhurdar.service;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import com.muhurdar.core.exception.BusinessException;
import com.muhurdar.core.exception.ErrorCode;
import com.muhurdar.core.security.AuthenticatedUser;
import com.muhurdar.model.Role;
import com.muhurdar.model.RoleEntity;
import com.muhurdar.model.User;
import com.muhurdar.repository.UserRepository;
import java.util.Optional;
import java.util.Set;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.security.crypto.password.PasswordEncoder;

class LoginServiceTest {

  private final UserRepository userRepository = mock(UserRepository.class);
  private final LoginAttemptService attempts = mock(LoginAttemptService.class);
  private final PasswordEncoder encoder = mock(PasswordEncoder.class);
  private LoginService service;
  private User user;

  @BeforeEach
  void setUp() {
    user = new User();
    user.setId(7L);
    user.setUsername("mgr1");
    user.setPasswordHash("hash");
    user.setRoles(Set.of(new RoleEntity(Role.MANAGER)));
    when(encoder.encode(anyString())).thenReturn("dummy");
    when(encoder.matches("right", "hash")).thenReturn(true);
    when(userRepository.findWithRolesByUsername("mgr1")).thenReturn(Optional.of(user));
    when(attempts.registerSuccess(7L)).thenReturn(true);
    when(attempts.registerFailure(7L)).thenReturn(true);
    service = new LoginService(userRepository, attempts, encoder);
  }

  @Test
  void correctPasswordReturnsUserWithRoles() {
    assertEquals(
        new AuthenticatedUser(7L, "mgr1", Set.of(Role.MANAGER)),
        service.authenticate("mgr1", "right"));
  }

  @Test
  void unknownUserCostsAPasswordCheckButIsNotCounted() {
    assertRejected(ErrorCode.UNAUTHENTICATED, "nobody", "right");
    assertRejected(ErrorCode.UNAUTHENTICATED, "mgr1\0", "right");
    assertRejected(ErrorCode.UNAUTHENTICATED, null, "wrong");

    verify(encoder).matches("wrong", "dummy");
    verify(attempts, never()).registerFailure(any());
  }

  @Test
  void lockedAccountIsRejectedBeforeThePasswordIsChecked() {
    when(attempts.isLocked(user)).thenReturn(true);

    assertRejected(ErrorCode.ACCOUNT_LOCKED, "mgr1", "right");

    verify(encoder, never()).matches(anyString(), anyString());
  }

  @Test
  void lockSetByParallelRequestWins() {
    when(attempts.registerFailure(7L)).thenReturn(false);
    when(attempts.registerSuccess(7L)).thenReturn(false);

    assertRejected(ErrorCode.ACCOUNT_LOCKED, "mgr1", "wrong");
    assertRejected(ErrorCode.ACCOUNT_LOCKED, "mgr1", "right");
  }

  @Test
  void inactiveStateIsRevealedOnlyWithTheCorrectPassword() {
    user.setActive(false);

    assertRejected(ErrorCode.UNAUTHENTICATED, "mgr1", "wrong");
    assertRejected(ErrorCode.USER_INACTIVE, "mgr1", "right");
    verify(attempts, never()).registerSuccess(any());
  }

  private void assertRejected(ErrorCode expected, String username, String password) {
    BusinessException exception =
        assertThrows(BusinessException.class, () -> service.authenticate(username, password));
    assertEquals(expected, exception.getErrorCode());
  }
}
