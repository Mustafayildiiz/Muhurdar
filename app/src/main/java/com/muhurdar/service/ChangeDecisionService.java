package com.muhurdar.service;

import com.muhurdar.core.exception.BusinessException;
import com.muhurdar.core.exception.ErrorCode;
import com.muhurdar.core.security.CurrentUser;
import com.muhurdar.dto.ChangeDetail;
import com.muhurdar.dto.DecisionRequest;
import com.muhurdar.dto.PageResponse;
import com.muhurdar.dto.PendingApproval;
import com.muhurdar.mapper.ChangeMapper;
import com.muhurdar.model.ApprovalStep;
import com.muhurdar.model.AuditAction;
import com.muhurdar.model.Change;
import com.muhurdar.model.ChangeStatus;
import com.muhurdar.model.Decision;
import com.muhurdar.model.Role;
import com.muhurdar.model.RoleEntity;
import com.muhurdar.model.User;
import com.muhurdar.repository.ApprovalStepRepository;
import com.muhurdar.repository.ChangeRepository;
import java.time.Clock;
import java.time.Instant;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.stream.Collectors;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Pageable;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/** Decisions of the approvers and their inbox (docs/modules/approval-engine.md). */
@Service
public class ChangeDecisionService {

  static final String STEP_ENTITY_TYPE = "APPROVAL_STEP";

  private static final String CHANGE_ID = "changeId";
  private static final int MAX_PAGE_SIZE = 100;

  private final CurrentUser currentUser;
  private final ChangeService changeService;
  private final DecisionPolicy decisionPolicy;
  private final ChangeRepository changeRepository;
  private final ApprovalStepRepository stepRepository;
  private final ChangeMapper mapper;
  private final AuditService auditService;
  private final Clock clock;

  public ChangeDecisionService(
      CurrentUser currentUser,
      ChangeService changeService,
      DecisionPolicy decisionPolicy,
      ChangeRepository changeRepository,
      ApprovalStepRepository stepRepository,
      ChangeMapper mapper,
      AuditService auditService,
      Clock clock) {
    this.currentUser = currentUser;
    this.changeService = changeService;
    this.decisionPolicy = decisionPolicy;
    this.changeRepository = changeRepository;
    this.stepRepository = stepRepository;
    this.mapper = mapper;
    this.auditService = auditService;
    this.clock = clock;
  }

  /** A record whose turn it is for the user, with the open steps after the present one. */
  private record Opened(
      Change change, ApprovalStep step, boolean asDelegate, User user, List<ApprovalStep> later) {}

  /** Approves the present step; the last approval approves the record. */
  @Transactional
  public ChangeDetail approve(Long id, DecisionRequest request) {
    Opened opened = open(id, request);
    Change change = opened.change();
    Instant now = clock.instant();
    decide(opened, Decision.APPROVED, ChangeService.textOf(request.comment()), now);
    boolean complete = opened.later().isEmpty();
    if (complete) {
      change.setStatus(ChangeStatus.APPROVED);
    }
    store(change, now);
    Map<String, Object> approved = decisionValues(opened);
    approved.put("asDelegate", opened.asDelegate());
    auditService.record(
        AuditAction.STEP_APPROVED, STEP_ENTITY_TYPE, opened.step().getId(), null, approved);
    if (complete) {
      auditService.record(
          AuditAction.CHANGE_APPROVED,
          ChangeService.ENTITY_TYPE,
          id,
          null,
          Map.of("revision", change.getRevision()));
    }
    return changeService.detail(id);
  }

  /** Rejects the present step: the record becomes the draft of a new revision. */
  @Transactional
  public ChangeDetail reject(Long id, DecisionRequest request) {
    Opened opened = open(id, request);
    String comment = ChangeService.textOf(request.comment());
    if (comment == null) {
      throw new BusinessException(ErrorCode.REJECT_COMMENT_REQUIRED);
    }
    Change change = opened.change();
    Instant now = clock.instant();
    decide(opened, Decision.REJECTED, comment, now);
    for (ApprovalStep step : opened.later()) {
      step.setDecision(Decision.VOID);
      step.setDecidedAt(now);
    }
    change.setRevision(change.getRevision() + 1);
    change.setStatus(ChangeStatus.DRAFT);
    store(change, now);
    Map<String, Object> rejected = decisionValues(opened);
    rejected.put("comment", comment);
    auditService.record(
        AuditAction.STEP_REJECTED, STEP_ENTITY_TYPE, opened.step().getId(), null, rejected);
    if (!opened.later().isEmpty()) {
      // One event for several steps, so it names them in its value and not as its entity.
      auditService.record(
          AuditAction.STEPS_VOIDED,
          STEP_ENTITY_TYPE,
          null,
          null,
          Map.of(
              CHANGE_ID, id, "stepIds", opened.later().stream().map(ApprovalStep::getId).toList()));
    }
    auditService.record(
        AuditAction.CHANGE_RETURNED_TO_DRAFT,
        ChangeService.ENTITY_TYPE,
        id,
        null,
        Map.of("reason", "REJECTED", "newRevision", change.getRevision()));
    return changeService.detail(id);
  }

