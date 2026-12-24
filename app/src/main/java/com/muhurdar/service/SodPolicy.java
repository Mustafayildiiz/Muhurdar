package com.muhurdar.service;

import com.muhurdar.model.Permission;
import com.muhurdar.model.User;
import com.muhurdar.model.UserPermission;
import com.muhurdar.repository.SodRuleRepository;
import com.muhurdar.repository.UserPermissionRepository;
import java.time.Instant;
import java.util.Comparator;
import java.util.Optional;
import java.util.Set;
import java.util.stream.Collectors;
import org.springframework.stereotype.Component;

/** Keeps permissions that exclude each other from meeting in one user (R8). */
@Component
class SodPolicy {

  private final SodRuleRepository sodRuleRepository;
  private final UserPermissionRepository userPermissionRepository;

  SodPolicy(
      SodRuleRepository sodRuleRepository, UserPermissionRepository userPermissionRepository) {
    this.sodRuleRepository = sodRuleRepository;
    this.userPermissionRepository = userPermissionRepository;
  }

  /**
   * The permission in force at {@code now} that keeps the user from getting the requested one; the
   * first by its code when there are several.
   */
  Optional<Permission> conflictOf(User user, Permission requested, Instant now) {
    Long id = requested.getId();
    // The order of the pair in a rule does not matter.
    Set<Long> excluded =
        sodRuleRepository.findByPermissionAIdOrPermissionBId(id, id).stream()
            .map(
                rule ->
                    rule.getPermissionA().getId().equals(id)
                        ? rule.getPermissionB().getId()
                        : rule.getPermissionA().getId())
            .collect(Collectors.toSet());
    return userPermissionRepository
        .findByUserIdAndRevokedAtIsNullAndValidUntilAfter(user.getId(), now)
        .stream()
        .map(UserPermission::getPermission)
        .filter(permission -> excluded.contains(permission.getId()))
        .min(Comparator.comparing(Permission::getCode));
  }
}
