package com.muhurdar.web;

import static org.junit.jupiter.api.Assertions.assertEquals;

import com.muhurdar.model.Outcome;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.Test;

class DashboardControllerTest {

  @Test
  void largestNumberHasTheLongestBar() {
    assertEquals(
        List.of(100L, 10L, 7L),
        percentages(
            Map.of(Outcome.SUCCESS, 58L, Outcome.PARTIAL, 6L, Outcome.FAILED_ROLLED_BACK, 4L)));
  }

  @Test
  void withoutResultsThereAreNoBars() {
    assertEquals(
        List.of(0L, 0L, 0L),
        percentages(
            Map.of(Outcome.SUCCESS, 0L, Outcome.PARTIAL, 0L, Outcome.FAILED_ROLLED_BACK, 0L)));
  }

  private static List<Long> percentages(Map<Outcome, Long> counts) {
    return DashboardController.outcomeBars(counts).stream()
        .map(DashboardController.OutcomeBar::percent)
        .toList();
  }
}
