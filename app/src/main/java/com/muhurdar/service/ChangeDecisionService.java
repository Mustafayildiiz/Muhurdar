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
import com.muhurdar.model.ChangeType;
import com.muhurdar.model.Decision;
import com.muhurdar.model.Role;
import com.muhurdar.model.RoleEntity;
import com.muhurdar.model.User;
import com.muhurdar.repository.ApprovalStepRepository;
import java.time.Clock;
import java.time.Instant;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.stream.Collectors;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Pageable;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/** Decisions of the approvers and their inbox (docs/modules/approval-engine.md). */
@Service
public class ChangeDecisionService {

  private static final int MAX_PAGE_SIZE = 100;

  private final CurrentUser currentUser;
  private final ChangeService changeService;
  private final DecisionPolicy decisionPolicy;
  private final ChangeTransitions transitions;
  private final PermissionGranter permissionGranter;
  private final ApprovalStepRepository stepRepository;
  private final ChangeMapper mapper;
  private final AuditService auditService;
  private final ApplicationEventPublisher eventPublisher;
  private final Clock clock;

  public ChangeDecisionService(
      CurrentUser currentUser,
      ChangeService changeService,
      DecisionPolicy decisionPolicy,
      ChangeTransitions transitions,
      PermissionGranter permissionGranter,
      ApprovalStepRepository stepRepository,
      ChangeMapper mapper,
      AuditService auditService,
      ApplicationEventPublisher eventPublisher,
      Clock clock) {
    this.currentUser = currentUser;
    this.changeService = changeService;
    this.decisionPolicy = decisionPolicy;
    this.transitions = transitions;
    this.permissionGranter = permissionGranter;
    this.stepRepository = stepRepository;
    this.mapper = mapper;
    this.auditService = auditService;
    this.eventPublisher = eventPublisher;
    this.clock = clock;
  }

  /**
   * A record whose turn it is for the user.
   *
   * @param chain all steps of the present revision
   * @param later the open steps after the present one
   */
  record Opened(
      Change change,
      ApprovalStep step,
      boolean asDelegate,
      User user,
      List<ApprovalStep> chain,
      List<ApprovalStep> later) {}

  /**
   * Approves the present step; the last approval approves the record. The permission of an access
   * request is then granted at once, which also closes the record.
   */
  @Transactional
  public ChangeDetail approve(Long id, DecisionRequest request) {
    Opened opened = open(id, request.version());
    Change change = opened.change();
    Instant now = clock.instant();
    decide(opened, Decision.APPROVED, ChangeService.textOf(request.comment()), now);
    boolean complete = opened.later().isEmpty();
    if (complete) {
      change.setStatus(ChangeStatus.APPROVED);
    }
    transitions.store(change, now);
    Map<String, Object> approved = decisionValues(opened);
    approved.put("asDelegate", opened.asDelegate());
    auditService.record(
        AuditAction.STEP_APPROVED,
        ChangeTransitions.STEP_ENTITY_TYPE,
        opened.step().getId(),
        null,
        approved);
    if (complete) {
      auditService.record(
          AuditAction.CHANGE_APPROVED,
          ChangeService.ENTITY_TYPE,
          id,
          null,
          Map.of("revision", change.getRevision()));
      eventPublisher.publishEvent(new ChangeApprovedEvent(id));
      if (change.getType() == ChangeType.ACCESS_REQUEST) {
        permissionGranter.grant(change, now);
      }
    } else {
      eventPublisher.publishEvent(new ApprovalTurnEvent(id, opened.later().getFirst().getId()));
    }
    return changeService.detail(id);
  }

