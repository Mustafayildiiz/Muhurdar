package com.muhurdar.core;

import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.security.config.annotation.web.builders.HttpSecurity;
import org.springframework.security.config.annotation.web.configurers.AbstractHttpConfigurer;
import org.springframework.security.web.SecurityFilterChain;

/**
 * Temporary security configuration for the initial scaffold (Issue #1). Only Actuator health and
 * OpenAPI endpoints exist in this phase; full authentication and authorization rules are added in
 * Issue #6.
 */
@Configuration
public class SecurityConfig {

  static final String HEALTH_ENDPOINT = "/actuator/health";

  @Bean
  public SecurityFilterChain securityFilterChain(HttpSecurity http) throws Exception {
    return http.csrf(AbstractHttpConfigurer::disable)
        .authorizeHttpRequests(
            auth ->
                auth.requestMatchers(HEALTH_ENDPOINT, "/swagger-ui/**", "/v3/api-docs/**")
                    .permitAll()
                    .anyRequest()
                    .permitAll())
        .build();
  }
}
