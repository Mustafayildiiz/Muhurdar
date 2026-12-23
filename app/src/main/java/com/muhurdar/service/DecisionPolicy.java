package com.muhurdar.service;

import com.muhurdar.core.exception.BusinessException;
import com.muhurdar.core.exception.ErrorCode;
import com.muhurdar.model.ApprovalStep;
import com.muhurdar.model.Change;
import com.muhurdar.model.ChangeStatus;
import com.muhurdar.model.Decision;
import com.muhurdar.model.RoleEntity;
import com.muhurdar.model.User;
import com.muhurdar.repository.AccessRequestDetailRepository;
import java.util.List;
import org.springframework.stereotype.Component;

/**
 * Who may decide on a record now (R1, R2, R9, R10). The decision itself and the actions offered for
 * a record both ask here; {@code ApprovalStepRepository.DECIDABLE} is the same rule as a query.
 */
@Component
class DecisionPolicy {

  private final DelegationResolver delegationResolver;
  private final AccessRequestDetailRepository accessRequestRepository;

  DecisionPolicy(
      DelegationResolver delegationResolver,
      AccessRequestDetailRepository accessRequestRepository) {
    this.delegationResolver = delegationResolver;
    this.accessRequestRepository = accessRequestRepository;
  }

  /**
   * The step a user may decide, or the reason why not.
   *
   * @param objection null when the user may decide
   */
  record Turn(ApprovalStep step, boolean asDelegate, ErrorCode objection) {

    private static Turn denied(ErrorCode objection) {
      return new Turn(null, false, objection);
    }

    boolean isAllowed() {
      return objection == null;
    }
  }

  /**
   * @throws BusinessException with the code of the violated rule
   */
  Turn require(Change change, List<ApprovalStep> steps, User user) {
    Turn turn = turnOf(change, steps, user);
    if (!turn.isAllowed()) {
      throw new BusinessException(turn.objection());
    }
    return turn;
  }

  /**
   * @param steps steps of the record in their order; the ones of older revisions do not count (R4)
   */
  Turn turnOf(Change change, List<ApprovalStep> steps, User user) {
    if (change.getStatus() != ChangeStatus.PENDING_APPROVAL) {
      return Turn.denied(ErrorCode.INVALID_STATE_TRANSITION);
    }
    if (isAbout(change, user)) {
      return Turn.denied(ErrorCode.SELF_APPROVAL_FORBIDDEN);
    }
    List<ApprovalStep> chain =
        steps.stream().filter(step -> step.getRevision() == change.getRevision()).toList();
    if (chain.stream().anyMatch(step -> isSame(step.getActedBy(), user))) {
      return Turn.denied(ErrorCode.DUPLICATE_APPROVER);
    }
    List<ApprovalStep> open =
        chain.stream().filter(step -> step.getDecision() == Decision.PENDING).toList();
    if (open.isEmpty()) {
      return Turn.denied(ErrorCode.NOT_STEP_APPROVER);
    }
    ApprovalStep current = open.getFirst();
    if (answersFor(current, user)) {
      return new Turn(current, !isSame(current.getApprover(), user), null);
    }
    if (open.stream().skip(1).anyMatch(step -> answersFor(step, user))) {
      return Turn.denied(ErrorCode.NOT_YOUR_TURN);
    }
    return Turn.denied(
        delegationResolver.wasDelegate(user, current.getApprover(), current.getRequiredRole())
            ? ErrorCode.DELEGATION_EXPIRED
            : ErrorCode.NOT_STEP_APPROVER);
  }

  /** The approver or a present delegate, as long as the person still has the role of the step. */
  private boolean answersFor(ApprovalStep step, User user) {
    return user.getRoles().stream()
            .map(RoleEntity::getName)
            .anyMatch(step.getRequiredRole()::equals)
        && (isSame(step.getApprover(), user)
            || delegationResolver.isDelegate(user, step.getApprover(), step.getRequiredRole()));
  }

  /** Whether the user asked for the record or would receive the requested permission (R1). */
  private boolean isAbout(Change change, User user) {
    return isSame(change.getRequester(), user)
        || accessRequestRepository
            .findById(change.getId())
            .filter(request -> isSame(request.getTargetUser(), user))
            .isPresent();
  }

  private static boolean isSame(User person, User user) {
    return person != null && person.getId().equals(user.getId());
  }
}
