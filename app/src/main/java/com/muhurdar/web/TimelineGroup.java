package com.muhurdar.web;

import java.time.OffsetDateTime;
import java.util.List;

/**
 * The steps of one revision in the approval timeline.
 *
 * @param current whether it is the present revision; the steps of older ones no longer count (R4)
 * @param preview whether the steps are only the ones a draft would get
 * @param submittedAt null for a draft
 */
public record TimelineGroup(
    int revision,
    boolean current,
    boolean preview,
    OffsetDateTime submittedAt,
    List<TimelineStep> steps) {

  /** Start of the test ids: the present chain has the same ones on every page. */
  public String testId() {
    return current ? "approval-step-" : "approval-step-r" + revision + "-";
  }
}
