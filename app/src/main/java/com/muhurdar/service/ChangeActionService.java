package com.muhurdar.service;

import com.muhurdar.dto.ChangeAction;
import com.muhurdar.model.ApprovalStep;
import com.muhurdar.model.Change;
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
  private final RevocationPolicy revocationPolicy;

  public ChangeActionService(DecisionPolicy decisionPolicy, RevocationPolicy revocationPolicy) {
    this.decisionPolicy = decisionPolicy;
    this.revocationPolicy = revocationPolicy;
  }

  List<ChangeAction> allowedActions(Change change, List<ApprovalStep> steps, User user) {
    List<ChangeAction> actions = new ArrayList<>();
    if (isRequester(change, user)) {
      actions.addAll(ofRequester(change));
    }
    if (decisionPolicy.turnOf(change, steps, user).isAllowed()) {
      actions.add(ChangeAction.APPROVE);
      actions.add(ChangeAction.REJECT);
      if (change.getRiskLevel().isLowerThan(RiskLevel.HIGH)) {
        actions.add(ChangeAction.RAISE_RISK);
      }
    }
    if (revocationPolicy.canRevokeGrantOf(change, user)) {
      actions.add(ChangeAction.REVOKE_PERMISSION);
    }
    return List.copyOf(actions);
  }

  private static List<ChangeAction> ofRequester(Change change) {
    boolean systemChange = change.getType() == ChangeType.SYSTEM_CHANGE;
    return switch (change.getStatus()) {
      // Submitting is also offered for an incomplete draft: it tells what is missing.
      case DRAFT ->
          change.getType() == ChangeType.ACCESS_REVOKE
              ? List.of(ChangeAction.SUBMIT, ChangeAction.CANCEL)
              : List.of(ChangeAction.EDIT, ChangeAction.SUBMIT, ChangeAction.CANCEL);
      case PENDING_APPROVAL -> List.of(ChangeAction.CANCEL);
      case APPROVED ->
          systemChange
              ? List.of(ChangeAction.EDIT, ChangeAction.CANCEL, ChangeAction.START)
              : List.of(ChangeAction.CANCEL);
      case IN_PROGRESS -> List.of(ChangeAction.RECORD_RESULT);
      case IMPLEMENTED -> List.of(ChangeAction.CLOSE);
      case CLOSED, CANCELLED -> List.of();
    };
  }

  boolean isRequester(Change change, User user) {
    return change.getRequester().getId().equals(user.getId());
  }
}
