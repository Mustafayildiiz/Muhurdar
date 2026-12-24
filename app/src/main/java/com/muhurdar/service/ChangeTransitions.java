package com.muhurdar.service;

import com.muhurdar.model.ApprovalStep;
import com.muhurdar.model.AuditAction;
import com.muhurdar.model.Change;
import com.muhurdar.model.ChangeStatus;
import com.muhurdar.model.Decision;
import com.muhurdar.repository.ChangeRepository;
import java.time.Instant;
import java.util.List;
import java.util.Map;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.stereotype.Component;

/** Steps that several actions on a locked record have in common; who may act is checked before. */
@Component
class ChangeTransitions {

  static final String STEP_ENTITY_TYPE = "APPROVAL_STEP";
  static final String CHANGE_ID = "changeId";

  private final ChangeRepository changeRepository;
  private final AuditService auditService;
  private final ApplicationEventPublisher eventPublisher;

  ChangeTransitions(
      ChangeRepository changeRepository,
      AuditService auditService,
      ApplicationEventPublisher eventPublisher) {
    this.changeRepository = changeRepository;
    this.auditService = auditService;
    this.eventPublisher = eventPublisher;
  }

  void store(Change change, Instant now) {
    // Also raises the version of the record when only a step or the detail row has changed.
    change.setUpdatedAt(now);
    changeRepository.saveAndFlush(change);
  }

  /**
   * Stores a record that is no longer waiting for approval.
   *
   * @param open the steps nobody will decide any more
   */
  void storeVoiding(Change change, List<ApprovalStep> open, Instant now) {
    for (ApprovalStep step : open) {
      step.setDecision(Decision.VOID);
      step.setDecidedAt(now);
    }
    store(change, now);
    if (!open.isEmpty()) {
      // One event for several steps, so it names them in its value and not as its entity.
      auditService.record(
          AuditAction.STEPS_VOIDED,
          STEP_ENTITY_TYPE,
          null,
          null,
          Map.of(
              CHANGE_ID,
              change.getId(),
              "stepIds",
              open.stream().map(ApprovalStep::getId).toList()));
    }
  }

  /**
   * Makes a record the draft of a new revision, for which none of the present steps counts (R4).
   */
  void returnToDraft(
      Change change,
      List<ApprovalStep> open,
      ChangeReturnedToDraftEvent.Reason reason,
      Instant now) {
    change.setRevision(change.getRevision() + 1);
    change.setStatus(ChangeStatus.DRAFT);
    storeVoiding(change, open, now);
    auditService.record(
        AuditAction.CHANGE_RETURNED_TO_DRAFT,
        ChangeService.ENTITY_TYPE,
        change.getId(),
        null,
        Map.of("reason", reason.name(), "newRevision", change.getRevision()));
    eventPublisher.publishEvent(new ChangeReturnedToDraftEvent(change.getId(), reason));
  }
}
