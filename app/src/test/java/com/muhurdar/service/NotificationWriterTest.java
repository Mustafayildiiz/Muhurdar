package com.muhurdar.service;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import com.muhurdar.core.exception.BusinessException;
import com.muhurdar.model.ApprovalStep;
import com.muhurdar.model.Change;
import com.muhurdar.model.ChangeType;
import com.muhurdar.model.Decision;
import com.muhurdar.model.Notification;
import com.muhurdar.model.Permission;
import com.muhurdar.model.Role;
import com.muhurdar.model.User;
import com.muhurdar.model.UserPermission;
import com.muhurdar.repository.ApprovalStepRepository;
import com.muhurdar.repository.ChangeRepository;
import com.muhurdar.repository.NotificationRepository;
import com.muhurdar.repository.UserPermissionRepository;
import com.muhurdar.repository.UserRepository;
import com.muhurdar.support.MutableClock;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

/** Expectations read "receiver key arguments". */
class NotificationWriterTest {

  private static final Instant NOW = Instant.parse("2026-12-24T09:00:00Z");
  private static final Long ID = 7L;

  private final ChangeRepository changeRepository = mock(ChangeRepository.class);
  private final ApprovalStepRepository stepRepository = mock(ApprovalStepRepository.class);
  private final UserPermissionRepository permissionRepository =
      mock(UserPermissionRepository.class);
  private final UserRepository userRepository = mock(UserRepository.class);
  private final NotificationRepository notificationRepository = mock(NotificationRepository.class);
  private final DecisionPolicy decisionPolicy = mock(DecisionPolicy.class);
  private final NotificationWriter writer =
      new NotificationWriter(
          changeRepository,
          stepRepository,
          permissionRepository,
          userRepository,
          notificationRepository,
          decisionPolicy,
          new MutableClock(NOW));

  private final User requester = user(1L);
  private final User manager = user(2L);
  private final User delegate = user(3L);
  private final User owner = user(4L);
  private final Change change = new Change();
  private final ApprovalStep first = step(11L, manager);
  private final ApprovalStep second = step(12L, owner);
  private final List<ApprovalStep> chain = List.of(first, second);
  private final List<String> written = new ArrayList<>();

  @BeforeEach
  void prepare() {
    change.setId(ID);
    change.setType(ChangeType.SYSTEM_CHANGE);
    change.setRequester(requester);
    change.setRevision(2);
    when(changeRepository.findById(ID)).thenReturn(Optional.of(change));
    when(stepRepository.findByChangeIdAndRevisionOrderByStepOrderAsc(ID, 2)).thenReturn(chain);
    when(decisionPolicy.delegatesFor(change, first, chain)).thenReturn(List.of(delegate));
    when(notificationRepository.save(any()))
        .thenAnswer(
            call -> {
              Notification notification = call.getArgument(0);
              assertEquals(NOW, notification.getCreatedAt());
              written.add(
                  notification.getUser().getId()
                      + " "
                      + notification.getMessageKey().replace("notification.", "")
                      + " "
                      + String.join(" ", notification.getMessageArgs()));
              return notification;
            });
  }

  @Test
  void turnIsForTheApproverAndTheDelegate() {
    writer.onTurn(new ApprovalTurnEvent(ID, 11L));

    assertEquals(List.of("2 turn CHG-7", "3 turn_as_delegate CHG-7"), written);
  }

  @Test
  void editingAnApprovedRecordTellsNobody() {
    writer.onReturnToDraft(returned(ChangeReturnedToDraftEvent.Reason.EDITED_AFTER_APPROVAL));
    assertEquals(List.of(), written);

    writer.onReturnToDraft(returned(ChangeReturnedToDraftEvent.Reason.REJECTED));
    writer.onReturnToDraft(returned(ChangeReturnedToDraftEvent.Reason.RISK_RAISED_DURATION));
    writer.onApproval(new ChangeApprovedEvent(ID));
    assertEquals(
        List.of("1 rejected CHG-7", "1 returned_for_duration CHG-7 30", "1 approved CHG-7"),
        written);
  }

  @Test
  void cancellationIsToldOncePerPerson() {
    writer.onCancellation(new ChangeCancelledEvent(ID, 11L));
    assertEquals(List.of("2 cancelled CHG-7", "3 cancelled CHG-7"), written);

    written.clear();
    first.setActedBy(delegate);
    second.setActedBy(owner);
    writer.onCancellation(new ChangeCancelledEvent(ID, null));
    assertEquals(List.of("3 cancelled CHG-7", "4 cancelled CHG-7"), written);
  }

  @Test
  void permissionIsForItsHolder() {
    Permission permission = new Permission();
    permission.setCode("ERP.REPORT_VIEW");
    UserPermission held = new UserPermission();
    held.setUser(owner);
    held.setPermission(permission);
    held.setGrantedByChange(change);
    held.setRevokedByChange(change);
    when(permissionRepository.findById(50L)).thenReturn(Optional.of(held));

    writer.onGrant(new PermissionGrantedEvent(50L));
    writer.onRevocation(new PermissionRevokedEvent(50L));
    assertEquals(
        List.of("4 permission_granted ERP.REPORT_VIEW", "4 permission_revoked ERP.REPORT_VIEW"),
        written);

    written.clear();
    held.setUser(requester);
    writer.onRevocation(new PermissionRevokedEvent(50L));
    assertEquals(List.of(), written, "revoked it themselves");
  }

  @Test
  void requesterHearsOfAFailedGrant() {
    change.setType(ChangeType.ACCESS_REQUEST);

    writer.onFailedGrant(new PermissionGrantFailedEvent(ID, "ERP.REPORT_VIEW"));

    assertEquals(List.of("1 permission_grant_failed ACR-7 ERP.REPORT_VIEW"), written);
  }

  @Test
  void reassignmentTellsWhetherItIsTheTurn() {
    writer.onReassignment(new StepReassignedEvent(ID, 12L));
    assertEquals(List.of("4 later_step_reassigned CHG-7"), written);

    written.clear();
    writer.onReassignment(new StepReassignedEvent(ID, 11L));
    assertEquals(List.of("2 step_reassigned CHG-7", "3 turn_as_delegate CHG-7"), written);
  }

  @Test
  void everyAdministratorHearsOfAStepWithoutApprover() {
    owner.setFullName("Murat Çelik");
    when(userRepository.findActiveByRole(Role.ADMIN)).thenReturn(List.of(user(8L), user(9L)));

    writer.onStepWithoutApprover(new StepWithoutApproverEvent(ID, 12L));

    assertEquals(
        List.of(
            "8 step_without_approver CHG-7 Murat Çelik",
            "9 step_without_approver CHG-7 Murat Çelik"),
        written);
  }

  @Test
  void unknownStepIsReported() {
    assertThrows(BusinessException.class, () -> writer.onTurn(new ApprovalTurnEvent(ID, 99L)));
  }

  private static ChangeReturnedToDraftEvent returned(ChangeReturnedToDraftEvent.Reason reason) {
    return new ChangeReturnedToDraftEvent(ID, reason);
  }

  private static User user(Long id) {
    User user = new User();
    user.setId(id);
    return user;
  }

  private static ApprovalStep step(Long id, User approver) {
    ApprovalStep step = new ApprovalStep();
    step.setId(id);
    step.setApprover(approver);
    step.setDecision(Decision.PENDING);
    return step;
  }
}
