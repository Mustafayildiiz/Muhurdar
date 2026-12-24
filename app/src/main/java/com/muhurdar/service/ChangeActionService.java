package com.muhurdar.service;

import com.muhurdar.dto.ChangeAction;
import com.muhurdar.model.ApprovalStep;
import com.muhurdar.model.Change;
import com.muhurdar.model.ChangeStatus;
import com.muhurdar.model.ChangeType;
import com.muhurdar.model.RiskLevel;
import com.muhurdar.model.User;
import java.util.ArrayList;
import java.util.List;
import org.springframework.stereotype.Service;

/** Tells which actions a record offers to a user; every action still checks its rules itself. */
@Service
public class ChangeActionService {

  private final DecisionPolicy decisionPolicy;

  public ChangeActionService(DecisionPolicy decisionPolicy) {
    this.decisionPolicy = decisionPolicy;
  }

  List<ChangeAction> allowedActions(Change change, List<ApprovalStep> steps, User user) {
    List<ChangeAction> actions = new ArrayList<>();
    if (isRequester(change, user) && change.getStatus() == ChangeStatus.DRAFT) {
      if (change.getType() == ChangeType.SYSTEM_CHANGE) {
        actions.add(ChangeAction.EDIT);
      }
      // Also for an incomplete draft: submitting it tells what is missing.
      actions.add(ChangeAction.SUBMIT);
    }
    if (decisionPolicy.turnOf(change, steps, user).isAllowed()) {
      actions.add(ChangeAction.APPROVE);
      actions.add(ChangeAction.REJECT);
      if (change.getRiskLevel().isLowerThan(RiskLevel.HIGH)) {
        actions.add(ChangeAction.RAISE_RISK);
      }
    }
    return List.copyOf(actions);
  }

  boolean isRequester(Change change, User user) {
    return change.getRequester().getId().equals(user.getId());
  }
}
