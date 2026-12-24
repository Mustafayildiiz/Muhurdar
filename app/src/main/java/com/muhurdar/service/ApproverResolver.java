package com.muhurdar.service;

import com.muhurdar.model.Role;
import com.muhurdar.model.RoleEntity;
import com.muhurdar.model.TargetSystem;
import com.muhurdar.model.User;
import com.muhurdar.repository.UserRepository;
import java.util.Optional;
import java.util.Set;
import org.springframework.data.domain.Limit;
import org.springframework.stereotype.Component;

/** Finds the person for one approval step (docs/02, "Onaylayıcı belirleme"). */
@Component
class ApproverResolver {

  private final UserRepository userRepository;

  ApproverResolver(UserRepository userRepository) {
    this.userRepository = userRepository;
  }

  /**
   * @param role the role of the step
   * @param subject the person whose manager decides: the requester or the target user
   * @param system the system whose owner decides
   * @param excluded ids of the people who may not decide this step (R1, R9); never empty
   * @return the approver, or empty when nobody is suitable
   */
  Optional<User> resolve(Role role, User subject, TargetSystem system, Set<Long> excluded) {
    return switch (role) {
      case MANAGER -> managerAbove(subject, excluded);
      case SYSTEM_OWNER ->
          Optional.of(system.getOwner())
              .filter(owner -> isSuitable(owner, role, excluded))
              .or(() -> leastLoaded(role, excluded));
      case SECURITY -> leastLoaded(role, excluded);
      default -> throw new IllegalArgumentException("Not an approver role: " + role);
    };
  }

  private static Optional<User> managerAbove(User subject, Set<Long> excluded) {
    User manager = subject.getManager();
    while (manager != null && !isSuitable(manager, Role.MANAGER, excluded)) {
      manager = manager.getManager();
    }
    return Optional.ofNullable(manager);
  }

  /** Whoever has the role and the fewest open steps. */
  Optional<User> leastLoaded(Role role, Set<Long> excluded) {
    return userRepository.findByLeastPendingSteps(role, excluded, Limit.of(1)).stream().findFirst();
  }

  private static boolean isSuitable(User user, Role role, Set<Long> excluded) {
    return user.isActive()
        && !excluded.contains(user.getId())
        && user.getRoles().stream().map(RoleEntity::getName).anyMatch(role::equals);
  }
}
