package com.muhurdar.service;

import static com.muhurdar.core.clock.ClockConfig.ISTANBUL_ZONE;

import com.muhurdar.core.exception.BusinessException;
import com.muhurdar.core.exception.ErrorCode;
import com.muhurdar.core.exception.FieldValidationError;
import com.muhurdar.core.exception.InvalidFieldException;
import com.muhurdar.core.exception.MissingFieldsException;
import com.muhurdar.core.security.CurrentUser;
import com.muhurdar.dto.AccessRequestRequest;
import com.muhurdar.dto.ApprovalStepResponse;
import com.muhurdar.dto.ChangeDetail;
import com.muhurdar.dto.SystemChangeRequest;
import com.muhurdar.mapper.ChangeMapper;
import com.muhurdar.model.AccessRequestDetail;
import com.muhurdar.model.ApprovalStep;
import com.muhurdar.model.AuditAction;
import com.muhurdar.model.Change;
import com.muhurdar.model.ChangeRevision;
import com.muhurdar.model.ChangeStatus;
import com.muhurdar.model.ChangeType;
import com.muhurdar.model.RiskLevel;
import com.muhurdar.model.SystemChangeDetail;
import com.muhurdar.model.TargetSystem;
import com.muhurdar.model.User;
import com.muhurdar.repository.AccessRequestDetailRepository;
import com.muhurdar.repository.ApprovalStepRepository;
import com.muhurdar.repository.ChangeRepository;
import com.muhurdar.repository.ChangeRevisionRepository;
import com.muhurdar.repository.SystemChangeDetailRepository;
import java.time.Clock;
import java.time.Instant;
import java.time.OffsetDateTime;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.util.StringUtils;

/** Submits drafts for approval (docs/modules/approval-engine.md). */
@Service
public class ChangeSubmissionService {

  private final CurrentUser currentUser;
  private final ChangeService changeService;
  private final AccessRequestService accessRequestService;
  private final ChangeRepository changeRepository;
  private final SystemChangeDetailRepository systemChangeRepository;
  private final AccessRequestDetailRepository accessRequestRepository;
  private final ApprovalStepRepository approvalStepRepository;
  private final ChangeRevisionRepository revisionRepository;
  private final ApprovalChainFactory chainFactory;
  private final AccessDurationPolicy durationPolicy;
  private final SodPolicy sodPolicy;
  private final ChangeMapper mapper;
  private final AuditService auditService;
  private final ApplicationEventPublisher eventPublisher;
  private final Clock clock;

  public ChangeSubmissionService(
      CurrentUser currentUser,
      ChangeService changeService,
      AccessRequestService accessRequestService,
      ChangeRepository changeRepository,
      SystemChangeDetailRepository systemChangeRepository,
      AccessRequestDetailRepository accessRequestRepository,
      ApprovalStepRepository approvalStepRepository,
      ChangeRevisionRepository revisionRepository,
      ApprovalChainFactory chainFactory,
      AccessDurationPolicy durationPolicy,
      SodPolicy sodPolicy,
      ChangeMapper mapper,
      AuditService auditService,
      ApplicationEventPublisher eventPublisher,
      Clock clock) {
    this.currentUser = currentUser;
    this.changeService = changeService;
    this.accessRequestService = accessRequestService;
    this.changeRepository = changeRepository;
    this.systemChangeRepository = systemChangeRepository;
    this.accessRequestRepository = accessRequestRepository;
    this.approvalStepRepository = approvalStepRepository;
    this.revisionRepository = revisionRepository;
    this.chainFactory = chainFactory;
    this.durationPolicy = durationPolicy;
    this.sodPolicy = sodPolicy;
    this.mapper = mapper;
    this.auditService = auditService;
    this.eventPublisher = eventPublisher;
    this.clock = clock;
  }

  /** What the approval of a record depends on, whatever its type. */
  private record Subject(
      User person, TargetSystem system, RiskLevel floor, Map<String, Object> details) {}

