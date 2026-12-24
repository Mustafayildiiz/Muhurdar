package com.muhurdar.service;

import static org.junit.jupiter.api.Assertions.assertAll;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.verifyNoMoreInteractions;
import static org.mockito.Mockito.when;

import com.muhurdar.core.exception.BusinessException;
import com.muhurdar.core.exception.ErrorCode;
import com.muhurdar.core.security.CurrentUser;
import com.muhurdar.dto.ChangeDetail;
import com.muhurdar.dto.DecisionRequest;
import com.muhurdar.dto.PageResponse;
import com.muhurdar.dto.PendingApproval;
import com.muhurdar.mapper.ChangeMapperImpl;
import com.muhurdar.model.ApprovalStep;
import com.muhurdar.model.AuditAction;
import com.muhurdar.model.Change;
import com.muhurdar.model.ChangeStatus;
import com.muhurdar.model.ChangeType;
import com.muhurdar.model.Decision;
import com.muhurdar.model.Role;
import com.muhurdar.model.RoleEntity;
import com.muhurdar.model.User;
import com.muhurdar.repository.AccessRequestDetailRepository;
import com.muhurdar.repository.ApprovalStepRepository;
import com.muhurdar.repository.ChangeRepository;
import com.muhurdar.support.MutableClock;
import java.time.Instant;
import java.util.List;
import java.util.Map;
import java.util.Set;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.function.Executable;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.NullSource;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.data.domain.PageImpl;
import org.springframework.data.domain.PageRequest;

class ChangeDecisionServiceTest {

  private static final Instant NOW = Instant.parse("2026-12-24T09:00:00Z");
  private static final Long ID = 7L;
  private static final Long VERSION = 3L;

  private final CurrentUser currentUser = mock(CurrentUser.class);
  private final ChangeService changeService = mock(ChangeService.class);
  private final DelegationResolver delegationResolver = mock(DelegationResolver.class);
  private final ChangeRepository changeRepository = mock(ChangeRepository.class);
  private final ApprovalStepRepository stepRepository = mock(ApprovalStepRepository.class);
  private final AuditService auditService = mock(AuditService.class);
  private final ApplicationEventPublisher eventPublisher = mock(ApplicationEventPublisher.class);
  private final PermissionGranter permissionGranter = mock(PermissionGranter.class);
  private final ChangeDecisionService service =
      new ChangeDecisionService(
          currentUser,
          changeService,
          new DecisionPolicy(delegationResolver, mock(AccessRequestDetailRepository.class)),
          new ChangeTransitions(changeRepository, auditService, eventPublisher),
          permissionGranter,
          stepRepository,
          new ChangeMapperImpl(),
          auditService,
          eventPublisher,
          new MutableClock(NOW));

  private final User requester = user(1L, Role.EMPLOYEE);
  private final User manager = user(2L, Role.MANAGER);
  private final User delegate = user(3L, Role.MANAGER);
  private final User owner = user(4L, Role.SYSTEM_OWNER);
  private final User security = user(5L, Role.SECURITY);
  private final Change change = new Change();
  private final ApprovalStep first = step(31L, 1, Role.MANAGER, manager);
  private final ApprovalStep second = step(32L, 2, Role.SYSTEM_OWNER, owner);
  private final ApprovalStep third = step(33L, 3, Role.SECURITY, security);
  private final ChangeDetail expected = mock(ChangeDetail.class);

  @BeforeEach
  void prepare() {
    change.setId(ID);
    change.setType(ChangeType.SYSTEM_CHANGE);
    change.setTitle("Bakım");
    change.setRequester(requester);
    change.setStatus(ChangeStatus.PENDING_APPROVAL);
    change.setRevision(2);
    change.setVersion(VERSION);
    List.of(first, second, third).forEach(step -> step.setChange(change));
    when(stepRepository.findByChangeIdAndRevisionOrderByStepOrderAsc(ID, 2))
        .thenReturn(List.of(first, second, third));
    when(changeService.detail(ID)).thenReturn(expected);
    signIn(manager);
  }

  @Test
  @Tag("R2")
  @Tag("R7")
  void approvalOpensTheNextStep() {
    assertSame(expected, service.approve(ID, request(" Uygun\r\n")));

    assertAll(
        () -> assertEquals(Decision.APPROVED, first.getDecision()),
        () -> assertSame(manager, first.getActedBy()),
        () -> assertEquals("Uygun", first.getComment()),
        () -> assertEquals(NOW, first.getDecidedAt()),
        () -> assertEquals(Decision.PENDING, second.getDecision()),
        () -> assertEquals(ChangeStatus.PENDING_APPROVAL, change.getStatus()),
        () -> assertEquals(NOW, change.getUpdatedAt(), "raises the version of the record"));
    verify(changeRepository).saveAndFlush(change);
    verify(auditService)
        .record(
            AuditAction.STEP_APPROVED,
            "APPROVAL_STEP",
            31L,
            null,
            Map.of("changeId", ID, "stepOrder", 1, "actedById", 2L, "asDelegate", false));
    verifyNoMoreInteractions(auditService);
    verify(eventPublisher).publishEvent(new ApprovalTurnEvent(ID, second.getId()));
    verifyNoMoreInteractions(eventPublisher);
  }

