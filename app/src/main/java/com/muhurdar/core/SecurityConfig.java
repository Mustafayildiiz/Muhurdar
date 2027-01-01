package com.muhurdar.core;

import static com.muhurdar.model.Role.ADMIN;
import static com.muhurdar.model.Role.AUDITOR;
import static com.muhurdar.model.Role.EMPLOYEE;
import static com.muhurdar.model.Role.MANAGER;
import static com.muhurdar.model.Role.SECURITY;
import static com.muhurdar.model.Role.SYSTEM_OWNER;

import com.muhurdar.core.preference.PreferenceLoginSuccessHandler;
import com.muhurdar.core.security.ApiSecurityErrorHandler;
import com.muhurdar.core.security.LoginAuthenticationProvider;
import com.muhurdar.core.security.LoginRateLimiter;
import com.muhurdar.core.security.SessionRoleFilter;
import com.muhurdar.core.security.WebLoginFailureHandler;
import com.muhurdar.model.Role;
import com.muhurdar.repository.UserRepository;
import com.muhurdar.service.LoginService;
import com.muhurdar.service.UserService;
import jakarta.servlet.DispatcherType;
import java.util.Arrays;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.core.annotation.Order;
import org.springframework.http.HttpMethod;
import org.springframework.security.authentication.AuthenticationManager;
import org.springframework.security.authentication.ProviderManager;
import org.springframework.security.config.annotation.web.builders.HttpSecurity;
import org.springframework.security.config.annotation.web.configurers.AbstractHttpConfigurer;
import org.springframework.security.config.annotation.web.configurers.HeadersConfigurer;
import org.springframework.security.config.http.SessionCreationPolicy;
import org.springframework.security.web.SecurityFilterChain;
import org.springframework.security.web.access.intercept.AuthorizationFilter;

/**
 * Authentication and URL level authorization (docs/06). The API uses stateless HTTP Basic, the web
 * pages a form login with a session and CSRF protection.
 *
 * <p>Roles are checked here only where the API contract or page catalog names them. Endpoints whose
 * access depends on the record stay {@code authenticated()}, because the services answer with more
 * specific codes such as {@code SELF_APPROVAL_FORBIDDEN}, {@code REVOKE_FORBIDDEN} or {@code
 * NOT_FOUND}.
 */
@Configuration
public class SecurityConfig {

  static final String HEALTH_ENDPOINT = "/actuator/health";
  static final String INFO_ENDPOINT = "/actuator/info";

  private static final String CONTENT_SECURITY_POLICY =
      "default-src 'self'; script-src 'self' 'inline-speculation-rules'; img-src 'self' data:;"
          + " object-src 'none'; base-uri 'self'; form-action 'self'; frame-ancestors 'none'";

  private static final String[] RECORD_CREATORS = names(EMPLOYEE, MANAGER, SYSTEM_OWNER, SECURITY);
  private static final String[] APPROVERS = names(MANAGER, SYSTEM_OWNER, SECURITY);
  private static final String[] OVERSIGHT = names(SECURITY, AUDITOR);
  private static final String[] DIRECTORY_READERS = names(ADMIN, SECURITY, AUDITOR);
  private static final String[] ADMINS = names(ADMIN);

  private static final String[] STATIC_RESOURCES = {
    "/css/**", "/js/**", "/fonts/**", "/img/**", "/webjars/**", "/favicon.ico", "/favicon.svg"
  };

  /**
   * The only authentication manager. Registering the provider in a second place would give the
   * filter chains a parent manager and count every wrong password twice.
   */
  @Bean
  public AuthenticationManager authenticationManager(
      LoginService loginService, LoginRateLimiter rateLimiter) {
    return new ProviderManager(new LoginAuthenticationProvider(loginService, rateLimiter));
  }

