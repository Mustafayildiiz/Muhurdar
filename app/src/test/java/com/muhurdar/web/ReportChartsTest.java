package com.muhurdar.web;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.muhurdar.dto.ReportDetails.MonthlyAverage;
import com.muhurdar.model.Outcome;
import com.muhurdar.web.ReportCharts.Bar;
import com.muhurdar.web.ReportCharts.Point;
import com.muhurdar.web.ReportCharts.Segment;
import com.muhurdar.web.ReportCharts.Trend;
import java.time.LocalDate;
import java.time.YearMonth;
import java.util.List;
import java.util.Map;
import java.util.stream.IntStream;
import org.junit.jupiter.api.Test;

class ReportChartsTest {

  private static final YearMonth JULY = YearMonth.of(2026, 7);

  @Test
  void largestOutcomeHasTheHighestBar() {
    List<Bar> bars =
        ReportCharts.bars(
            Map.of(Outcome.SUCCESS, 50L, Outcome.PARTIAL, 5L, Outcome.FAILED_ROLLED_BACK, 0L));

    assertEquals(List.of("success", "partial", "failed"), bars.stream().map(Bar::slug).toList());
    assertEquals(List.of(24.0, 141.0, 154.0), bars.stream().map(Bar::y).toList());
    assertEquals(List.of("7.67%", "41.00%", "74.33%"), bars.stream().map(Bar::x).toList());
    assertEquals("50.00%", bars.get(1).center());
  }

  @Test
  void withoutResultsEveryBarIsAtTheBaseline() {
    assertTrue(
        ReportCharts.bars(
                Map.of(Outcome.SUCCESS, 0L, Outcome.PARTIAL, 0L, Outcome.FAILED_ROLLED_BACK, 0L))
            .stream()
            .allMatch(bar -> bar.y() == ReportCharts.BASELINE));
  }

  @Test
  void monthWithoutAValueKeepsItsPlaceAndTheLinePassesIt() {
    Trend trend =
        ReportCharts.trend(
            List.of(new MonthlyAverage(JULY, 48), new MonthlyAverage(JULY.plusMonths(2), 24)),
            true);

    assertEquals(
        List.of(
            new Point(JULY, 2.0, "16.67%", 24.0),
            new Point(JULY.plusMonths(1), null, "50.00%", null),
            new Point(JULY.plusMonths(2), 1.0, "83.33%", 89.0)),
        trend.points());
    assertEquals(List.of(new Segment("16.67%", 24, "83.33%", 89)), trend.segments());
    assertFalse(trend.shortened());
  }

  @Test
  void onlyTheLastTwelveMonthsAreShown() {
    List<MonthlyAverage> averages =
        IntStream.range(0, 14)
            .mapToObj(index -> new MonthlyAverage(JULY.plusMonths(index), index))
            .toList();

    Trend trend = ReportCharts.trend(averages, false);

    assertEquals(12, trend.points().size());
    assertEquals(JULY.plusMonths(2), trend.points().getFirst().month());
    assertEquals(13.0, trend.points().getLast().value());
    assertTrue(trend.shortened());
  }

  @Test
  void approvalsWithoutAnyWaitingStayAtTheBaseline() {
    Trend trend = ReportCharts.trend(List.of(new MonthlyAverage(JULY, 0)), false);

    assertEquals(ReportCharts.BASELINE, trend.points().getFirst().y());
    assertTrue(trend.segments().isEmpty());
    assertTrue(ReportCharts.trend(List.of(), false).points().isEmpty());
  }

  @Test
  void pageStartsWithTheLastSixMonths() {
    LocalDate today = LocalDate.of(2026, 12, 25);
    LocalDate day = LocalDate.of(2026, 3, 31);

    assertEquals(
        new ReportPeriod(LocalDate.of(2026, 7, 1), today),
        new ReportPeriod(null, null).withDefaults(today));
    assertEquals(
        new ReportPeriod(LocalDate.of(2025, 10, 1), day),
        new ReportPeriod(null, day).withDefaults(today));
    assertEquals(new ReportPeriod(day, today), new ReportPeriod(day, null).withDefaults(today));
    assertNull(new ReportPeriod(null, null).from());
  }
}
