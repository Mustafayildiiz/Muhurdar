package com.muhurdar.job;

import com.muhurdar.service.ExpiryService;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

/** Closes expired permissions and delegations once an hour (docs/03). */
@Component
public class ExpiryJob {

  private final ExpiryService expiryService;

  public ExpiryJob(ExpiryService expiryService) {
    this.expiryService = expiryService;
  }

  @Scheduled(cron = "${muhurdar.jobs.expiry-cron}", zone = "Europe/Istanbul")
  public void run() {
    expiryService.closeExpired();
  }
}
