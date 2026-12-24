package com.muhurdar.service;

import static org.junit.jupiter.api.Assertions.assertAll;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.verifyNoMoreInteractions;
import static org.mockito.Mockito.when;

import com.muhurdar.core.exception.BusinessException;
import com.muhurdar.core.exception.ErrorCode;
import com.muhurdar.core.exception.FieldValidationError;
import com.muhurdar.core.exception.MissingFieldsException;
import com.muhurdar.core.security.CurrentUser;
import com.muhurdar.dto.CancelRequest;
import com.muhurdar.dto.ChangeDetail;
import com.muhurdar.dto.ResultRequest;
import com.muhurdar.model.ApprovalStep;
import com.muhurdar.model.AuditAction;
import com.muhurdar.model.Change;
import com.muhurdar.model.ChangeStatus;
import com.muhurdar.model.ChangeType;
import com.muhurdar.model.Decision;
import com.muhurdar.model.Outcome;
import com.muhurdar.model.User;
import com.muhurdar.repository.ApprovalStepRepository;
import com.muhurdar.repository.ChangeRepository;
import com.muhurdar.support.MutableClock;
import java.time.Instant;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.function.Executable;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.EnumSource;
import org.springframework.context.ApplicationEventPublisher;

class ChangeLifecycleServiceTest {

  private static final Instant NOW = Instant.parse("2026-12-23T09:00:00Z");
  private static final Instant EARLIER = Instant.parse("2026-12-22T09:00:00Z");
  private static final Long ID = 7L;
  private static final Long VERSION = 3L;

  private final CurrentUser currentUser = mock(CurrentUser.class);
  private final ChangeService changeService = mock(ChangeService.class);
  private final ChangeRepository changeRepository = mock(ChangeRepository.class);
  private final ApprovalStepRepository stepRepository = mock(ApprovalStepRepository.class);
  private final AuditService auditService = mock(AuditService.class);
  private final ApplicationEventPublisher eventPublisher = mock(ApplicationEventPublisher.class);
  private final ChangeLifecycleService service =
      new ChangeLifecycleService(
          currentUser,
          changeService,
          new ChangeTransitions(changeRepository, auditService, eventPublisher),
          stepRepository,
          auditService,
          eventPublisher,
          new MutableClock(NOW));

  private final User requester = new User();
  private final Change change = new Change();
  private final ApprovalStep first = step(31L);
  private final ApprovalStep second = step(32L);
  private final ChangeDetail expected = mock(ChangeDetail.class);

  @BeforeEach
  void prepare() {
    change.setId(ID);
    change.setType(ChangeType.SYSTEM_CHANGE);
    change.setRequester(requester);
    change.setRevision(2);
    change.setVersion(VERSION);
    when(currentUser.require()).thenReturn(requester);
    when(changeService.lockForRequester(ID, requester)).thenReturn(change);
    when(changeService.lockForRequester(ID, requester, ErrorCode.CANCEL_FORBIDDEN))
        .thenReturn(change);
    when(stepRepository.findByChangeIdAndRevisionOrderByStepOrderAsc(ID, 2))
        .thenReturn(List.of(first, second));
    when(changeService.detail(ID)).thenReturn(expected);
  }

  @Test
  @Tag("R7")
  void cancellingVoidsTheOpenSteps() {
    change.setStatus(ChangeStatus.PENDING_APPROVAL);
    approve(first);

    assertSame(expected, service.cancel(ID, new CancelRequest(VERSION, " Vazgeçildi\r\n")));

    assertAll(
        () -> assertEquals(ChangeStatus.CANCELLED, change.getStatus()),
        () -> assertEquals(NOW, change.getCancelledAt()),
        () -> assertEquals(NOW, change.getUpdatedAt()),
        () -> assertEquals(2, change.getRevision()),
        () -> assertEquals(Decision.APPROVED, first.getDecision()),
        () -> assertEquals(EARLIER, first.getDecidedAt()),
        () -> assertEquals(Decision.VOID, second.getDecision()),
        () -> assertEquals(NOW, second.getDecidedAt()));
    verify(changeRepository).saveAndFlush(change);
    verify(auditService)
        .record(
            AuditAction.STEPS_VOIDED,
            "APPROVAL_STEP",
            null,
            null,
            Map.of("changeId", ID, "stepIds", List.of(32L)));
    verify(auditService)
        .record(
            AuditAction.CHANGE_CANCELLED,
            "CHANGE",
            ID,
            null,
            Map.of("fromStatus", "PENDING_APPROVAL", "reason", "Vazgeçildi"));
    verifyNoMoreInteractions(auditService);
    verify(eventPublisher).publishEvent(new ChangeCancelledEvent(ID, 32L));
  }