  @Bean
  @Order(1)
  public SecurityFilterChain apiSecurityFilterChain(
      HttpSecurity http,
      AuthenticationManager authenticationManager,
      ApiSecurityErrorHandler errorHandler)
      throws Exception {
    return http.securityMatcher("/api/**")
        .authenticationManager(authenticationManager)
        .csrf(AbstractHttpConfigurer::disable)
        .sessionManagement(
            session -> session.sessionCreationPolicy(SessionCreationPolicy.STATELESS))
        .requestCache(AbstractHttpConfigurer::disable)
        .logout(AbstractHttpConfigurer::disable)
        .headers(SecurityConfig::securityHeaders)
        .httpBasic(basic -> basic.authenticationEntryPoint(errorHandler))
        .exceptionHandling(
            errors ->
                errors.authenticationEntryPoint(errorHandler).accessDeniedHandler(errorHandler))
        .authorizeHttpRequests(
            auth ->
                auth
                    // The controller exists only in the test and faultlab profiles (404 elsewhere).
                    .requestMatchers("/api/test/reset")
                    .permitAll()
                    .requestMatchers("/api/audit/**", "/api/reports/**")
                    .hasAnyRole(OVERSIGHT)
                    .requestMatchers(HttpMethod.POST, "/api/changes", "/api/access-requests")
                    .hasAnyRole(RECORD_CREATORS)
                    .requestMatchers("/api/approvals/**", "/api/delegations/**")
                    .hasAnyRole(APPROVERS)
                    .requestMatchers("/api/users/me/**", "/api/users/lookup")
                    .authenticated()
                    .requestMatchers(HttpMethod.GET, "/api/users/*/permissions")
                    .authenticated()
                    .requestMatchers(HttpMethod.GET, "/api/users/**", "/api/sod-rules/**")
                    .hasAnyRole(DIRECTORY_READERS)
                    .requestMatchers(HttpMethod.GET, "/api/systems/**")
                    .authenticated()
                    .requestMatchers("/api/users/**", "/api/systems/**", "/api/sod-rules/**")
                    .hasAnyRole(ADMINS)
                    .anyRequest()
                    .authenticated())
        .build();
  }

  @Bean
  @Order(2)
  public SecurityFilterChain webSecurityFilterChain(
      HttpSecurity http,
      AuthenticationManager authenticationManager,
      UserService userService,
      UserRepository userRepository)
      throws Exception {
    return http.authenticationManager(authenticationManager)
        // Not a bean: Spring Boot would also run it for every request outside this chain.
        .addFilterBefore(
            new SessionRoleFilter(userRepository, STATIC_RESOURCES), AuthorizationFilter.class)
        .headers(SecurityConfig::securityHeaders)
        .formLogin(
            form ->
                form.loginPage("/login")
                    .successHandler(new PreferenceLoginSuccessHandler(userService))
                    .failureHandler(new WebLoginFailureHandler()))
        .logout(logout -> logout.logoutSuccessUrl("/login").permitAll())
        .authorizeHttpRequests(
            auth ->
                auth.dispatcherTypeMatchers(DispatcherType.ERROR, DispatcherType.FORWARD)
                    .permitAll()
                    .requestMatchers(
                        // Not form.permitAll(): that would block "/login?error=...".
                        "/login",
                        "/preferences/**",
                        HEALTH_ENDPOINT,
                        INFO_ENDPOINT,
                        "/swagger-ui.html",
                        "/swagger-ui/**",
                        "/v3/api-docs/**")
                    .permitAll()
                    .requestMatchers(STATIC_RESOURCES)
                    .permitAll()
                    .requestMatchers("/changes", "/changes/new", "/access-requests/**")
                    .hasAnyRole(RECORD_CREATORS)
                    .requestMatchers("/approvals/**", "/delegations/**")
                    .hasAnyRole(APPROVERS)
                    .requestMatchers("/audit/**", "/reports/**")
                    .hasAnyRole(OVERSIGHT)
                    .requestMatchers(HttpMethod.GET, "/admin/users")
                    .hasAnyRole(DIRECTORY_READERS)
                    .requestMatchers("/admin/**")
                    .hasAnyRole(ADMINS)
                    .anyRequest()
                    .authenticated())
        .build();
  }

  private static void securityHeaders(HeadersConfigurer<HttpSecurity> headers) {
    headers
        .contentSecurityPolicy(csp -> csp.policyDirectives(CONTENT_SECURITY_POLICY))
        .frameOptions(HeadersConfigurer.FrameOptionsConfig::deny);
  }

  private static String[] names(Role... roles) {
    return Arrays.stream(roles).map(Role::name).toArray(String[]::new);
  }
}
