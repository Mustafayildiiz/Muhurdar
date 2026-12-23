package com.muhurdar.service;

import com.muhurdar.dto.ChangeAction;
import com.muhurdar.model.Change;
import com.muhurdar.model.ChangeStatus;
import com.muhurdar.model.ChangeType;
import com.muhurdar.model.User;
import java.util.ArrayList;
import java.util.List;
import org.springframework.stereotype.Service;

/** Tells which actions a record offers to a user; every action still checks its rules itself. */
@Service
public class ChangeActionService {

  public List<ChangeAction> allowedActions(Change change, User user) {
    List<ChangeAction> actions = new ArrayList<>();
    if (isRequester(change, user)
        && change.getType() == ChangeType.SYSTEM_CHANGE
        && change.getStatus() == ChangeStatus.DRAFT) {
      actions.add(ChangeAction.EDIT);
    }
    return List.copyOf(actions);
  }

  boolean isRequester(Change change, User user) {
    return change.getRequester().getId().equals(user.getId());
  }
}
