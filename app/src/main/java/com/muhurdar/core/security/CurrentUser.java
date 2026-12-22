package com.muhurdar.core.security;

import com.muhurdar.core.exception.BusinessException;
import com.muhurdar.core.exception.ErrorCode;
import com.muhurdar.model.Role;
import com.muhurdar.model.User;
import java.util.Arrays;
import org.springframework.stereotype.Component;

/** Gives services the signed-in user for record based authorization checks. */
@Component
public class CurrentUser {

  private final CurrentActorProvider actorProvider;

  public CurrentUser(CurrentActorProvider actorProvider) {
    this.actorProvider = actorProvider;
  }

  /**
   * Loads the signed-in user. A user deactivated while a web session is still open is rejected with
   * {@code USER_INACTIVE}.
   */
  public User require() {
    User user =
        actorProvider
            .currentUser()
            .orElseThrow(() -> new BusinessException(ErrorCode.UNAUTHENTICATED));
    if (!user.isActive()) {
      throw new BusinessException(ErrorCode.USER_INACTIVE);
    }
    return user;
  }

  public boolean hasAnyRole(Role... roles) {
    return Arrays.stream(roles).anyMatch(actorProvider.currentRoles()::contains);
  }

  public void requireAnyRole(Role... roles) {
    if (!hasAnyRole(roles)) {
      throw new BusinessException(ErrorCode.ACCESS_DENIED);
    }
  }
}