  /** Starts the approval of a draft; only its requester may do that. */
  @Transactional
  public ChangeDetail submit(Long id, Long version) {
    User user = currentUser.require();
    Change change = changeService.lockForRequester(id, user);
    if (change.getStatus() != ChangeStatus.DRAFT) {
      throw new BusinessException(ErrorCode.INVALID_STATE_TRANSITION);
    }
    ChangeService.requireVersion(change, version);
    if (change.getType() == ChangeType.SYSTEM_CHANGE) {
      requireComplete(systemChangeOf(change));
    }
    Subject subject = subjectOf(change);
    // The system or permission may have become riskier since the draft was saved.
    if (change.getRiskLevel().isLowerThan(subject.floor())) {
      throw new BusinessException(ErrorCode.RISK_BELOW_FLOOR);
    }
    if (change.getType() == ChangeType.ACCESS_REQUEST) {
      requireGrantable(change, accessRequestOf(change));
    }
    List<ApprovalStep> steps = chainFactory.create(change, subject.person(), subject.system());

    Instant now = clock.instant();
    approvalStepRepository.saveAll(steps);
    ChangeRevision revision = new ChangeRevision();
    revision.setChange(change);
    revision.setRevision(change.getRevision());
    revision.setSnapshot(snapshot(change, subject));
    revision.setSubmittedAt(now);
    revisionRepository.save(revision);
    change.setStatus(ChangeStatus.PENDING_APPROVAL);
    change.setUpdatedAt(now);
    changeRepository.saveAndFlush(change);
    Map<String, Object> submitted = new LinkedHashMap<>();
    submitted.put("revision", change.getRevision());
    submitted.put("approverIds", steps.stream().map(step -> step.getApprover().getId()).toList());
    auditService.record(
        AuditAction.CHANGE_SUBMITTED, ChangeService.ENTITY_TYPE, id, null, submitted);
    eventPublisher.publishEvent(new ApprovalTurnEvent(id, steps.getFirst().getId()));
    return changeService.detail(id);
  }

  /** Creates a system change and submits it; when that fails, no draft is left behind. */
  @Transactional
  public ChangeDetail createAndSubmit(SystemChangeRequest request) {
    ChangeDetail draft = changeService.createSystemChange(request);
    return submit(draft.id(), draft.version());
  }

  /** Creates an access request and submits it; when that fails, no draft is left behind. */
  @Transactional
  public ChangeDetail createAndSubmit(AccessRequestRequest request) {
    ChangeDetail draft = accessRequestService.create(request);
    return submit(draft.id(), draft.version());
  }

  /**
   * Saves a record and submits it; when that fails, the record stays as it was. An approved record
   * whose content stays the same keeps its approvals, so there is nothing to submit.
   */
  @Transactional
  public ChangeDetail updateAndSubmit(Long id, SystemChangeRequest request) {
    return submitUnlessApproved(changeService.updateSystemChange(id, request));
  }

  /** Like {@link #updateAndSubmit(Long, SystemChangeRequest)} for an access request. */
  @Transactional
  public ChangeDetail updateAndSubmit(Long id, AccessRequestRequest request) {
    return submitUnlessApproved(accessRequestService.update(id, request));
  }

  private ChangeDetail submitUnlessApproved(ChangeDetail saved) {
    return saved.status() == ChangeStatus.APPROVED ? saved : submit(saved.id(), saved.version());
  }

  /**
   * The chain a draft would get now; empty when there is no suitable approver. Until the submission
   * it may still change, for example with the workload of the approvers.
   */
  @Transactional(readOnly = true)
  public List<ApprovalStepResponse> previewChain(Long id) {
    Change change = changeService.requireVisible(id, currentUser.require());
    if (change.getStatus() != ChangeStatus.DRAFT) {
      throw new BusinessException(ErrorCode.INVALID_STATE_TRANSITION);
    }
    Subject subject = subjectOf(change);
    try {
      return chainFactory.create(change, subject.person(), subject.system()).stream()
          .map(mapper::toResponse)
          .toList();
    } catch (BusinessException exception) {
      return List.of();
    }
  }