  @Test
  @Tag("R3")
  void onlyTheLastApprovalOfAnAccessRequestGrantsThePermission() {
    change.setType(ChangeType.ACCESS_REQUEST);
    approved(first, manager);
    signIn(owner);
    service.approve(ID, request(null));
    verifyNoInteractions(permissionGranter);

    signIn(security);
    service.approve(ID, request(null));
    verify(permissionGranter).grant(change, NOW);
  }

  @Test
  @Tag("R3")
  @Tag("R7")
  @Tag("R9")
  void lastApprovalApprovesTheRecord() {
    approved(first, manager);
    approved(second, owner);
    signIn(security);

    service.approve(ID, request(null));

    assertEquals(ChangeStatus.APPROVED, change.getStatus());
    assertEquals(2, change.getRevision());
    assertNull(third.getComment());
    verify(auditService)
        .record(AuditAction.CHANGE_APPROVED, "CHANGE", ID, null, Map.of("revision", 2));
    verify(eventPublisher).publishEvent(new ChangeApprovedEvent(ID));
    verifyNoMoreInteractions(eventPublisher);
  }

  @Test
  @Tag("R10")
  void delegateIsRecordedAsTheOneWhoDecided() {
    signIn(delegate);
    when(delegationResolver.isDelegate(delegate, manager, Role.MANAGER)).thenReturn(true);

    service.approve(ID, request(null));

    assertSame(manager, first.getApprover());
    assertSame(delegate, first.getActedBy());
    assertTrue(first.isActedAsDelegate());
    verify(auditService)
        .record(
            AuditAction.STEP_APPROVED,
            "APPROVAL_STEP",
            31L,
            null,
            Map.of("changeId", ID, "stepOrder", 1, "actedById", 3L, "asDelegate", true));
  }

  @Test
  @Tag("R7")
  void rejectionStartsANewRevision() {
    approved(first, manager);
    signIn(owner);

    assertSame(expected, service.reject(ID, request("Plan eksik")));

    assertAll(
        () -> assertEquals(Decision.APPROVED, first.getDecision()),
        () -> assertEquals(Decision.REJECTED, second.getDecision()),
        () -> assertEquals("Plan eksik", second.getComment()),
        () -> assertEquals(Decision.VOID, third.getDecision()),
        () -> assertEquals(NOW, third.getDecidedAt()),
        () -> assertNull(third.getActedBy()),
        () -> assertEquals(ChangeStatus.DRAFT, change.getStatus()),
        () -> assertEquals(3, change.getRevision()));
    verify(auditService)
        .record(
            AuditAction.STEP_REJECTED,
            "APPROVAL_STEP",
            32L,
            null,
            Map.of("changeId", ID, "stepOrder", 2, "actedById", 4L, "comment", "Plan eksik"));
    verify(auditService)
        .record(
            AuditAction.STEPS_VOIDED,
            "APPROVAL_STEP",
            null,
            null,
            Map.of("changeId", ID, "stepIds", List.of(33L)));
    verify(auditService)
        .record(
            AuditAction.CHANGE_RETURNED_TO_DRAFT,
            "CHANGE",
            ID,
            null,
            Map.of("reason", "REJECTED", "newRevision", 3));
    verify(eventPublisher)
        .publishEvent(
            new ChangeReturnedToDraftEvent(ID, ChangeReturnedToDraftEvent.Reason.REJECTED));
  }

  @Test
  void decisionKeepsTheCommentOfARaisedRisk() {
    first.setComment("Riski yükselttim");
    service.approve(ID, request("Uygun"));
    assertEquals("Riski yükselttim\nUygun", first.getComment());

    approved(first, manager);
    second.setComment("Riski yükselttim");
    signIn(owner);
    service.approve(ID, request(null));
    assertEquals("Riski yükselttim", second.getComment());
  }

  @Test
  void rejectionOfTheLastStepVoidsNothing() {
    approved(first, manager);
    approved(second, owner);
    signIn(security);

    service.reject(ID, request("Riskli"));

    assertEquals(3, change.getRevision());
    verify(auditService, never()).record(eq(AuditAction.STEPS_VOIDED), any(), any(), any(), any());
  }

  @ParameterizedTest
  @NullSource
  @ValueSource(strings = {"", " \n "})
  void rejectionNeedsAComment(String comment) {
    assertRejected(ErrorCode.REJECT_COMMENT_REQUIRED, () -> service.reject(ID, request(comment)));
    assertNothingDecided();
  }

  @Test
  @Tag("R2")
  void ruleIsCheckedBeforeTheComment() {
    signIn(owner);

    assertRejected(ErrorCode.NOT_YOUR_TURN, () -> service.reject(ID, request(null)));
    assertRejected(ErrorCode.NOT_YOUR_TURN, () -> service.approve(ID, request(null)));
    assertNothingDecided();
  }

