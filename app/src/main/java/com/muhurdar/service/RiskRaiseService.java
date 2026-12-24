package com.muhurdar.service;

import static com.muhurdar.core.clock.ClockConfig.ISTANBUL_ZONE;

import com.muhurdar.core.exception.BusinessException;
import com.muhurdar.core.exception.ErrorCode;
import com.muhurdar.core.security.CurrentUser;
import com.muhurdar.dto.ChangeDetail;
import com.muhurdar.dto.RiskRaiseOutlook;
import com.muhurdar.dto.RiskRaiseRequest;
import com.muhurdar.model.AccessRequestDetail;
import com.muhurdar.model.ApprovalStep;
import com.muhurdar.model.AuditAction;
import com.muhurdar.model.Change;
import com.muhurdar.model.ChangeType;
import com.muhurdar.model.RiskLevel;
import com.muhurdar.model.User;
import com.muhurdar.repository.AccessRequestDetailRepository;
import com.muhurdar.repository.ApprovalStepRepository;
import java.time.Clock;
import java.time.Instant;
import java.time.LocalDate;
import java.time.temporal.ChronoUnit;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/** Lets the approver whose turn it is raise the risk of a record (docs/02, "Risk"). */
@Service
public class RiskRaiseService {

  /** R11: a permission of high risk is granted for this many days at most. */
  private static final int MAX_DAYS_HIGH_RISK = 30;

  private final CurrentUser currentUser;
  private final ChangeService changeService;
  private final ChangeDecisionService decisionService;
  private final ChangeTransitions transitions;
  private final ApprovalChainFactory chainFactory;
  private final AccessRequestDetailRepository accessRequestRepository;
  private final ApprovalStepRepository stepRepository;
  private final AuditService auditService;
  private final Clock clock;

  public RiskRaiseService(
      CurrentUser currentUser,
      ChangeService changeService,
      ChangeDecisionService decisionService,
      ChangeTransitions transitions,
      ApprovalChainFactory chainFactory,
      AccessRequestDetailRepository accessRequestRepository,
      ApprovalStepRepository stepRepository,
      AuditService auditService,
      Clock clock) {
    this.currentUser = currentUser;
    this.changeService = changeService;
    this.decisionService = decisionService;
    this.transitions = transitions;
    this.chainFactory = chainFactory;
    this.accessRequestRepository = accessRequestRepository;
    this.stepRepository = stepRepository;
    this.auditService = auditService;
    this.clock = clock;
  }

  /**
   * Raises the risk; the new level is also the floor of all later revisions. The approvals so far
   * stay valid, and HIGH adds a security step to the end of the chain. Only a permission that is
   * requested for longer than HIGH allows goes back to its requester instead.
   */
  @Transactional
  public ChangeDetail raise(Long id, RiskRaiseRequest request) {
    ChangeDecisionService.Opened opened = decisionService.open(id, request.version());
    Change change = opened.change();
    RiskLevel from = change.getRiskLevel();
    RiskLevel to = request.riskLevel();
    if (!from.isLowerThan(to)) {
      throw new BusinessException(ErrorCode.RISK_DOWNGRADE_FORBIDDEN);
    }
    AccessRequestDetail accessRequest = accessRequestOf(change);
    boolean returnsToDraft = to == RiskLevel.HIGH && isTooLongForHighRisk(accessRequest);
    ApprovalStep added =
        to == RiskLevel.HIGH && !returnsToDraft
            ? chainFactory.securityStep(
                change, subjectOf(change, accessRequest), opened.chain(), opened.user())
            : null;

    change.setRiskLevel(to);
    change.setRiskFloor(to);
    change.setRaisedRiskFloor(to);
    ChangeDecisionService.addComment(opened.step(), ChangeService.textOf(request.comment()));
    Map<String, Object> raised = new LinkedHashMap<>();
    raised.put("from", from.name());
    raised.put("to", to.name());
    raised.put("newRiskFloor", to.name());
    auditService.record(AuditAction.RISK_RAISED, ChangeService.ENTITY_TYPE, id, null, raised);
    Instant now = clock.instant();
    if (returnsToDraft) {
      List<ApprovalStep> open = new ArrayList<>(List.of(opened.step()));
      open.addAll(opened.later());
      transitions.returnToDraft(
          change, open, ChangeReturnedToDraftEvent.Reason.RISK_RAISED_DURATION, now);
    } else {
      transitions.store(change, now);
    }
    if (added != null) {
      stepRepository.saveAndFlush(added);
      Map<String, Object> step = new LinkedHashMap<>();
      step.put(ChangeTransitions.CHANGE_ID, id);
      step.put("stepOrder", added.getStepOrder());
      step.put("approverId", added.getApprover().getId());
      auditService.record(
          AuditAction.STEP_ADDED, ChangeTransitions.STEP_ENTITY_TYPE, added.getId(), null, step);
    }
    return changeService.detail(id);
  }

  /** What raising the risk of a record would lead to; for the page that offers it. */
  @Transactional(readOnly = true)
  public RiskRaiseOutlook outlook(Long id) {
    Change change = changeService.requireVisible(id, currentUser.require());
    AccessRequestDetail accessRequest = accessRequestOf(change);
    return new RiskRaiseOutlook(
        Arrays.stream(RiskLevel.values()).filter(change.getRiskLevel()::isLowerThan).toList(),
        accessRequest == null ? null : requestedDays(accessRequest),
        isTooLongForHighRisk(accessRequest));
  }

  private AccessRequestDetail accessRequestOf(Change change) {
    return change.getType() == ChangeType.ACCESS_REQUEST
        ? accessRequestRepository
            .findById(change.getId())
            .orElseThrow(() -> new BusinessException(ErrorCode.NOT_FOUND))
        : null;
  }

  private static User subjectOf(Change change, AccessRequestDetail accessRequest) {
    return accessRequest == null ? change.getRequester() : accessRequest.getTargetUser();
  }

  private boolean isTooLongForHighRisk(AccessRequestDetail accessRequest) {
    return accessRequest != null && requestedDays(accessRequest) > MAX_DAYS_HIGH_RISK;
  }

  private long requestedDays(AccessRequestDetail accessRequest) {
    LocalDate today = LocalDate.ofInstant(clock.instant(), ISTANBUL_ZONE);
    return ChronoUnit.DAYS.between(today, accessRequest.getValidUntil());
  }
}
