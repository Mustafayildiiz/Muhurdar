package com.muhurdar.service;

import com.muhurdar.core.clock.ClockConfig;
import com.muhurdar.core.security.CurrentUser;
import com.muhurdar.dto.ApprovalPeriod;
import com.muhurdar.dto.DecisionCount;
import com.muhurdar.dto.OutcomeCount;
import com.muhurdar.dto.ReportDetails;
import com.muhurdar.dto.ReportDetails.MonthlyAverage;
import com.muhurdar.dto.ReportSummary;
import com.muhurdar.dto.StatusCount;
import com.muhurdar.model.ChangeStatus;
import com.muhurdar.model.Decision;
import com.muhurdar.model.Outcome;
import com.muhurdar.model.Role;
import com.muhurdar.repository.ReportRepository;
import java.time.Duration;
import java.time.Instant;
import java.time.LocalDate;
import java.time.YearMonth;
import java.util.EnumMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.TreeMap;
import java.util.stream.Collectors;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * Reports about the records created in a period (docs/modules/reporting.md). The numbers and the
 * CSV file are about the same records; both days belong to the period, a missing one leaves it
 * open.
 */
@Service
public class ReportService {

  private static final double SECONDS_PER_HOUR = Duration.ofHours(1).toSeconds();
  private static final LocalDate FIRST_DAY = LocalDate.of(1, 1, 1);
  private static final LocalDate LAST_DAY = LocalDate.of(9999, 12, 31);

  private record Period(Instant start, Instant end) {}

  private final CurrentUser currentUser;
  private final ReportRepository reportRepository;
  private final ChangeCsvWriter csvWriter;

  public ReportService(
      CurrentUser currentUser, ReportRepository reportRepository, ChangeCsvWriter csvWriter) {
    this.currentUser = currentUser;
    this.reportRepository = reportRepository;
    this.csvWriter = csvWriter;
  }

  @Transactional(readOnly = true)
  public ReportSummary summary(LocalDate from, LocalDate to) {
    return details(from, to).summary();
  }

  @Transactional(readOnly = true)
  public ReportDetails details(LocalDate from, LocalDate to) {
    requireReader();
    Period period = periodOf(from, to);
    Map<Decision, Long> decisions = decisionsOf(period);
    long approvals = decisions.getOrDefault(Decision.APPROVED, 0L);
    long rejections = decisions.getOrDefault(Decision.REJECTED, 0L);
    List<ApprovalPeriod> approved =
        reportRepository.findApprovalPeriods(period.start(), period.end());
    return new ReportDetails(
        new ReportSummary(
            approved.isEmpty() ? null : averageHours(approved),
            approvals + rejections == 0 ? null : (double) rejections / (approvals + rejections),
            outcomesOf(period),
            statusesOf(period)),
        approvals,
        rejections,
        trendOf(approved));
  }

  /** The records of the period as a CSV file with texts in the given language. */
  @Transactional(readOnly = true)
  public String changesCsv(LocalDate from, LocalDate to, Locale locale) {
    requireReader();
    Period period = periodOf(from, to);
    return csvWriter.write(reportRepository.findRecords(period.start(), period.end()), locale);
  }

  /** They see every record, so the reports do not have to leave any out (docs/06). */
  private void requireReader() {
    currentUser.requireAnyRole(Role.SECURITY, Role.AUDITOR);
  }

  private static Period periodOf(LocalDate from, LocalDate to) {
    return new Period(
        ChangeService.startOf("from", from == null ? FIRST_DAY : from, 0),
        ChangeService.startOf("to", to == null ? LAST_DAY : to, 1));
  }

  private Map<Decision, Long> decisionsOf(Period period) {
    return reportRepository.countDecisions(period.start(), period.end()).stream()
        .collect(Collectors.toMap(DecisionCount::decision, DecisionCount::steps));
  }

  private Map<Outcome, Long> outcomesOf(Period period) {
    Map<Outcome, Long> counts = new EnumMap<>(Outcome.class);
    for (Outcome outcome : Outcome.values()) {
      counts.put(outcome, 0L);
    }
    for (OutcomeCount count : reportRepository.countByOutcome(period.start(), period.end())) {
      counts.put(count.outcome(), count.records());
    }
    return counts;
  }

  private Map<ChangeStatus, Long> statusesOf(Period period) {
    Map<ChangeStatus, Long> counts = new EnumMap<>(ChangeStatus.class);
    for (ChangeStatus status : ChangeStatus.values()) {
      counts.put(status, 0L);
    }
    for (StatusCount count : reportRepository.countByStatus(period.start(), period.end())) {
      counts.put(count.status(), count.records());
    }
    return counts;
  }

  /** By the month of the creation, like the period; a month never leaves it. */
  private static List<MonthlyAverage> trendOf(List<ApprovalPeriod> approved) {
    return approved.stream()
        .collect(
            Collectors.groupingBy(
                record -> YearMonth.from(record.createdAt().atZone(ClockConfig.ISTANBUL_ZONE)),
                TreeMap::new,
                Collectors.toList()))
        .entrySet()
        .stream()
        .map(month -> new MonthlyAverage(month.getKey(), averageHours(month.getValue())))
        .toList();
  }

  private static double averageHours(List<ApprovalPeriod> approved) {
    return approved.stream()
            .mapToLong(
                record -> Duration.between(record.submittedAt(), record.approvedAt()).toSeconds())
            .average()
            .orElseThrow()
        / SECONDS_PER_HOUR;
  }
}
