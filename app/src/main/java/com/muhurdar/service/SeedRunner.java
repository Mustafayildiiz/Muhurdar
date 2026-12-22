package com.muhurdar.service;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.ApplicationArguments;
import org.springframework.boot.ApplicationRunner;
import org.springframework.stereotype.Component;

/** Runs profile-based seeding on startup or performs a full reset when requested. */
@Component
public class SeedRunner implements ApplicationRunner {

  private final SeedService seedService;
  private final boolean resetOnStartup;

  public SeedRunner(
      SeedService seedService, @Value("${muhurdar.seed.reset:false}") boolean resetOnStartup) {
    this.seedService = seedService;
    this.resetOnStartup = resetOnStartup;
  }

  @Override
  public void run(ApplicationArguments args) {
    if (resetOnStartup) {
      seedService.resetAndSeed();
    } else {
      seedService.seedIfEmpty();
    }
  }
}
