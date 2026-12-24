package com.muhurdar.service;

import static com.muhurdar.core.clock.ClockConfig.ISTANBUL_ZONE;

import com.muhurdar.core.exception.BusinessException;
import com.muhurdar.core.exception.ErrorCode;
import com.muhurdar.core.security.CurrentUser;
import com.muhurdar.dto.PermissionRef;
import com.muhurdar.dto.UserPermissionResponse;
import com.muhurdar.model.Role;
import com.muhurdar.model.User;
import com.muhurdar.model.UserPermission;
import com.muhurdar.repository.UserPermissionRepository;
import com.muhurdar.repository.UserRepository;
import java.time.Clock;
import java.time.Instant;
import java.time.OffsetDateTime;
import java.time.temporal.ChronoUnit;
import java.util.Comparator;
import java.util.List;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/** The permissions of a user (docs/modules/access-request.md). */
@Service
public class UserPermissionService {

  private static final int EXPIRES_SOON_DAYS = 7;

  private final CurrentUser currentUser;
  private final UserRepository userRepository;
  private final UserPermissionRepository userPermissionRepository;
  private final Clock clock;

  public UserPermissionService(
      CurrentUser currentUser,
      UserRepository userRepository,
      UserPermissionRepository userPermissionRepository,
      Clock clock) {
    this.currentUser = currentUser;
    this.userRepository = userRepository;
    this.userPermissionRepository = userPermissionRepository;
    this.clock = clock;
  }

  /**
   * Lists the permissions of a user, the one that ends first at the top.
   *
   * @param activeOnly whether to leave out revoked and expired ones
   */
  @Transactional(readOnly = true)
  public List<UserPermissionResponse> list(Long userId, boolean activeOnly) {
    User viewer = currentUser.require();
    User owner =
        userRepository
            .findById(userId)
            .orElseThrow(() -> new BusinessException(ErrorCode.NOT_FOUND));
    if (!maySee(viewer, owner)) {
      throw new BusinessException(ErrorCode.ACCESS_DENIED);
    }
    Instant now = clock.instant();
    return userPermissionRepository.findByUserId(userId).stream()
        .filter(permission -> !activeOnly || isActive(permission, now))
        .sorted(
            Comparator.comparing(UserPermission::getValidUntil)
                .thenComparing(UserPermission::getId))
        .map(permission -> toResponse(permission, now))
        .toList();
  }

  /** The user, the manager of the user and the roles that watch over all permissions. */
  boolean maySee(User viewer, User owner) {
    return owner.getId().equals(viewer.getId())
        || (owner.getManager() != null && owner.getManager().getId().equals(viewer.getId()))
        || currentUser.hasAnyRole(Role.SECURITY, Role.AUDITOR, Role.ADMIN);
  }

  /** R10. */
  private static boolean isActive(UserPermission permission, Instant now) {
    return permission.getRevokedAt() == null && permission.getValidUntil().isAfter(now);
  }

  private static UserPermissionResponse toResponse(UserPermission permission, Instant now) {
    Instant soon = now.plus(EXPIRES_SOON_DAYS, ChronoUnit.DAYS);
    return new UserPermissionResponse(
        permission.getId(),
        PermissionRef.from(permission.getPermission()),
        toIstanbulTime(permission.getValidUntil()),
        permission.getGrantedByChange() == null ? null : permission.getGrantedByChange().getId(),
        toIstanbulTime(permission.getRevokedAt()),
        isActive(permission, now) && !permission.getValidUntil().isAfter(soon));
  }

  private static OffsetDateTime toIstanbulTime(Instant instant) {
    return instant == null ? null : OffsetDateTime.ofInstant(instant, ISTANBUL_ZONE);
  }
}
