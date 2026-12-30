package com.muhurdar.core.clock;

import java.time.Clock;
import java.time.ZoneId;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

/**
 * Provides the single time source of the application. All code must obtain the current time from
 * the injected {@link Clock}; tests replace this bean with a fixed clock.
 */
@Configuration
public class ClockConfig {

  public static final ZoneId ISTANBUL_ZONE = ZoneId.of("Europe/Istanbul");

  @Bean
  public Clock clock() {
    return new ApplicationClock(Clock.system(ISTANBUL_ZONE));
  }
}
