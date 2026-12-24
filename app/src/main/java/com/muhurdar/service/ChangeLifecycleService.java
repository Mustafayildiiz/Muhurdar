package com.muhurdar.service;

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
import com.muhurdar.repository.ApprovalStepRepository;
import java.time.Clock;
import java.time.Instant;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * What the requester does with a record besides editing and submitting it: cancel, start, record
 * the result and close (docs/02, "Durum akışı").
 */
@Service
public class ChangeLifecycleService {

  private final CurrentUser currentUser;
  private final ChangeService changeService;
  private final ChangeTransitions transitions;
  private final ApprovalStepRepository stepRepository;
  private final AuditService auditService;
  private final ApplicationEventPublisher eventPublisher;
  private final Clock clock;

  public ChangeLifecycleService(
      CurrentUser currentUser,
      ChangeService changeService,
      ChangeTransitions transitions,
      ApprovalStepRepository stepRepository,
      AuditService auditService,
      ApplicationEventPublisher eventPublisher,
      Clock clock) {
    this.currentUser = currentUser;
    this.changeService = changeService;
    this.transitions = transitions;
    this.stepRepository = stepRepository;
    this.auditService = auditService;
    this.eventPublisher = eventPublisher;
    this.clock = clock;
  }

  /** Cancels a record whose implementation has not started; its open steps become void. */
  @Transactional
  public ChangeDetail cancel(Long id, CancelRequest request) {
    Change change =
        changeService.lockForRequester(id, currentUser.require(), ErrorCode.CANCEL_FORBIDDEN);
    ChangeStatus from = change.getStatus();
    switch (from) {
      case DRAFT, PENDING_APPROVAL, APPROVED -> {}
      default -> throw new BusinessException(ErrorCode.INVALID_STATE_TRANSITION);
    }
    ChangeService.requireVersion(change, request.version());
    Instant now = clock.instant();
    change.setStatus(ChangeStatus.CANCELLED);
    change.setCancelledAt(now);
    List<ApprovalStep> open =
        stepsOf(change).stream().filter(step -> step.getDecision() == Decision.PENDING).toList();
    transitions.storeVoiding(change, open, now);
    Map<String, Object> cancelled = new LinkedHashMap<>();
    cancelled.put("fromStatus", from.name());
    cancelled.put("reason", ChangeService.textOf(request.reason()));
    auditService.record(
        AuditAction.CHANGE_CANCELLED, ChangeService.ENTITY_TYPE, id, null, cancelled);
    eventPublisher.publishEvent(
        new ChangeCancelledEvent(id, open.isEmpty() ? null : open.getFirst().getId()));
    return changeService.detail(id);
  }

  /** Starts the implementation of a system change; it may begin before the planned date. */
  @Transactional
  public ChangeDetail start(Long id, Long version) {
    Change change = changeService.lockForRequester(id, currentUser.require());
    if (change.getType() != ChangeType.SYSTEM_CHANGE) {
      throw new BusinessException(ErrorCode.INVALID_STATE_TRANSITION);
    }
    switch (change.getStatus()) {
      case DRAFT, PENDING_APPROVAL -> throw new BusinessException(ErrorCode.APPROVALS_INCOMPLETE);
      case APPROVED -> requireAllApproved(change);
      default -> throw new BusinessException(ErrorCode.INVALID_STATE_TRANSITION);
    }
    ChangeService.requireVersion(change, version);
    change.setStatus(ChangeStatus.IN_PROGRESS);
    transitions.store(change, clock.instant());
    auditService.record(AuditAction.CHANGE_STARTED, ChangeService.ENTITY_TYPE, id, null, null);
    return changeService.detail(id);
  }

  /** Records how the implementation ended. */
  @Transactional
  public ChangeDetail recordResult(Long id, ResultRequest request) {
    Change change = changeService.lockForRequester(id, currentUser.require());
    if (change.getStatus() != ChangeStatus.IN_PROGRESS) {
      throw new BusinessException(ErrorCode.INVALID_STATE_TRANSITION);
    }
    ChangeService.requireVersion(change, request.version());
    String note = ChangeService.textOf(request.resultNote());
    requireOutcome(request.outcome(), note);
    change.setOutcome(request.outcome());
    change.setResultNote(note);
    change.setStatus(ChangeStatus.IMPLEMENTED);
    transitions.store(change, clock.instant());
    auditService.record(
        AuditAction.RESULT_RECORDED,
        ChangeService.ENTITY_TYPE,
        id,
        null,
        Map.of("outcome", request.outcome().name(), "resultNote", note));
    return changeService.detail(id);
  }

  /** Closes a record whose result is known; after that nobody can change it. */
  @Transactional
  public ChangeDetail close(Long id, Long version) {
    Change change = changeService.lockForRequester(id, currentUser.require());
    switch (change.getStatus()) {
      case IN_PROGRESS, IMPLEMENTED ->
          requireOutcome(change.getOutcome(), ChangeService.textOf(change.getResultNote()));
      default -> throw new BusinessException(ErrorCode.INVALID_STATE_TRANSITION);
    }
    ChangeService.requireVersion(change, version);
    change.setStatus(ChangeStatus.CLOSED);
    transitions.store(change, clock.instant());
    auditService.record(AuditAction.CHANGE_CLOSED, ChangeService.ENTITY_TYPE, id, null, null);
    return changeService.detail(id);
  }

  /** R3; the status alone already says so, this guards against a broken chain. */
  private void requireAllApproved(Change change) {
    List<ApprovalStep> steps = stepsOf(change);
    if (steps.isEmpty()
        || steps.stream().anyMatch(step -> step.getDecision() != Decision.APPROVED)) {
      throw new BusinessException(ErrorCode.APPROVALS_INCOMPLETE);
    }
  }

  /** R6. */
  private static void requireOutcome(Outcome outcome, String note) {
    List<FieldValidationError> missing = new ArrayList<>();
    if (outcome == null) {
      missing.add(new FieldValidationError("outcome", "NOT_NULL"));
    }
    if (note == null) {
      missing.add(new FieldValidationError("resultNote", "NOT_BLANK"));
    }
    if (!missing.isEmpty()) {
      throw new MissingFieldsException(ErrorCode.OUTCOME_REQUIRED, missing);
    }
  }

  /** The steps of the present revision. */
  private List<ApprovalStep> stepsOf(Change change) {
    return stepRepository.findByChangeIdAndRevisionOrderByStepOrderAsc(
        change.getId(), change.getRevision());
  }
}
