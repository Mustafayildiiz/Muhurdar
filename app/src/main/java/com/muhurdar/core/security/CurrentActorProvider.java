package com.muhurdar.core.security;

import com.muhurdar.model.Role;
import com.muhurdar.model.User;
import java.util.Optional;
import java.util.Set;

/** Supplies the currently authenticated user and roles for services. */
public interface CurrentActorProvider {

  Optional<User> currentUser();

  Set<Role> currentRoles();
}
