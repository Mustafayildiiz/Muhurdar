package com.muhurdar.service;

import com.muhurdar.model.Change;
import com.muhurdar.model.ChangeStatus;
import com.muhurdar.model.ChangeType;
import com.muhurdar.model.Outcome;
import com.muhurdar.model.Role;
import com.muhurdar.model.RoleEntity;
import com.muhurdar.model.User;
import com.muhurdar.model.UserPermission;
import com.muhurdar.repository.UserPermissionRepository;
import java.time.Clock;
import org.springframework.stereotype.Component;

/** Who may take back which permission before it ends (docs/modules/access-request.md). */
@Component
class RevocationPolicy {

  private final UserPermissionRepository userPermissionRepository;
  private final Clock clock;

  RevocationPolicy(UserPermissionRepository userPermissionRepository, Clock clock) {
    this.userPermissionRepository = userPermissionRepository;
    this.clock = clock;
  }

  /**
   * The holder of the permission, the direct manager of the holder, the owner of the system and
   * SECURITY. ADMIN is not among them.
   */
  boolean isInScope(User user, UserPermission permission) {
    User holder = permission.getUser();
    return isSame(user, holder)
        || (holder.getManager() != null && isSame(user, holder.getManager()))
        || isSame(user, permission.getPermission().getSystem().getOwner())
        || user.getRoles().stream().map(RoleEntity::getName).anyMatch(Role.SECURITY::equals);
  }

  /** Whether the record has granted a permission that the user could revoke now. */
  boolean canRevokeGrantOf(Change change, User user) {
    return change.getType() == ChangeType.ACCESS_REQUEST
        && (change.getStatus() == ChangeStatus.IMPLEMENTED
            || change.getStatus() == ChangeStatus.CLOSED)
        && change.getOutcome() == Outcome.SUCCESS
        && userPermissionRepository
            .findByGrantedByChangeId(change.getId())
            .filter(permission -> UserPermissionService.isActive(permission, clock.instant()))
            .filter(permission -> isInScope(user, permission))
            .isPresent();
  }

  private static boolean isSame(User one, User other) {
    return one.getId().equals(other.getId());
  }
}
