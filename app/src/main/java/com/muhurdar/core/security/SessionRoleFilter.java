package com.muhurdar.core.security;

import com.muhurdar.model.Role;
import com.muhurdar.repository.UserRepository;
import jakarta.servlet.FilterChain;
import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import java.io.IOException;
import java.util.Arrays;
import java.util.List;
import java.util.Set;
import java.util.stream.Stream;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.GrantedAuthority;
import org.springframework.security.core.context.SecurityContext;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.security.web.servlet.util.matcher.PathPatternRequestMatcher;
import org.springframework.security.web.util.matcher.OrRequestMatcher;
import org.springframework.security.web.util.matcher.RequestMatcher;
import org.springframework.web.filter.OncePerRequestFilter;

/**
 * Gives every request of a web session the roles its user has now. The session itself keeps the
 * roles of the login, so without this a user could go on using a role that was taken away.
 */
public class SessionRoleFilter extends OncePerRequestFilter {

  private static final String ROLE_PREFIX = "ROLE_";

  private final UserRepository userRepository;
  private final RequestMatcher ignoredRequests;

  /**
   * Creates the filter.
   *
   * @param ignoredPaths path patterns that are served without looking at the roles
   */
  public SessionRoleFilter(UserRepository userRepository, String... ignoredPaths) {
    this.userRepository = userRepository;
    this.ignoredRequests =
        new OrRequestMatcher(
            Arrays.stream(ignoredPaths)
                .<RequestMatcher>map(PathPatternRequestMatcher.withDefaults()::matcher)
                .toList());
  }

  @Override
  protected boolean shouldNotFilter(HttpServletRequest request) {
    return ignoredRequests.matches(request);
  }

  @Override
  protected void doFilterInternal(
      HttpServletRequest request, HttpServletResponse response, FilterChain chain)
      throws ServletException, IOException {
    Authentication authentication = SecurityContextHolder.getContext().getAuthentication();
    if (authentication != null && authentication.getPrincipal() instanceof AuthenticatedUser user) {
      Set<Role> roles = userRepository.findRolesByUsername(user.username());
      // Empty when the user no longer exists; the pages themselves end such a session.
      if (!roles.isEmpty() && !roles.equals(user.roles())) {
        SecurityContext context = SecurityContextHolder.createEmptyContext();
        context.setAuthentication(withRoles(authentication, user, roles));
        SecurityContextHolder.setContext(context);
      }
    }
    chain.doFilter(request, response);
  }

  private static Authentication withRoles(
      Authentication authentication, AuthenticatedUser user, Set<Role> roles) {
    List<GrantedAuthority> all =
        Stream.concat(
                AuthenticatedUser.authoritiesOf(roles).stream(),
                // Spring Security also notes there how the user signed in.
                authentication.getAuthorities().stream()
                    .filter(SessionRoleFilter::isNoRole)
                    .map(GrantedAuthority.class::cast))
            .toList();
    UsernamePasswordAuthenticationToken refreshed =
        UsernamePasswordAuthenticationToken.authenticated(
            new AuthenticatedUser(user.id(), user.username(), roles), null, all);
    refreshed.setDetails(authentication.getDetails());
    return refreshed;
  }

  private static boolean isNoRole(GrantedAuthority authority) {
    return authority.getAuthority() == null || !authority.getAuthority().startsWith(ROLE_PREFIX);
  }
}
