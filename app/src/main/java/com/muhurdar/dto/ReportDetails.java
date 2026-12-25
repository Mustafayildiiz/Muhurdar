package com.muhurdar.dto;

import java.time.YearMonth;
import java.util.List;

/**
 * The summary of a period with the numbers behind it, for the report page.
 *
 * @param approvals number of steps that were approved
 * @param rejections number of steps that were rejected
 * @param approvalTrend average for every month in which approved records were created, oldest first
 */
public record ReportDetails(
    ReportSummary summary, long approvals, long rejections, List<MonthlyAverage> approvalTrend) {

  /** Average time from the submission to the last approval of the records of a month. */
  public record MonthlyAverage(YearMonth month, double hours) {}
}
