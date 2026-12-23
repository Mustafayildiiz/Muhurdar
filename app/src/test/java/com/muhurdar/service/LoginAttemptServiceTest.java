package com.muhurdar.service;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

import com.muhurdar.core.exception.BusinessException;
import com.muhurdar.model.AuditAction;
import com.muhurdar.model.User;
import com.muhurdar.repository.UserRepository;
import com.muhurdar.support.MutableClock;
import java.time.Duration;
import java.time.Instant;
import java.util.Map;
import java.util.Optional;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

class LoginAttemptServiceTest {

  private static final Instant START = Instant.parse("2026-12-22T09:00:00Z");

  private final MutableClock clock = new MutableClock(START);
  private final UserRepository userRepository = mock(UserRepository.class);
  private final AuditService auditService = mock(AuditService.class);
  private final LoginAttemptService service =
      new LoginAttemptService(userRepository, auditService, clock);
  private User user;

  @BeforeEach
  void setUp() {
    user = new User();
    user.setId(7L);
    when(userRepository.findByIdForUpdate(7L)).thenReturn(Optional.of(user));
  }

  @Test
  void fifthFailureWithinWindowLocksForFifteenMinutes() {
    fail(4);
    assertFalse(service.isLocked(user));
    assertEquals(4, user.getFailedLoginCount());

    fail(1);

    assertTrue(service.isLocked(user));
    assertEquals(START.plus(Duration.ofMinutes(15)), user.getLockedUntil());
    verify(auditService, times(5))
        .recordUnauthenticated(eq(AuditAction.LOGIN_FAILED), eq("USER"), eq(7L), any(), any());
    verify(auditService)
        .recordUnauthenticated(
            AuditAction.ACCOUNT_LOCKED,
            "USER",
            7L,
            null,
            Map.of("lockedUntil", "2026-12-22T12:15+03:00"));
  }

  @Test
  void attemptsWhileLockedNeitherCountNorExtendTheLock() {
    fail(5);
    Instant lockedUntil = user.getLockedUntil();
    clock.advance(Duration.ofMinutes(5));

    assertFalse(service.registerFailure(7L));
    assertFalse(service.registerSuccess(7L));

    assertEquals(lockedUntil, user.getLockedUntil());
  }

  @Test
  void expiredLockStartsFreshCount() {
    fail(5);
    clock.advance(Duration.ofMinutes(15));
    assertFalse(service.isLocked(user));

    fail(1);

    assertFalse(service.isLocked(user));
    assertEquals(1, user.getFailedLoginCount());
    assertNull(user.getLockedUntil());
  }

  @Test
  void failureOutsideWindowStartsFreshCount() {
    fail(4);
    clock.advance(Duration.ofMinutes(15));

    fail(1);

    assertEquals(1, user.getFailedLoginCount());
    assertEquals(clock.instant(), user.getFirstFailedLoginAt());
  }

  @Test
  void successClearsCounter() {
    fail(3);

    assertTrue(service.registerSuccess(7L));

    assertEquals(0, user.getFailedLoginCount());
    assertNull(user.getFirstFailedLoginAt());
  }

  @Test
  void demoAccountIsAuditedButNeverCountedOrLocked() {
    user.setDemo(true);

    fail(10);

    assertEquals(0, user.getFailedLoginCount());
    assertFalse(service.isLocked(user));
    verify(auditService, times(10))
        .recordUnauthenticated(AuditAction.LOGIN_FAILED, "USER", 7L, null, null);
    verify(auditService, never())
        .recordUnauthenticated(eq(AuditAction.ACCOUNT_LOCKED), any(), any(), any(), any());
  }

  @Test
  void userRemovedDuringLoginIsRejected() {
    when(userRepository.findByIdForUpdate(8L)).thenReturn(Optional.empty());

    assertThrows(BusinessException.class, () -> service.registerFailure(8L));
    verifyNoInteractions(auditService);
  }

  private void fail(int times) {
    for (int i = 0; i < times; i++) {
      assertTrue(service.registerFailure(7L));
    }
  }
}
