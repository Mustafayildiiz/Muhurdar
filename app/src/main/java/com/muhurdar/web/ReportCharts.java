package com.muhurdar.web;

import com.muhurdar.dto.ReportDetails.MonthlyAverage;
import com.muhurdar.model.Outcome;
import java.time.YearMonth;
import java.time.temporal.ChronoUnit;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.stream.Collectors;
import java.util.stream.LongStream;
import java.util.stream.Stream;

/**
 * Geometry of the charts on the report page. Across, a chart is as wide as its card, so positions
 * are percentages; down, they are pixels from the top.
 */
final class ReportCharts {

  /** Where zero is. */
  static final double BASELINE = 154;

  /** Height of the largest value; its number still fits above it. */
  static final double LARGEST = 130;

  static final int MAX_MONTHS = 12;

  private static final double BAR_WIDTH = 18;
  private static final double HOURS_PER_DAY = 24;

  /** Bar of an outcome. */
  public record Bar(
      String slug, ChangeLabel label, long records, String x, String center, double y) {}

  /** Average of a month; the months in between without approved records have no value. */
  public record Point(YearMonth month, Double value, String x, Double y) {}

  /** Line from one value to the next. */
  public record Segment(String x1, double y1, String x2, double y2) {}

  /**
   * Trend of the approval time.
   *
   * @param shortened there are more months than the chart shows
   */
  public record Trend(List<Point> points, List<Segment> segments, boolean shortened) {}

  private ReportCharts() {}

  static List<Bar> bars(Map<Outcome, Long> counts) {
    List<Outcome> outcomes = List.of(Outcome.SUCCESS, Outcome.PARTIAL, Outcome.FAILED_ROLLED_BACK);
    long largest = Math.max(1, counts.values().stream().mapToLong(Long::longValue).max().orElse(0));
    List<Bar> bars = new ArrayList<>();
    for (Outcome outcome : outcomes) {
      double center = centerOf(bars.size(), outcomes.size());
      ChangeLabel label = ChangeLabel.of(outcome);
      long records = counts.get(outcome);
      bars.add(
          new Bar(
              label.style().substring("badge-outcome-".length()),
              label,
              records,
              percent(center - BAR_WIDTH / 2),
              percent(center),
              heightOf(records, largest)));
    }
    return bars;
  }

  /** The last months up to the latest one with a value. */
  static Trend trend(List<MonthlyAverage> averages, boolean inDays) {
    if (averages.isEmpty()) {
      return new Trend(List.of(), List.of(), false);
    }
    YearMonth last = averages.getLast().month();
    YearMonth earliest = last.minusMonths(MAX_MONTHS - 1L);
    List<MonthlyAverage> shown =
        averages.stream().filter(average -> !average.month().isBefore(earliest)).toList();
    Map<YearMonth, Double> values =
        shown.stream()
            .collect(
                Collectors.toMap(
                    MonthlyAverage::month,
                    average -> inDays ? average.hours() / HOURS_PER_DAY : average.hours()));
    double largest = values.values().stream().mapToDouble(Double::doubleValue).max().orElse(0);
    YearMonth first = shown.getFirst().month();
    int months = (int) first.until(last, ChronoUnit.MONTHS) + 1;
    List<Point> points =
        LongStream.range(0, months)
            .mapToObj(
                index -> {
                  Double value = values.get(first.plusMonths(index));
                  return new Point(
                      first.plusMonths(index),
                      value,
                      percent(centerOf(index, months)),
                      value == null ? null : heightOf(value, largest));
                })
            .toList();
    return new Trend(points, segmentsOf(points), shown.size() < averages.size());
  }

  private static List<Segment> segmentsOf(List<Point> points) {
    List<Point> valued = points.stream().filter(point -> point.value() != null).toList();
    return Stream.iterate(1, index -> index < valued.size(), index -> index + 1)
        .map(
            index -> {
              Point from = valued.get(index - 1);
              Point to = valued.get(index);
              return new Segment(from.x(), from.y(), to.x(), to.y());
            })
        .toList();
  }

  private static double heightOf(double value, double largest) {
    return largest == 0 ? BASELINE : BASELINE - LARGEST * value / largest;
  }

  private static double centerOf(long index, int columns) {
    return 100.0 * (index + 0.5) / columns;
  }

  /** Locale.ROOT: a decimal comma would not be a number in the attribute. */
  private static String percent(double value) {
    return String.format(Locale.ROOT, "%.2f%%", value);
  }
}
