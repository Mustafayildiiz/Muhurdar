package com.muhurdar.service;

import com.muhurdar.core.exception.BusinessException;
import com.muhurdar.core.exception.ErrorCode;
import com.muhurdar.model.ApprovalStep;
import com.muhurdar.model.Change;
import com.muhurdar.model.Decision;
import com.muhurdar.model.Notification;
import com.muhurdar.model.NotificationType;
import com.muhurdar.model.Role;
import com.muhurdar.model.User;
import com.muhurdar.model.UserPermission;
import com.muhurdar.repository.ApprovalStepRepository;
import com.muhurdar.repository.ChangeRepository;
import com.muhurdar.repository.NotificationRepository;
import com.muhurdar.repository.UserPermissionRepository;
import com.muhurdar.repository.UserRepository;
import java.time.Clock;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import org.springframework.context.event.EventListener;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

/**
 * Turns business events into notifications (docs/modules/notification.md). It runs in the
 * transaction of the event, so nobody hears of something that was rolled back.
 */
@Component
@Transactional(propagation = Propagation.MANDATORY)
public class NotificationWriter {

  private final ChangeRepository changeRepository;
  private final ApprovalStepRepository stepRepository;
  private final UserPermissionRepository userPermissionRepository;
  private final UserRepository userRepository;
  private final NotificationRepository notificationRepository;
  private final DecisionPolicy decisionPolicy;
  private final Clock clock;

  NotificationWriter(
      ChangeRepository changeRepository,
      ApprovalStepRepository stepRepository,
      UserPermissionRepository userPermissionRepository,
      UserRepository userRepository,
      NotificationRepository notificationRepository,
      DecisionPolicy decisionPolicy,
      Clock clock) {
    this.changeRepository = changeRepository;
    this.stepRepository = stepRepository;
    this.userPermissionRepository = userPermissionRepository;
    this.userRepository = userRepository;
    this.notificationRepository = notificationRepository;
    this.decisionPolicy = decisionPolicy;
    this.clock = clock;
  }

  @EventListener
  public void onTurn(ApprovalTurnEvent event) {
    Change change = found(changeRepository.findById(event.changeId()));
    List<ApprovalStep> chain = chainOf(change);
    ApprovalStep step = stepOf(chain, event.stepId());
    notify(step.getApprover(), change, NotificationType.TURN, displayNo(change));
    notifyDelegates(change, step, chain);
  }

  /** Whoever edits an approved record does not have to be told that it is a draft again. */
  @EventListener
  public void onReturnToDraft(ChangeReturnedToDraftEvent event) {
    Change change = found(changeRepository.findById(event.changeId()));
    switch (event.reason()) {
      case REJECTED ->
          notify(change.getRequester(), change, NotificationType.REJECTED, displayNo(change));
      case RISK_RAISED_DURATION ->
          notify(
              change.getRequester(),
              change,
              NotificationType.RETURNED_FOR_DURATION,
              displayNo(change),
              String.valueOf(AccessDurationPolicy.MAX_DAYS_HIGH_RISK));
      case EDITED_AFTER_APPROVAL -> {}
    }
  }

  @EventListener
  public void onApproval(ChangeApprovedEvent event) {
    Change change = found(changeRepository.findById(event.changeId()));
    notify(change.getRequester(), change, NotificationType.APPROVED, displayNo(change));
  }

  /**
   * Only the requester cancels, so this is for the others who have dealt with the record: those who
   * have decided and those whose turn it was. Later approvers have not heard of it yet.
   */
  @EventListener
  public void onCancellation(ChangeCancelledEvent event) {
    Change change = found(changeRepository.findById(event.changeId()));
    List<ApprovalStep> chain = chainOf(change);
    Map<Long, User> receivers = new LinkedHashMap<>();
    for (ApprovalStep step : chain) {
      if (step.getActedBy() != null) {
        receivers.put(step.getActedBy().getId(), step.getActedBy());
      }
    }
    if (event.openStepId() != null) {
      ApprovalStep open = stepOf(chain, event.openStepId());
      receivers.put(open.getApprover().getId(), open.getApprover());
      decisionPolicy
          .delegatesFor(change, open, chain)
          .forEach(delegate -> receivers.put(delegate.getId(), delegate));
    }
    receivers
        .values()
        .forEach(user -> notify(user, change, NotificationType.CANCELLED, displayNo(change)));
  }

