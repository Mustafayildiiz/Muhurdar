package com.muhurdar.api;

import com.muhurdar.dto.DelegationScope;
import com.muhurdar.dto.DelegationStatus;
import org.springframework.context.annotation.Configuration;
import org.springframework.format.FormatterRegistry;
import org.springframework.web.servlet.config.annotation.WebMvcConfigurer;

/** Query values that the API contract writes in lower case. */
@Configuration
class ApiParameterConfig implements WebMvcConfigurer {

  @Override
  public void addFormatters(FormatterRegistry registry) {
    registry.addConverter(String.class, DelegationScope.class, DelegationScope::of);
    registry.addConverter(String.class, DelegationStatus.class, DelegationStatus::of);
  }
}
