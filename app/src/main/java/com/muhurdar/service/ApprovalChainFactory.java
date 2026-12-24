package com.muhurdar.service;

import com.muhurdar.core.exception.BusinessException;
import com.muhurdar.core.exception.ErrorCode;
import com.muhurdar.model.ApprovalStep;
import com.muhurdar.model.Change;
import com.muhurdar.model.RiskLevel;
import com.muhurdar.model.Role;
import com.muhurdar.model.TargetSystem;
import com.muhurdar.model.User;
import java.time.Clock;
import java.time.Instant;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import org.springframework.stereotype.Component;

/** Builds the approval chain of a record (docs/02, "Onay zincirleri"). */
@Component
class ApprovalChainFactory {

  private final ApproverResolver approverResolver;
  private final Clock clock;

  ApprovalChainFactory(ApproverResolver approverResolver, Clock clock) {
    this.approverResolver = approverResolver;
    this.clock = clock;
  }

  /**
   * Builds the steps for the present revision without storing them. Every step has another person,
   * and neither the requester nor the subject decides (R1, R9).
   *
   * @param subject the requester of a system change, or the target user of an access request
   * @throws BusinessException {@code APPROVER_NOT_FOUND} when a step has no suitable person
   */
  List<ApprovalStep> create(Change change, User subject, TargetSystem system) {
    List<Role> roles = new ArrayList<>(List.of(Role.MANAGER, Role.SYSTEM_OWNER));
    if (change.getRiskLevel() == RiskLevel.HIGH) {
      roles.add(Role.SECURITY);
    }
    Set<Long> excluded = new HashSet<>();
    excluded.add(change.getRequester().getId());
    excluded.add(subject.getId());
    Instant now = clock.instant();
    List<ApprovalStep> steps = new ArrayList<>();
    for (Role role : roles) {
      User approver =
          approverResolver
              .resolve(role, subject, system, excluded)
              .orElseThrow(() -> new BusinessException(ErrorCode.APPROVER_NOT_FOUND));
      excluded.add(approver.getId());
      steps.add(step(change, steps.size() + 1, role, approver, now));
    }
    return steps;
  }

  /**
   * Builds the step that a risk raised to HIGH adds to the end of a running chain, without storing
   * it. Nobody who has decided in the chain or still can decides again (R1, R9).
   *
   * @param chain the steps of the present revision
   * @param raisedBy who raises the risk and goes on to decide the present step, maybe as a delegate
   * @throws BusinessException {@code APPROVER_NOT_FOUND} when nobody is suitable
   */
  ApprovalStep securityStep(Change change, User subject, List<ApprovalStep> chain, User raisedBy) {
    Set<Long> excluded = new HashSet<>();
    excluded.add(change.getRequester().getId());
    excluded.add(subject.getId());
    excluded.add(raisedBy.getId());
    for (ApprovalStep step : chain) {
      excluded.add(step.getApprover().getId());
      if (step.getActedBy() != null) {
        excluded.add(step.getActedBy().getId());
      }
    }
    User approver =
        approverResolver
            .leastLoaded(Role.SECURITY, excluded)
            .orElseThrow(() -> new BusinessException(ErrorCode.APPROVER_NOT_FOUND));
    int order = chain.stream().mapToInt(ApprovalStep::getStepOrder).max().orElse(0) + 1;
    ApprovalStep step = step(change, order, Role.SECURITY, approver, clock.instant());
    step.setAddedByRiskRaise(true);
    return step;
  }

  private static ApprovalStep step(
      Change change, int order, Role role, User approver, Instant now) {
    ApprovalStep step = new ApprovalStep();
    step.setChange(change);
    step.setRevision(change.getRevision());
    step.setStepOrder(order);
    step.setRequiredRole(role);
    step.setApprover(approver);
    step.setCreatedAt(now);
    return step;
  }
}
