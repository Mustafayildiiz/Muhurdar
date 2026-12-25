package com.muhurdar.service;

import static org.junit.jupiter.api.Assertions.assertAll;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

import com.muhurdar.core.exception.BusinessException;
import com.muhurdar.core.exception.ErrorCode;
import com.muhurdar.core.exception.InvalidFieldException;
import com.muhurdar.core.security.CurrentUser;
import com.muhurdar.dto.ApprovalPeriod;
import com.muhurdar.dto.DecisionCount;
import com.muhurdar.dto.OutcomeCount;
import com.muhurdar.dto.ReportDetails;
import com.muhurdar.dto.ReportDetails.MonthlyAverage;
import com.muhurdar.dto.StatusCount;
import com.muhurdar.model.ChangeStatus;
import com.muhurdar.model.Decision;
import com.muhurdar.model.Outcome;
import com.muhurdar.model.Role;
import com.muhurdar.repository.ReportRepository;
import java.time.Instant;
import java.time.LocalDate;
import java.time.YearMonth;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

@ExtendWith(MockitoExtension.class)
class ReportServiceTest {

  private static final LocalDate FROM = LocalDate.of(2026, 11, 1);
  private static final LocalDate TO = LocalDate.of(2026, 11, 30);
  private static final Instant START = Instant.parse("2026-10-31T21:00:00Z");
  private static final Instant END = Instant.parse("2026-11-30T21:00:00Z");

  @Mock private CurrentUser currentUser;
  @Mock private ReportRepository reportRepository;
  @Mock private ChangeCsvWriter csvWriter;

  @InjectMocks private ReportService service;

  @Test
  void numbersComeFromTheRecordsOfThePeriod() {
    when(reportRepository.countDecisions(START, END))
        .thenReturn(
            List.of(
                new DecisionCount(Decision.APPROVED, 3), new DecisionCount(Decision.REJECTED, 1)));
    when(reportRepository.countByOutcome(START, END))
        .thenReturn(List.of(new OutcomeCount(Outcome.PARTIAL, 2)));
    when(reportRepository.countByStatus(START, END))
        .thenReturn(List.of(new StatusCount(ChangeStatus.CLOSED, 5)));
    when(reportRepository.findApprovalPeriods(START, END))
        .thenReturn(List.of(approved("2026-11-02T09:00:00Z", 2), approved(END.toString(), 5)));

    ReportDetails details = service.details(FROM, TO);

    assertAll(
        () -> assertEquals(3, details.approvals()),
        () -> assertEquals(1, details.rejections()),
        () -> assertEquals(0.25, details.summary().rejectionRate()),
        () -> assertEquals(3.5, details.summary().avgApprovalHours()),
        () ->
            assertEquals(
                Map.of(Outcome.SUCCESS, 0L, Outcome.PARTIAL, 2L, Outcome.FAILED_ROLLED_BACK, 0L),
                details.summary().outcomeCounts()),
        () -> assertEquals(ChangeStatus.values().length, details.summary().byStatus().size()),
        () -> assertEquals(5, details.summary().byStatus().get(ChangeStatus.CLOSED)),
        () -> assertEquals(0, details.summary().byStatus().get(ChangeStatus.DRAFT)));
  }

  /** The last one was created in December for people in Istanbul, but not in UTC. */
  @Test
  void trendHasTheAverageOfEveryMonthInIstanbul() {
    when(reportRepository.findApprovalPeriods(any(), any()))
        .thenReturn(
            List.of(
                approved("2026-09-10T09:00:00Z", 10),
                approved("2026-11-02T09:00:00Z", 2),
                approved("2026-11-30T20:59:59Z", 4),
                approved("2026-11-30T21:00:00Z", 7)));

    assertEquals(
        List.of(
            new MonthlyAverage(YearMonth.of(2026, 9), 10),
            new MonthlyAverage(YearMonth.of(2026, 11), 3),
            new MonthlyAverage(YearMonth.of(2026, 12), 7)),
        service.details(null, null).approvalTrend());
  }

  @Test
  void withoutDecisionsThereIsNoAverageAndNoRate() {
    ReportDetails details = service.details(FROM, TO);

    assertNull(details.summary().avgApprovalHours());
    assertNull(details.summary().rejectionRate());
    assertEquals(List.of(), details.approvalTrend());
  }

  @Test
  void fileIsAboutTheSamePeriod() {
    when(csvWriter.write(List.of(), Locale.ENGLISH)).thenReturn("file");

    assertEquals("file", service.changesCsv(FROM, TO, Locale.ENGLISH));
    verify(reportRepository).findRecords(START, END);
  }

  @Test
  void impossibleYearIsAnInvalidField() {
    LocalDate tooLate = LocalDate.of(10_000, 1, 1);

    assertThrows(InvalidFieldException.class, () -> service.summary(tooLate, null));
    assertThrows(
        InvalidFieldException.class, () -> service.changesCsv(null, tooLate, Locale.ENGLISH));
  }

  @Test
  void otherRolesGetNothing() {
    doThrow(new BusinessException(ErrorCode.ACCESS_DENIED))
        .when(currentUser)
        .requireAnyRole(Role.SECURITY, Role.AUDITOR);

    assertThrows(BusinessException.class, () -> service.summary(FROM, TO));
    assertThrows(BusinessException.class, () -> service.changesCsv(FROM, TO, Locale.ENGLISH));
    verifyNoInteractions(reportRepository, csvWriter);
  }

  private static ApprovalPeriod approved(String created, int hours) {
    Instant submitted = Instant.parse(created).plusSeconds(86_400);
    return new ApprovalPeriod(
        Instant.parse(created), submitted, submitted.plusSeconds(hours * 3600L));
  }
}
