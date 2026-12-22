package com.muhurdar.core.security;

import com.muhurdar.model.Role;
import com.muhurdar.model.User;
import com.muhurdar.repository.UserRepository;
import java.util.EnumSet;
import java.util.Optional;
import java.util.Set;
import org.springframework.boot.autoconfigure.condition.ConditionalOnMissingBean;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.security.authentication.AnonymousAuthenticationToken;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.GrantedAuthority;
import org.springframework.security.core.context.SecurityContextHolder;

/** Registers a default {@link CurrentActorProvider} backed by Spring Security's context. */
@Configuration
public class SecuritySupportConfig {

  private static final String ROLE_PREFIX = "ROLE_";

  @Bean
  @ConditionalOnMissingBean(CurrentActorProvider.class)
  public CurrentActorProvider defaultCurrentActorProvider(UserRepository userRepository) {
    return new CurrentActorProvider() {
      @Override
      public Optional<User> currentUser() {
        Authentication authentication = SecurityContextHolder.getContext().getAuthentication();
        if (authentication == null
            || !authentication.isAuthenticated()
            || authentication instanceof AnonymousAuthenticationToken) {
          return Optional.empty();
        }
        return userRepository.findByUsername(authentication.getName());
      }

      @Override
      public Set<Role> currentRoles() {
        Authentication authentication = SecurityContextHolder.getContext().getAuthentication();
        if (authentication == null
            || !authentication.isAuthenticated()
            || authentication instanceof AnonymousAuthenticationToken) {
          return Set.of();
        }
        Set<Role> roles = EnumSet.noneOf(Role.class);
        for (GrantedAuthority authority : authentication.getAuthorities()) {
          String value = authority.getAuthority();
          if (value != null && value.startsWith(ROLE_PREFIX)) {
            String roleName = value.substring(ROLE_PREFIX.length());
            try {
              roles.add(Role.valueOf(roleName));
            } catch (IllegalArgumentException ignored) {
              // Ignore non-domain authorities.
            }
          }
        }
        return roles;
      }
    };
  }
}
