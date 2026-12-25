package com.muhurdar.service;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.inOrder;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

import com.muhurdar.model.AccessRequestDetail;
import com.muhurdar.model.ApprovalStep;
import com.muhurdar.model.AuditAction;
import com.muhurdar.model.Change;
import com.muhurdar.model.ChangeStatus;
import com.muhurdar.model.ChangeType;
import com.muhurdar.model.Decision;
import com.muhurdar.model.Permission;
import com.muhurdar.model.Role;
import com.muhurdar.model.SystemChangeDetail;
import com.muhurdar.model.TargetSystem;
import com.muhurdar.model.User;
import com.muhurdar.repository.AccessRequestDetailRepository;
import com.muhurdar.repository.ApprovalStepRepository;
import com.muhurdar.repository.ChangeRepository;
import com.muhurdar.repository.SystemChangeDetailRepository;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.mockito.InOrder;
import org.springframework.context.ApplicationEventPublisher;

class StepReassignmentServiceTest {

  private static final Long ID = 7L;
  private static final UserDeactivatedEvent DEACTIVATED = new UserDeactivatedEvent(4L);

  private final ChangeRepository changeRepository = mock(ChangeRepository.class);
  private final ApprovalStepRepository stepRepository = mock(ApprovalStepRepository.class);
  private final SystemChangeDetailRepository systemChangeRepository =
      mock(SystemChangeDetailRepository.class);
  private final AccessRequestDetailRepository accessRequestRepository =
      mock(AccessRequestDetailRepository.class);
  private final ApproverResolver approverResolver = mock(ApproverResolver.class);
  private final AuditService auditService = mock(AuditService.class);
  private final ApplicationEventPublisher eventPublisher = mock(ApplicationEventPublisher.class);
  private final StepReassignmentService service =
      new StepReassignmentService(
          changeRepository,
          stepRepository,
          systemChangeRepository,
          accessRequestRepository,
          approverResolver,
          auditService,
          eventPublisher);

  private final User requester = user(1L);
  private final User manager = user(2L);
  private final User delegate = user(3L);
  private final User owner = user(4L);
  private final User security = user(5L);
  private final User successor = user(6L);
  private final TargetSystem system = new TargetSystem();
  private final Change change = new Change();
  private final ApprovalStep first = step(11L, Role.MANAGER, manager);
  private final ApprovalStep second = step(12L, Role.SYSTEM_OWNER, owner);
  private final ApprovalStep third = step(13L, Role.SECURITY, security);

  @BeforeEach
  void prepare() {
    change.setId(ID);
    change.setType(ChangeType.SYSTEM_CHANGE);
    change.setRequester(requester);
    change.setRevision(2);
    first.setDecision(Decision.APPROVED);
    first.setActedBy(delegate);
    SystemChangeDetail detail = new SystemChangeDetail();
    detail.setTargetSystem(system);
    when(systemChangeRepository.findById(ID)).thenReturn(Optional.of(detail));
    when(stepRepository.findChangeIdsWaitingFor(4L)).thenReturn(List.of(ID));
    when(changeRepository.findByIdForUpdate(ID)).thenReturn(Optional.of(change));
    when(stepRepository.findByChangeIdAndRevisionOrderByStepOrderAsc(ID, 2))
        .thenReturn(List.of(first, second, third));
  }

  @Test
  @Tag("R1")
  @Tag("R9")
  @Tag("R7")
  void openStepGoesToSomebodyWhoHasNoPartInTheChain() {
    // Neither the requester nor anybody who has decided, could decide or was replaced.
    when(approverResolver.resolve(Role.SYSTEM_OWNER, requester, system, Set.of(1L, 2L, 3L, 4L, 5L)))
        .thenReturn(Optional.of(successor));

    service.onDeactivation(DEACTIVATED);

    assertSame(successor, second.getApprover());
    assertEquals(Decision.PENDING, second.getDecision());
    assertSame(manager, first.getApprover());
    assertEquals(Decision.APPROVED, first.getDecision());
    assertSame(security, third.getApprover());
    InOrder order = inOrder(changeRepository, stepRepository, auditService);
    order.verify(changeRepository).findByIdForUpdate(ID);
    order.verify(stepRepository).findByChangeIdAndRevisionOrderByStepOrderAsc(ID, 2);
    order.verify(stepRepository).saveAndFlush(second);
    order
        .verify(auditService)
        .record(
            AuditAction.STEP_REASSIGNED,
            "APPROVAL_STEP",
            12L,
            null,
            Map.of("changeId", ID, "fromApproverId", 4L, "toApproverId", 6L));
    verify(eventPublisher).publishEvent(new StepReassignedEvent(ID, 12L));
  }

