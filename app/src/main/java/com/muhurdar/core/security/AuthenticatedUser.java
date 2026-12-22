package com.muhurdar.core.security;

import com.muhurdar.model.Role;
import java.io.Serializable;
import java.util.Set;
import org.springframework.security.core.AuthenticatedPrincipal;

/** Principal stored in the security context; never carries the password or its hash. */
public record AuthenticatedUser(Long id, String username, Set<Role> roles)
    implements AuthenticatedPrincipal, Serializable {

  public AuthenticatedUser {
    roles = Set.copyOf(roles);
  }

  @Override
  public String getName() {
    return username;
  }
}
