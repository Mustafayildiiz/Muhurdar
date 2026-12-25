package com.muhurdar.job;

import com.muhurdar.service.StepReassignmentService;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

/** Looks once an hour for approvers of the steps that nobody could take over before (docs/02). */
@Component
public class ReassignmentJob {

  private final StepReassignmentService stepReassignmentService;

  public ReassignmentJob(StepReassignmentService stepReassignmentService) {
    this.stepReassignmentService = stepReassignmentService;
  }

  /** Each record has a transaction of its own, so that none is locked longer than necessary. */
  @Scheduled(cron = "${muhurdar.jobs.reassignment-cron}", zone = "Europe/Istanbul")
  public void run() {
    stepReassignmentService.findStuck().forEach(stepReassignmentService::retry);
  }
}