  @EventListener
  public void onGrant(PermissionGrantedEvent event) {
    UserPermission granted = found(userPermissionRepository.findById(event.userPermissionId()));
    notify(
        granted.getUser(),
        granted.getGrantedByChange(),
        NotificationType.PERMISSION_GRANTED,
        granted.getPermission().getCode());
  }

  /** The reason is in the record; the message must not name permissions of the target user. */
  @EventListener
  public void onFailedGrant(PermissionGrantFailedEvent event) {
    Change change = found(changeRepository.findById(event.changeId()));
    notify(
        change.getRequester(),
        change,
        NotificationType.PERMISSION_GRANT_FAILED,
        displayNo(change),
        event.permissionCode());
  }

  /** Not for users who gave the permission back themselves. */
  @EventListener
  public void onRevocation(PermissionRevokedEvent event) {
    UserPermission revoked = found(userPermissionRepository.findById(event.userPermissionId()));
    Change revocation = revoked.getRevokedByChange();
    if (!revocation.getRequester().getId().equals(revoked.getUser().getId())) {
      notify(
          revoked.getUser(),
          revocation,
          NotificationType.PERMISSION_REVOKED,
          revoked.getPermission().getCode());
    }
  }

  /** The new approver of a later step also hears of its turn when that comes. */
  @EventListener
  public void onReassignment(StepReassignedEvent event) {
    Change change = found(changeRepository.findById(event.changeId()));
    List<ApprovalStep> chain = chainOf(change);
    ApprovalStep step = stepOf(chain, event.stepId());
    boolean turn =
        chain.stream()
            .filter(other -> other.getDecision() == Decision.PENDING)
            .findFirst()
            .filter(current -> current.getId().equals(step.getId()))
            .isPresent();
    notify(
        step.getApprover(),
        change,
        turn ? NotificationType.STEP_REASSIGNED : NotificationType.LATER_STEP_REASSIGNED,
        displayNo(change));
    if (turn) {
      notifyDelegates(change, step, chain);
    }
  }

  /** Administrators cannot open the record, so the message has to say everything. */
  @EventListener
  public void onStepWithoutApprover(StepWithoutApproverEvent event) {
    Change change = found(changeRepository.findById(event.changeId()));
    ApprovalStep step = stepOf(chainOf(change), event.stepId());
    for (User administrator : userRepository.findActiveByRole(Role.ADMIN)) {
      notify(
          administrator,
          change,
          NotificationType.STEP_WITHOUT_APPROVER,
          displayNo(change),
          step.getApprover().getFullName());
    }
  }

  private void notifyDelegates(Change change, ApprovalStep step, List<ApprovalStep> chain) {
    for (User delegate : decisionPolicy.delegatesFor(change, step, chain)) {
      notify(delegate, change, NotificationType.TURN_AS_DELEGATE, displayNo(change));
    }
  }

  private void notify(User receiver, Change change, NotificationType type, String... arguments) {
    Notification notification = new Notification();
    notification.setUser(receiver);
    notification.setChange(change);
    notification.setMessageKey(type.messageKey());
    notification.setMessageArgs(List.of(arguments));
    notification.setCreatedAt(clock.instant());
    notificationRepository.save(notification);
  }

  private static String displayNo(Change change) {
    return change.getType().displayNo(change.getId());
  }

  private List<ApprovalStep> chainOf(Change change) {
    return stepRepository.findByChangeIdAndRevisionOrderByStepOrderAsc(
        change.getId(), change.getRevision());
  }

  private static ApprovalStep stepOf(List<ApprovalStep> chain, Long stepId) {
    return found(chain.stream().filter(step -> step.getId().equals(stepId)).findFirst());
  }

  private static <T> T found(Optional<T> entity) {
    return entity.orElseThrow(() -> new BusinessException(ErrorCode.NOT_FOUND));
  }
}
