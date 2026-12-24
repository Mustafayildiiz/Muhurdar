package com.muhurdar.service;

import com.muhurdar.core.exception.BusinessException;
import com.muhurdar.core.exception.ErrorCode;
import com.muhurdar.model.ApprovalStep;
import com.muhurdar.model.Change;
import com.muhurdar.model.ChangeStatus;
import com.muhurdar.model.Decision;
import com.muhurdar.model.Role;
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
    if (hasActed(chain, user)) {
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

  /**
   * Who may decide a step in place of its approver once it is its turn; the rules are those of
   * {@link #turnOf}.
   *
   * @param chain the steps of the revision
   */
  List<User> delegatesFor(Change change, ApprovalStep step, List<ApprovalStep> chain) {
    return delegationResolver.delegatesOf(step.getApprover(), step.getRequiredRole()).stream()
        .filter(User::isActive)
        .filter(user -> hasRole(user, step.getRequiredRole()))
        .filter(user -> !isAbout(change, user) && !hasActed(chain, user))
        .toList();
  }

  /** The approver or a present delegate, as long as the person still has the role of the step. */
  private boolean answersFor(ApprovalStep step, User user) {
    return hasRole(user, step.getRequiredRole())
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

  /** R9: nobody decides twice in one chain. */
  private static boolean hasActed(List<ApprovalStep> chain, User user) {
    return chain.stream().anyMatch(step -> isSame(step.getActedBy(), user));
  }

  private static boolean hasRole(User user, Role role) {
    return user.getRoles().stream().map(RoleEntity::getName).anyMatch(role::equals);
  }

  private static boolean isSame(User person, User user) {
    return person != null && person.getId().equals(user.getId());
  }
}