  /** R5; docs/11 also requires the steps, for which the catalog has no code of its own. */
  private static void requireComplete(SystemChangeDetail detail) {
    boolean backoutPlanMissing = !StringUtils.hasText(detail.getBackoutPlan());
    boolean checklistMissing = detail.getChecklist().stream().noneMatch(StringUtils::hasText);
    List<FieldValidationError> missing = new ArrayList<>();
    if (!StringUtils.hasText(detail.getSteps())) {
      missing.add(new FieldValidationError("steps", "NOT_BLANK"));
    }
    if (backoutPlanMissing) {
      missing.add(new FieldValidationError("backoutPlan", "NOT_BLANK"));
    }
    if (checklistMissing) {
      missing.add(new FieldValidationError("checklist", "NOT_EMPTY"));
    }
    if (backoutPlanMissing) {
      throw new MissingFieldsException(ErrorCode.BACKOUT_PLAN_REQUIRED, missing);
    }
    if (checklistMissing) {
      throw new MissingFieldsException(ErrorCode.CHECKLIST_REQUIRED, missing);
    }
    if (!missing.isEmpty()) {
      throw new MissingFieldsException(ErrorCode.VALIDATION_FAILED, missing);
    }
  }

  /**
   * Whether the permission could be granted now. Since the draft was saved, days have passed, the
   * risk may have been raised (R11) or the target user may have got another permission (R8).
   */
  private void requireGrantable(Change change, AccessRequestDetail detail) {
    if (!detail.getTargetUser().isActive()) {
      throw new InvalidFieldException(
          AccessRequestService.TARGET_USER_ID, AccessRequestService.UNKNOWN);
    }
    durationPolicy.require(detail.getValidUntil(), change.getRiskLevel());
    if (sodPolicy
        .conflictOf(detail.getTargetUser(), detail.getPermission(), clock.instant())
        .isPresent()) {
      throw new BusinessException(ErrorCode.SOD_CONFLICT);
    }
  }

  private Subject subjectOf(Change change) {
    Map<String, Object> details = new LinkedHashMap<>();
    if (change.getType() == ChangeType.SYSTEM_CHANGE) {
      SystemChangeDetail detail = systemChangeOf(change);
      TargetSystem system = detail.getTargetSystem();
      details.put("targetSystemId", system.getId());
      details.put("targetSystem", system.getName());
      details.put("steps", detail.getSteps());
      details.put("backoutPlan", detail.getBackoutPlan());
      details.put("checklist", List.copyOf(detail.getChecklist()));
      return new Subject(change.getRequester(), system, system.getRiskLevel(), details);
    }
    AccessRequestDetail detail = accessRequestOf(change);
    details.put("targetUserId", detail.getTargetUser().getId());
    details.put("targetUser", detail.getTargetUser().getFullName());
    details.put("permissionId", detail.getPermission().getId());
    details.put("permission", detail.getPermission().getCode());
    details.put("validUntil", detail.getValidUntil().toString());
    details.put("reason", detail.getReason());
    return new Subject(
        detail.getTargetUser(),
        detail.getPermission().getSystem(),
        detail.getPermission().getRiskLevel(),
        details);
  }

  private AccessRequestDetail accessRequestOf(Change change) {
    return accessRequestRepository
        .findById(change.getId())
        .orElseThrow(() -> new BusinessException(ErrorCode.NOT_FOUND));
  }

  private SystemChangeDetail systemChangeOf(Change change) {
    return systemChangeRepository
        .findById(change.getId())
        .orElseThrow(() -> new BusinessException(ErrorCode.NOT_FOUND));
  }

  /**
   * The record as submitted. It holds the names next to the ids, because a later rename must not
   * change what was approved.
   */
  private static Map<String, Object> snapshot(Change change, Subject subject) {
    Map<String, Object> values = new LinkedHashMap<>();
    values.put("title", change.getTitle());
    values.put("description", change.getDescription());
    values.put("riskLevel", change.getRiskLevel().name());
    values.put("riskFloor", change.getRiskFloor().name());
    values.put(
        "plannedAt",
        change.getPlannedAt() == null
            ? null
            : OffsetDateTime.ofInstant(change.getPlannedAt(), ISTANBUL_ZONE).toString());
    values.putAll(subject.details());
    return values;
  }
}
