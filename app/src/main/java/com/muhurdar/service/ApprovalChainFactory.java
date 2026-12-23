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
      ApprovalStep step = new ApprovalStep();
      step.setChange(change);
      step.setRevision(change.getRevision());
      step.setStepOrder(steps.size() + 1);
      step.setRequiredRole(role);
      step.setApprover(approver);
      step.setCreatedAt(now);
      steps.add(step);
    }
    return steps;
  }
}