  /** Rejects the present step: the record becomes the draft of a new revision. */
  @Transactional
  public ChangeDetail reject(Long id, DecisionRequest request) {
    Opened opened = open(id, request.version());
    String comment = ChangeService.textOf(request.comment());
    if (comment == null) {
      throw new BusinessException(ErrorCode.REJECT_COMMENT_REQUIRED);
    }
    Instant now = clock.instant();
    decide(opened, Decision.REJECTED, comment, now);
    Map<String, Object> rejected = decisionValues(opened);
    rejected.put("comment", comment);
    auditService.record(
        AuditAction.STEP_REJECTED,
        ChangeTransitions.STEP_ENTITY_TYPE,
        opened.step().getId(),
        null,
        rejected);
    transitions.returnToDraft(
        opened.change(), opened.later(), ChangeReturnedToDraftEvent.Reason.REJECTED, now);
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
    Map<Long, List<ApprovalStep>> allSteps =
        stepRepository
            .findByChangeIdInOrderByStepOrderAsc(
                steps.map(step -> step.getChange().getId()).toList())
            .stream()
            .collect(Collectors.groupingBy(step -> step.getChange().getId()));
    return PageResponse.from(
        steps.map(
            step ->
                toPending(
                    step,
                    allSteps.getOrDefault(step.getChange().getId(), List.of()).stream()
                        .filter(other -> other.getRevision() == step.getRevision())
                        .toList(),
                    user)));
  }

  /** How many steps wait for the user. */
  @Transactional(readOnly = true)
  public long pendingCount() {
    User user = currentUser.require();
    return stepRepository.countDecidable(user.getId(), rolesOf(user), clock.instant());
  }

  /**
   * Locks a record for an action of the approver whose turn it is.
   *
   * @throws BusinessException with the code of the rule that keeps the user from it
   */
  Opened open(Long id, Long version) {
    User user = currentUser.require();
    Change change = changeService.lockVisible(id, user);
    // Before the state: whoever decides second must hear that the record has changed (docs/02).
    ChangeService.requireVersion(change, version);
    List<ApprovalStep> steps =
        stepRepository.findByChangeIdAndRevisionOrderByStepOrderAsc(id, change.getRevision());
    DecisionPolicy.Turn turn = decisionPolicy.require(change, steps, user);
    List<ApprovalStep> later =
        steps.stream()
            .filter(step -> step.getDecision() == Decision.PENDING && step != turn.step())
            .toList();
    return new Opened(change, turn.step(), turn.asDelegate(), user, steps, later);
  }

  private static void decide(Opened opened, Decision decision, String comment, Instant now) {
    ApprovalStep step = opened.step();
    step.setDecision(decision);
    step.setActedBy(opened.user());
    step.setActedAsDelegate(opened.asDelegate());
    addComment(step, comment);
    step.setDecidedAt(now);
  }

  /** Keeps what the step already says: raising the risk may have left a comment on it. */
  static void addComment(ApprovalStep step, String comment) {
    if (comment != null) {
      step.setComment(step.getComment() == null ? comment : step.getComment() + "\n" + comment);
    }
  }

  private static Map<String, Object> decisionValues(Opened opened) {
    Map<String, Object> values = new LinkedHashMap<>();
    values.put(ChangeTransitions.CHANGE_ID, opened.change().getId());
    values.put("stepOrder", opened.step().getStepOrder());
    values.put("actedById", opened.user().getId());
    return values;
  }

  /**
   * @param chain the steps of the revision
   */
  private PendingApproval toPending(ApprovalStep step, List<ApprovalStep> chain, User user) {
    User approver = step.getApprover();
    // Like the order of the inbox query: raising the risk also updates a record.
    Instant waitingSince =
        chain.stream()
            .filter(other -> other.getStepOrder() < step.getStepOrder())
            .map(ApprovalStep::getDecidedAt)
            .filter(Objects::nonNull)
            .max(Comparator.naturalOrder())
            .orElse(step.getCreatedAt());
    return new PendingApproval(
        mapper.toSummary(step.getChange()),
        mapper.toResponse(step),
        approver.getId().equals(user.getId()) ? null : mapper.toRef(approver),
        step.getChange().getVersion(),
        mapper.toIstanbulTime(waitingSince),
        chain.stream()
            .filter(other -> other.getStepOrder() > step.getStepOrder())
            .filter(other -> other.getDecision() == Decision.PENDING)
            .map(ApprovalStep::getRequiredRole)
            .findFirst()
            .orElse(null));
  }

  private static Set<Role> rolesOf(User user) {
    return user.getRoles().stream().map(RoleEntity::getName).collect(Collectors.toSet());
  }
}