  @Test
  @Tag("R1")
  @Tag("R9")
  void targetUserOfAnAccessRequestIsTheSubject() {
    User target = user(8L);
    Permission permission = new Permission();
    permission.setSystem(system);
    AccessRequestDetail request = new AccessRequestDetail();
    request.setTargetUser(target);
    request.setPermission(permission);
    change.setType(ChangeType.ACCESS_REQUEST);
    when(accessRequestRepository.findById(ID)).thenReturn(Optional.of(request));
    when(approverResolver.resolve(
            Role.SYSTEM_OWNER, target, system, Set.of(1L, 2L, 3L, 4L, 5L, 8L)))
        .thenReturn(Optional.of(successor));

    service.onDeactivation(DEACTIVATED);

    assertSame(successor, second.getApprover());
  }

  @Test
  void stepWaitsWhenNobodyIsSuitable() {
    when(approverResolver.resolve(any(), any(), any(), any())).thenReturn(Optional.empty());

    service.onDeactivation(DEACTIVATED);

    assertSame(owner, second.getApprover());
    assertEquals(Decision.PENDING, second.getDecision());
    verify(eventPublisher).publishEvent(new StepWithoutApproverEvent(ID, 12L));
    verify(stepRepository, never()).saveAndFlush(any());
    verifyNoInteractions(auditService);
  }

  @Test
  void stepDecidedBeforeTheRecordWasLockedIsKept() {
    second.setDecision(Decision.APPROVED);

    service.onDeactivation(DEACTIVATED);

    assertSame(owner, second.getApprover());
    verifyNoInteractions(approverResolver, auditService, eventPublisher);
  }

  @Test
  @Tag("R7")
  void retryIsAnActOfTheSystem() {
    change.setStatus(ChangeStatus.PENDING_APPROVAL);
    owner.setActive(false);
    when(approverResolver.resolve(Role.SYSTEM_OWNER, requester, system, Set.of(1L, 2L, 3L, 4L, 5L)))
        .thenReturn(Optional.of(successor));

    service.retry(ID);

    assertSame(successor, second.getApprover());
    assertSame(security, third.getApprover());
    verify(auditService)
        .recordSystem(
            AuditAction.STEP_REASSIGNED,
            "APPROVAL_STEP",
            12L,
            null,
            Map.of("changeId", ID, "fromApproverId", 4L, "toApproverId", 6L));
    verify(eventPublisher).publishEvent(new StepReassignedEvent(ID, 12L));
  }

  @Test
  void retryThatFindsNobodyIsSilent() {
    change.setStatus(ChangeStatus.PENDING_APPROVAL);
    owner.setActive(false);
    when(approverResolver.resolve(any(), any(), any(), any())).thenReturn(Optional.empty());

    service.retry(ID);

    assertSame(owner, second.getApprover());
    verifyNoInteractions(auditService, eventPublisher);
  }

  @Test
  void retryLeavesARecordAloneThatIsNoLongerWaiting() {
    change.setStatus(ChangeStatus.CANCELLED);
    owner.setActive(false);

    service.retry(ID);

    verifyNoInteractions(approverResolver, auditService, eventPublisher);
  }

  private static ApprovalStep step(Long id, Role role, User approver) {
    ApprovalStep step = new ApprovalStep();
    step.setId(id);
    step.setRequiredRole(role);
    step.setApprover(approver);
    return step;
  }

  private static User user(Long id) {
    User user = new User();
    user.setId(id);
    user.setActive(true);
    return user;
  }
}
