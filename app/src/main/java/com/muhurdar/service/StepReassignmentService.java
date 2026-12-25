package com.muhurdar.service;

import com.muhurdar.core.exception.BusinessException;
import com.muhurdar.core.exception.ErrorCode;
import com.muhurdar.model.AccessRequestDetail;
import com.muhurdar.model.ApprovalStep;
import com.muhurdar.model.AuditAction;
import com.muhurdar.model.Change;
import com.muhurdar.model.ChangeStatus;
import com.muhurdar.model.ChangeType;
import com.muhurdar.model.Decision;
import com.muhurdar.model.TargetSystem;
import com.muhurdar.model.User;
import com.muhurdar.repository.AccessRequestDetailRepository;
import com.muhurdar.repository.ApprovalStepRepository;
import com.muhurdar.repository.ChangeRepository;
import com.muhurdar.repository.SystemChangeDetailRepository;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.context.event.EventListener;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

/** Gives the open steps of a deactivated approver to somebody else (docs/02). */
@Service
public class StepReassignmentService {

  private final ChangeRepository changeRepository;
  private final ApprovalStepRepository stepRepository;
  private final SystemChangeDetailRepository systemChangeRepository;
  private final AccessRequestDetailRepository accessRequestRepository;
  private final ApproverResolver approverResolver;
  private final AuditService auditService;
  private final ApplicationEventPublisher eventPublisher;

  public StepReassignmentService(
      ChangeRepository changeRepository,
      ApprovalStepRepository stepRepository,
      SystemChangeDetailRepository systemChangeRepository,
      AccessRequestDetailRepository accessRequestRepository,
      ApproverResolver approverResolver,
      AuditService auditService,
      ApplicationEventPublisher eventPublisher) {
    this.changeRepository = changeRepository;
    this.stepRepository = stepRepository;
    this.systemChangeRepository = systemChangeRepository;
    this.accessRequestRepository = accessRequestRepository;
    this.approverResolver = approverResolver;
    this.auditService = auditService;
    this.eventPublisher = eventPublisher;
  }

  /** Runs in the transaction of the deactivation, so both happen or neither does. */
  @EventListener
  @Transactional(propagation = Propagation.MANDATORY)
  public void onDeactivation(UserDeactivatedEvent event) {
    // Only ids: the steps are read after the record is locked, a decision may be under way.
    for (Long changeId : stepRepository.findChangeIdsWaitingFor(event.userId())) {
      Change change =
          changeRepository
              .findByIdForUpdate(changeId)
              .orElseThrow(() -> new BusinessException(ErrorCode.NOT_FOUND));
      List<ApprovalStep> chain =
          stepRepository.findByChangeIdAndRevisionOrderByStepOrderAsc(
              changeId, change.getRevision());
      for (ApprovalStep step : chain) {
        if (step.getDecision() == Decision.PENDING
            && step.getApprover().getId().equals(event.userId())
            && !reassign(change, step, chain, false)) {
          eventPublisher.publishEvent(new StepWithoutApproverEvent(changeId, step.getId()));
        }
      }
    }
  }

  /** The records with a step that found nobody when its approver was deactivated. */
  @Transactional(readOnly = true)
  public List<Long> findStuck() {
    return stepRepository.findChangeIdsWithInactiveApprover();
  }

  /**
   * Tries again to find approvers for the open steps of a record. Says nothing when there is still
   * nobody: the administrators have been told once already.
   */
  @Transactional
  public void retry(Long changeId) {
    Change change =
        changeRepository
            .findByIdForUpdate(changeId)
            .orElseThrow(() -> new BusinessException(ErrorCode.NOT_FOUND));
    if (change.getStatus() != ChangeStatus.PENDING_APPROVAL) {
      return;
    }
    List<ApprovalStep> chain =
        stepRepository.findByChangeIdAndRevisionOrderByStepOrderAsc(changeId, change.getRevision());
    for (ApprovalStep step : chain) {
      if (step.getDecision() == Decision.PENDING && !step.getApprover().isActive()) {
        reassign(change, step, chain, true);
      }
    }
  }

  /**
   * The rules are those of the submission; the decisions made so far stay as they are.
   *
   * @param bySystem whether a job does it and not the administrator who deactivates the approver
   * @return whether somebody suitable was found
   */
  private boolean reassign(
      Change change, ApprovalStep step, List<ApprovalStep> chain, boolean bySystem) {
    User subject = change.getRequester();
    TargetSystem system;
    if (change.getType() == ChangeType.SYSTEM_CHANGE) {
      system = found(systemChangeRepository.findById(change.getId())).getTargetSystem();
    } else {
      AccessRequestDetail request = found(accessRequestRepository.findById(change.getId()));
      subject = request.getTargetUser();
      system = request.getPermission().getSystem();
    }
    Set<Long> excluded = new HashSet<>();
    excluded.add(change.getRequester().getId());
    excluded.add(subject.getId());
    for (ApprovalStep other : chain) {
      excluded.add(other.getApprover().getId());
      if (other.getActedBy() != null) {
        excluded.add(other.getActedBy().getId());
      }
    }
    Optional<User> approver =
        approverResolver.resolve(step.getRequiredRole(), subject, system, excluded);
    if (approver.isEmpty()) {
      return false;
    }
    Map<String, Object> values = new LinkedHashMap<>();
    values.put(ChangeTransitions.CHANGE_ID, change.getId());
    values.put("fromApproverId", step.getApprover().getId());
    values.put("toApproverId", approver.get().getId());
    step.setApprover(approver.get());
    // Written now, because the next step goes to whoever has the fewest open ones.
    stepRepository.saveAndFlush(step);
    if (bySystem) {
      auditService.recordSystem(
          AuditAction.STEP_REASSIGNED,
          ChangeTransitions.STEP_ENTITY_TYPE,
          step.getId(),
          null,
          values);
    } else {
      auditService.record(
          AuditAction.STEP_REASSIGNED,
          ChangeTransitions.STEP_ENTITY_TYPE,
          step.getId(),
          null,
          values);
    }
    eventPublisher.publishEvent(new StepReassignedEvent(change.getId(), step.getId()));
    return true;
  }

  private static <T> T found(Optional<T> detail) {
    return detail.orElseThrow(() -> new BusinessException(ErrorCode.NOT_FOUND));
  }
}
