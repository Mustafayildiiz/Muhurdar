package com.muhurdar.core.security;

import com.muhurdar.model.Role;
import java.io.Serializable;
import java.util.List;
import java.util.Set;
import org.springframework.security.core.AuthenticatedPrincipal;
import org.springframework.security.core.GrantedAuthority;
import org.springframework.security.core.authority.SimpleGrantedAuthority;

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

  /** The roles in the form Spring Security checks. */
  public static List<GrantedAuthority> authoritiesOf(Set<Role> roles) {
    return roles.stream()
        .<GrantedAuthority>map(role -> new SimpleGrantedAuthority("ROLE_" + role))
        .toList();
  }
}