  @ParameterizedTest
  @EnumSource(names = {"DRAFT", "APPROVED"})
  void cancellingWithoutOpenStepsVoidsNone(ChangeStatus status) {
    change.setStatus(status);
    approve(first);
    approve(second);

    service.cancel(ID, new CancelRequest(VERSION, " "));

    assertEquals(ChangeStatus.CANCELLED, change.getStatus());
    assertEquals(Decision.APPROVED, second.getDecision());
    Map<String, Object> cancelled = new HashMap<>();
    cancelled.put("fromStatus", status.name());
    cancelled.put("reason", null);
    verify(auditService).record(AuditAction.CHANGE_CANCELLED, "CHANGE", ID, null, cancelled);
    verifyNoMoreInteractions(auditService);
    verify(eventPublisher).publishEvent(new ChangeCancelledEvent(ID, null));
  }

  @Test
  @Tag("R3")
  @Tag("R7")
  void approvedChangeIsStarted() {
    change.setStatus(ChangeStatus.APPROVED);
    approve(first);
    approve(second);

    assertSame(expected, service.start(ID, VERSION));

    assertEquals(ChangeStatus.IN_PROGRESS, change.getStatus());
    assertEquals(NOW, change.getUpdatedAt());
    verify(auditService).record(AuditAction.CHANGE_STARTED, "CHANGE", ID, null, null);
  }

  @Test
  @Tag("R3")
  void nothingStartsWhileAnApprovalIsMissing() {
    change.setStatus(ChangeStatus.APPROVED);
    approve(first);
    assertRejected(ErrorCode.APPROVALS_INCOMPLETE, () -> service.start(ID, VERSION));

    when(stepRepository.findByChangeIdAndRevisionOrderByStepOrderAsc(ID, 2)).thenReturn(List.of());
    assertRejected(ErrorCode.APPROVALS_INCOMPLETE, () -> service.start(ID, VERSION));
  }

  @ParameterizedTest
  @EnumSource(names = {"ACCESS_REQUEST", "ACCESS_REVOKE"})
  void onlySystemChangesAreStarted(ChangeType type) {
    change.setType(type);
    change.setStatus(ChangeStatus.APPROVED);
    approve(first);
    approve(second);

    assertRejected(ErrorCode.INVALID_STATE_TRANSITION, () -> service.start(ID, VERSION));
  }

  @ParameterizedTest
  @EnumSource(Outcome.class)
  @Tag("R6")
  @Tag("R7")
  void resultIsRecorded(Outcome outcome) {
    change.setStatus(ChangeStatus.IN_PROGRESS);

    assertSame(expected, service.recordResult(ID, result(outcome, " Bitti\r\n")));

    assertEquals(ChangeStatus.IMPLEMENTED, change.getStatus());
    assertEquals(outcome, change.getOutcome());
    assertEquals("Bitti", change.getResultNote());
    verify(auditService)
        .record(
            AuditAction.RESULT_RECORDED,
            "CHANGE",
            ID,
            null,
            Map.of("outcome", outcome.name(), "resultNote", "Bitti"));
  }

  @Test
  @Tag("R6")
  void resultNeedsAnOutcomeAndANote() {
    change.setStatus(ChangeStatus.IN_PROGRESS);
    FieldValidationError noOutcome = new FieldValidationError("outcome", "NOT_NULL");
    FieldValidationError noNote = new FieldValidationError("resultNote", "NOT_BLANK");

    assertMissing(List.of(noOutcome), () -> service.recordResult(ID, result(null, "Bitti")));
    assertMissing(List.of(noNote), () -> service.recordResult(ID, result(Outcome.SUCCESS, " \n")));
    assertMissing(List.of(noOutcome, noNote), () -> service.recordResult(ID, result(null, null)));
    assertNull(change.getOutcome());
    assertEquals(ChangeStatus.IN_PROGRESS, change.getStatus());
  }

  @Test
  @Tag("R6")
  @Tag("R7")
  void recordWithAResultIsClosed() {
    change.setStatus(ChangeStatus.IMPLEMENTED);
    change.setOutcome(Outcome.PARTIAL);
    change.setResultNote("Yarısı bitti");

    assertSame(expected, service.close(ID, VERSION));

    assertEquals(ChangeStatus.CLOSED, change.getStatus());
    verify(auditService).record(AuditAction.CHANGE_CLOSED, "CHANGE", ID, null, null);
  }

