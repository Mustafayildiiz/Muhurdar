package com.muhurdar.web;

import com.muhurdar.dto.ApprovalStepResponse;
import com.muhurdar.dto.ChangeAction;
import com.muhurdar.dto.ChangeDetail;
import com.muhurdar.dto.PendingApproval;
import com.muhurdar.model.ChangeType;
import com.muhurdar.model.Decision;

/**
 * A record that waits for the decision of the user, as the decision buttons need it.
 *
 * @param path address below which the decisions are sent
 * @param nextRole who decides after an approval; null when it is the last one
 * @param grants whether the last approval also grants the requested permission
 */
public record DecisionTarget(
    String path, String displayNo, String title, Long version, RoleView nextRole, boolean grants) {

  static DecisionTarget of(PendingApproval pending) {
    return new DecisionTarget(
        ApprovalPageController.PATH + "/" + pending.change().id(),
        pending.change().displayNo(),
        pending.change().title(),
        pending.version(),
        pending.nextRole() == null ? null : RoleView.of(pending.nextRole()),
        pending.change().type() == ChangeType.ACCESS_REQUEST);
  }

  /**
   * @return null when the user may not decide on the record now
   */
  static DecisionTarget of(ChangeDetail change) {
    if (!change.allowedActions().contains(ChangeAction.APPROVE)) {
      return null;
    }
    return new DecisionTarget(
        ChangePageController.PATH + "/" + change.id(),
        change.displayNo(),
        change.title(),
        change.version(),
        change.approvalSteps().stream()
            .filter(step -> step.revision() == change.revision())
            .filter(step -> step.decision() == Decision.PENDING)
            .skip(1)
            .map(ApprovalStepResponse::requiredRole)
            .map(RoleView::of)
            .findFirst()
            .orElse(null),
        change.type() == ChangeType.ACCESS_REQUEST);
  }
}
