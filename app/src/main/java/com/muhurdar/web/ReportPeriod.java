package com.muhurdar.web;

import java.time.LocalDate;
import org.springframework.format.annotation.DateTimeFormat;

/** First and last day of a report as they appear in the address; both may be missing. */
public record ReportPeriod(
    @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate from,
    @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate to) {

  /** The start of the page: the month of the last day and the five before it. */
  private static final int EARLIER_MONTHS = 5;

  ReportPeriod withDefaults(LocalDate today) {
    LocalDate last = to == null ? today : to;
    LocalDate first = from == null ? last.withDayOfMonth(1).minusMonths(EARLIER_MONTHS) : from;
    return new ReportPeriod(first, last);
  }
}