  @Test
  @Tag("R6")
  void nothingIsClosedWithoutAResult() {
    change.setStatus(ChangeStatus.IN_PROGRESS);
    assertRejected(ErrorCode.OUTCOME_REQUIRED, () -> service.close(ID, VERSION));

    change.setStatus(ChangeStatus.IMPLEMENTED);
    change.setOutcome(Outcome.SUCCESS);
    assertRejected(ErrorCode.OUTCOME_REQUIRED, () -> service.close(ID, VERSION));
  }

  @ParameterizedTest
  @CsvSource({
    "DRAFT, , APPROVALS_INCOMPLETE, INVALID_STATE_TRANSITION, INVALID_STATE_TRANSITION",
    "PENDING_APPROVAL, , APPROVALS_INCOMPLETE, INVALID_STATE_TRANSITION, INVALID_STATE_TRANSITION",
    "APPROVED, , , INVALID_STATE_TRANSITION, INVALID_STATE_TRANSITION",
    "IN_PROGRESS, INVALID_STATE_TRANSITION, INVALID_STATE_TRANSITION, , OUTCOME_REQUIRED",
    "IMPLEMENTED, INVALID_STATE_TRANSITION, INVALID_STATE_TRANSITION, INVALID_STATE_TRANSITION,",
    "CLOSED, INVALID_STATE_TRANSITION, INVALID_STATE_TRANSITION, INVALID_STATE_TRANSITION,"
        + " INVALID_STATE_TRANSITION",
    "CANCELLED, INVALID_STATE_TRANSITION, INVALID_STATE_TRANSITION, INVALID_STATE_TRANSITION,"
        + " INVALID_STATE_TRANSITION"
  })
  void forbiddenTransitionsChangeNothing(
      ChangeStatus status, ErrorCode cancel, ErrorCode start, ErrorCode result, ErrorCode close) {
    change.setStatus(status);

    refuses(cancel, () -> service.cancel(ID, new CancelRequest(VERSION, null)));
    refuses(start, () -> service.start(ID, VERSION));
    refuses(result, () -> service.recordResult(ID, result(Outcome.SUCCESS, "Bitti")));
    refuses(close, () -> service.close(ID, VERSION));
    assertEquals(status, change.getStatus());
  }

  @Test
  void everyActionNeedsTheVersionTheUserHasSeen() {
    change.setStatus(ChangeStatus.APPROVED);
    approve(first);
    approve(second);
    assertRejected(
        ErrorCode.CONCURRENT_MODIFICATION, () -> service.cancel(ID, new CancelRequest(2L, null)));
    assertRejected(ErrorCode.CONCURRENT_MODIFICATION, () -> service.start(ID, 2L));

    change.setStatus(ChangeStatus.IN_PROGRESS);
    assertRejected(
        ErrorCode.CONCURRENT_MODIFICATION,
        () -> service.recordResult(ID, new ResultRequest(2L, null, null)));

    change.setStatus(ChangeStatus.IMPLEMENTED);
    change.setOutcome(Outcome.SUCCESS);
    change.setResultNote("Bitti");
    assertRejected(ErrorCode.CONCURRENT_MODIFICATION, () -> service.close(ID, 2L));
  }

  /**
   * @param code null when the transition is allowed
   */
  private void refuses(ErrorCode code, Executable action) {
    if (code != null) {
      assertRejected(code, action);
    }
  }

  private void assertRejected(ErrorCode code, Executable action) {
    assertEquals(code, assertThrows(BusinessException.class, action).getErrorCode());
    verifyNoInteractions(changeRepository, auditService);
  }

  private static void assertMissing(List<FieldValidationError> fields, Executable action) {
    MissingFieldsException exception = assertThrows(MissingFieldsException.class, action);
    assertEquals(ErrorCode.OUTCOME_REQUIRED, exception.getErrorCode());
    assertEquals(fields, exception.getFieldErrors());
  }

  private static ResultRequest result(Outcome outcome, String note) {
    return new ResultRequest(VERSION, outcome, note);
  }

  private static void approve(ApprovalStep step) {
    step.setDecision(Decision.APPROVED);
    step.setDecidedAt(EARLIER);
  }

  private static ApprovalStep step(Long id) {
    ApprovalStep step = new ApprovalStep();
    step.setId(id);
    step.setRevision(2);
    return step;
  }
}
