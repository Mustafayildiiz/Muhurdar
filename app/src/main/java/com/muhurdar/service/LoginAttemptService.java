package com.muhurdar.service;

import com.muhurdar.core.clock.ClockConfig;
import com.muhurdar.core.exception.BusinessException;
import com.muhurdar.core.exception.ErrorCode;
import com.muhurdar.model.AuditAction;
import com.muhurdar.model.User;
import com.muhurdar.repository.UserRepository;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.OffsetDateTime;
import java.util.Map;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * Account lock of docs/06: five failed logins within 15 minutes lock the account for 15 minutes.
 * Demo accounts are public and therefore never locked.
 */
@Service
public class LoginAttemptService {

  static final int MAX_FAILURES = 5;
  static final Duration FAILURE_WINDOW = Duration.ofMinutes(15);
  static final Duration LOCK_DURATION = Duration.ofMinutes(15);

  private static final String ENTITY_TYPE = "USER";

  private final UserRepository userRepository;
  private final AuditService auditService;
  private final Clock clock;

  public LoginAttemptService(
      UserRepository userRepository, AuditService auditService, Clock clock) {
    this.userRepository = userRepository;
    this.auditService = auditService;
    this.clock = clock;
  }

  public boolean isLocked(User user) {
    return !user.isDemo()
        && user.getLockedUntil() != null
        && user.getLockedUntil().isAfter(clock.instant());
  }

  /**
   * Counts a wrong password and locks the account at the fifth one.
   *
   * @return {@code false} when a parallel request locked the account first; nothing is counted then
   */
  @Transactional
  public boolean registerFailure(Long userId) {
    User user = lockRow(userId);
    if (isLocked(user)) {
      return false;
    }
    if (user.isDemo()) {
      auditService.recordUnauthenticated(
          AuditAction.LOGIN_FAILED, ENTITY_TYPE, user.getId(), null, null);
      return true;
    }

    Instant now = clock.instant();
    Instant firstFailure = user.getFirstFailedLoginAt();
    boolean newWindow = firstFailure == null || !firstFailure.plus(FAILURE_WINDOW).isAfter(now);
    int previousFailures = newWindow ? 0 : user.getFailedLoginCount();
    int failures = previousFailures + 1;
    auditService.recordUnauthenticated(
        AuditAction.LOGIN_FAILED,
        ENTITY_TYPE,
        user.getId(),
        Map.of("failedLoginCount", previousFailures),
        Map.of("failedLoginCount", failures));

    if (failures < MAX_FAILURES) {
      user.setFailedLoginCount(failures);
      user.setFirstFailedLoginAt(newWindow ? now : firstFailure);
      user.setLockedUntil(null);
      return true;
    }

    Instant lockedUntil = now.plus(LOCK_DURATION);
    user.setFailedLoginCount(0);
    user.setFirstFailedLoginAt(null);
    user.setLockedUntil(lockedUntil);
    auditService.recordUnauthenticated(
        AuditAction.ACCOUNT_LOCKED,
        ENTITY_TYPE,
        user.getId(),
        null,
        Map.of(
            "lockedUntil",
            OffsetDateTime.ofInstant(lockedUntil, ClockConfig.ISTANBUL_ZONE).toString()));
    return true;
  }

  /**
   * Resets the counter after a correct password.
   *
   * @return {@code false} when a parallel request locked the account in the meantime
   */
  @Transactional
  public boolean registerSuccess(Long userId) {
    User user = lockRow(userId);
    if (isLocked(user)) {
      return false;
    }
    user.setFailedLoginCount(0);
    user.setFirstFailedLoginAt(null);
    user.setLockedUntil(null);
    return true;
  }

  private User lockRow(Long userId) {
    return userRepository
        .findByIdForUpdate(userId)
        .orElseThrow(() -> new BusinessException(ErrorCode.UNAUTHENTICATED));
  }
}