  @Test
  void secondDecisionHearsThatTheRecordHasChanged() {
    change.setStatus(ChangeStatus.DRAFT);

    assertRejected(
        ErrorCode.CONCURRENT_MODIFICATION,
        () -> service.approve(ID, new DecisionRequest(VERSION - 1, null)));
    assertRejected(ErrorCode.INVALID_STATE_TRANSITION, () -> service.approve(ID, request(null)));
    assertNothingDecided();
  }

  @Test
  void inactiveUserDecidesNothing() {
    when(currentUser.require()).thenThrow(new BusinessException(ErrorCode.USER_INACTIVE));

    assertRejected(ErrorCode.USER_INACTIVE, () -> service.approve(ID, request(null)));
    verifyNoInteractions(changeService, auditService);
  }

  @Test
  void inboxTellsForWhomAndWhatComesNext() {
    signIn(delegate);
    PageRequest page = PageRequest.of(0, 100);
    when(stepRepository.findDecidable(3L, Set.of(Role.MANAGER), NOW, page))
        .thenReturn(new PageImpl<>(List.of(first), page, 1));
    when(stepRepository.findByChangeIdInOrderByStepOrderAsc(List.of(ID)))
        .thenReturn(List.of(first, second, third));
    first.setCreatedAt(NOW.minusSeconds(60));

    PageResponse<PendingApproval> inbox = service.pending(PageRequest.of(0, 500));

    PendingApproval row = inbox.content().getFirst();
    assertAll(
        () -> assertEquals(100, inbox.size()),
        () -> assertEquals("CHG-7", row.change().displayNo()),
        () -> assertEquals(31L, row.step().id()),
        () -> assertEquals(2L, row.asDelegateFor().id()),
        () -> assertEquals(VERSION, row.version()),
        () -> assertEquals(NOW.minusSeconds(60), row.waitingSince().toInstant()),
        () -> assertEquals(Role.SYSTEM_OWNER, row.nextRole()));
  }

  @Test
  void inboxShowsOwnStepsWithoutADelegator() {
    ApprovalStep older = step(21L, 2, Role.SYSTEM_OWNER, owner);
    older.setChange(change);
    older.setRevision(1);
    older.setDecidedAt(NOW);
    first.setDecidedAt(NOW.minusSeconds(90));
    second.setDecidedAt(NOW.minusSeconds(30));
    approved(first, manager);
    approved(second, owner);
    third.setCreatedAt(NOW.minusSeconds(120));
    signIn(security);
    PageRequest page = PageRequest.of(0, 20);
    when(stepRepository.findDecidable(5L, Set.of(Role.SECURITY), NOW, page))
        .thenReturn(new PageImpl<>(List.of(third), page, 1));
    when(stepRepository.findByChangeIdInOrderByStepOrderAsc(List.of(ID)))
        .thenReturn(List.of(first, older, second, third));
    when(stepRepository.countDecidable(5L, Set.of(Role.SECURITY), NOW)).thenReturn(4L);

    PendingApproval row = service.pending(page).content().getFirst();

    assertNull(row.asDelegateFor());
    assertNull(row.nextRole());
    assertEquals(NOW.minusSeconds(30), row.waitingSince().toInstant(), "since the step before it");
    assertEquals(4L, service.pendingCount());
  }

  @Test
  void stepDecidedWhileTheInboxIsReadBreaksNothing() {
    PageRequest page = PageRequest.of(0, 20);
    when(stepRepository.findDecidable(2L, Set.of(Role.MANAGER), NOW, page))
        .thenReturn(new PageImpl<>(List.of(first), page, 1));
    when(stepRepository.findByChangeIdInOrderByStepOrderAsc(List.of(ID))).thenReturn(List.of());

    assertNull(service.pending(page).content().getFirst().nextRole());
  }

  private void signIn(User user) {
    when(currentUser.require()).thenReturn(user);
    when(changeService.lockVisible(ID, user)).thenReturn(change);
  }

  private static void approved(ApprovalStep step, User by) {
    step.setDecision(Decision.APPROVED);
    step.setActedBy(by);
  }

  private void assertNothingDecided() {
    assertEquals(Decision.PENDING, first.getDecision());
    assertEquals(2, change.getRevision());
    verifyNoInteractions(changeRepository, auditService);
  }

  private static void assertRejected(ErrorCode expected, Executable action) {
    assertEquals(expected, assertThrows(BusinessException.class, action).getErrorCode());
  }

  private static DecisionRequest request(String comment) {
    return new DecisionRequest(VERSION, comment);
  }

  private static ApprovalStep step(Long id, int order, Role role, User approver) {
    ApprovalStep step = new ApprovalStep();
    step.setId(id);
    step.setRevision(2);
    step.setStepOrder(order);
    step.setRequiredRole(role);
    step.setApprover(approver);
    return step;
  }

  private static User user(Long id, Role name) {
    RoleEntity role = new RoleEntity();
    role.setName(name);
    User user = new User();
    user.setId(id);
    user.setUsername("user" + id);
    user.setRoles(Set.of(role));
    return user;
  }
}