  /** The steps that wait for the user, also on behalf of others; the longest waiting one first. */
  @Transactional(readOnly = true)
  public PageResponse<PendingApproval> pending(Pageable pageable) {
    User user = currentUser.require();
    int size = Math.clamp(pageable.getPageSize(), 1, MAX_PAGE_SIZE);
    // A query offset is an int; pages that far out are empty anyway.
    int number = Math.min(pageable.getPageNumber(), Integer.MAX_VALUE / size);
    Page<ApprovalStep> steps =
        stepRepository.findDecidable(
            user.getId(), rolesOf(user), clock.instant(), PageRequest.of(number, size));
    Map<Long, List<ApprovalStep>> openSteps =
        stepRepository
            .findByChangeIdInAndDecisionOrderByStepOrderAsc(
                steps.map(step -> step.getChange().getId()).toList(), Decision.PENDING)
            .stream()
            .collect(Collectors.groupingBy(step -> step.getChange().getId()));
    // A step decided since the first query is no longer among the open ones.
    return PageResponse.from(
        steps.map(
            step ->
                toPending(
                    step, openSteps.getOrDefault(step.getChange().getId(), List.of()), user)));
  }

  /** How many steps wait for the user. */
  @Transactional(readOnly = true)
  public long pendingCount() {
    User user = currentUser.require();
    return stepRepository.countDecidable(user.getId(), rolesOf(user), clock.instant());
  }

  private Opened open(Long id, DecisionRequest request) {
    User user = currentUser.require();
    Change change = changeService.lockVisible(id, user);
    // Before the state: whoever decides second must hear that the record has changed (docs/02).
    ChangeService.requireVersion(change, request.version());
    List<ApprovalStep> steps =
        stepRepository.findByChangeIdAndRevisionOrderByStepOrderAsc(id, change.getRevision());
    DecisionPolicy.Turn turn = decisionPolicy.require(change, steps, user);
    List<ApprovalStep> later =
        steps.stream()
            .filter(step -> step.getDecision() == Decision.PENDING && step != turn.step())
            .toList();
    return new Opened(change, turn.step(), turn.asDelegate(), user, later);
  }

  private static void decide(Opened opened, Decision decision, String comment, Instant now) {
    ApprovalStep step = opened.step();
    step.setDecision(decision);
    step.setActedBy(opened.user());
    step.setActedAsDelegate(opened.asDelegate());
    step.setComment(comment);
    step.setDecidedAt(now);
  }

  private void store(Change change, Instant now) {
    // Also raises the version of the record when only a step has changed.
    change.setUpdatedAt(now);
    changeRepository.saveAndFlush(change);
  }

  private static Map<String, Object> decisionValues(Opened opened) {
    Map<String, Object> values = new LinkedHashMap<>();
    values.put(CHANGE_ID, opened.change().getId());
    values.put("stepOrder", opened.step().getStepOrder());
    values.put("actedById", opened.user().getId());
    return values;
  }

  private PendingApproval toPending(ApprovalStep step, List<ApprovalStep> openSteps, User user) {
    User approver = step.getApprover();
    return new PendingApproval(
        mapper.toSummary(step.getChange()),
        mapper.toResponse(step),
        approver.getId().equals(user.getId()) ? null : mapper.toRef(approver),
        step.getChange().getVersion(),
        openSteps.stream()
            .filter(other -> other.getStepOrder() > step.getStepOrder())
            .map(ApprovalStep::getRequiredRole)
            .findFirst()
            .orElse(null));
  }

  private static Set<Role> rolesOf(User user) {
    return user.getRoles().stream().map(RoleEntity::getName).collect(Collectors.toSet());
  }
}
