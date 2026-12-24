package com.muhurdar.service;

import static org.junit.jupiter.api.Assertions.assertAll;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyCollection;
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
import com.muhurdar.dto.RiskRaiseOutlook;
import com.muhurdar.dto.RiskRaiseRequest;
import com.muhurdar.mapper.ChangeMapperImpl;
import com.muhurdar.model.AccessRequestDetail;
import com.muhurdar.model.ApprovalStep;
import com.muhurdar.model.AuditAction;
import com.muhurdar.model.Change;
import com.muhurdar.model.ChangeStatus;
import com.muhurdar.model.ChangeType;
import com.muhurdar.model.Decision;
import com.muhurdar.model.RiskLevel;
import com.muhurdar.model.Role;
import com.muhurdar.model.RoleEntity;
import com.muhurdar.model.User;
import com.muhurdar.repository.AccessRequestDetailRepository;
import com.muhurdar.repository.ApprovalStepRepository;
import com.muhurdar.repository.ChangeRepository;
import com.muhurdar.repository.UserRepository;
import com.muhurdar.support.MutableClock;
import java.time.Instant;
import java.time.LocalDate;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.function.Executable;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.mockito.ArgumentCaptor;
import org.springframework.context.ApplicationEventPublisher;

class RiskRaiseServiceTest {

  /** Already the 24th in Istanbul. */
  private static final Instant NOW = Instant.parse("2026-12-23T22:00:00Z");

  private static final LocalDate TODAY = LocalDate.of(2026, 12, 24);
  private static final Long ID = 7L;
  private static final Long VERSION = 3L;

  private final CurrentUser currentUser = mock(CurrentUser.class);
  private final ChangeService changeService = mock(ChangeService.class);
  private final ChangeRepository changeRepository = mock(ChangeRepository.class);
  private final ApprovalStepRepository stepRepository = mock(ApprovalStepRepository.class);
  private final AccessRequestDetailRepository accessRequestRepository =
      mock(AccessRequestDetailRepository.class);
  private final UserRepository userRepository = mock(UserRepository.class);
  private final AuditService auditService = mock(AuditService.class);
  private final ApplicationEventPublisher eventPublisher = mock(ApplicationEventPublisher.class);
  private final MutableClock clock = new MutableClock(NOW);
  private final ChangeTransitions transitions =
      new ChangeTransitions(changeRepository, auditService, eventPublisher);
  private final RiskRaiseService service =
      new RiskRaiseService(
          currentUser,
          changeService,
          new ChangeDecisionService(
              currentUser,
              changeService,
              new DecisionPolicy(mock(DelegationResolver.class), accessRequestRepository),
              transitions,
              mock(PermissionGranter.class),
              stepRepository,
              new ChangeMapperImpl(),
              auditService,
              eventPublisher,
              clock),
          transitions,
          new ApprovalChainFactory(new ApproverResolver(userRepository), clock),
          new AccessDurationPolicy(clock),
          accessRequestRepository,
          stepRepository,
          auditService,
          clock);

  private final User requester = user(1L, Role.EMPLOYEE);
  private final User manager = user(2L, Role.MANAGER);
  private final User owner = user(4L, Role.SYSTEM_OWNER);
  private final User security = user(5L, Role.SECURITY);
  private final Change change = new Change();
  private final ApprovalStep first = step(31L, 1, Role.MANAGER, manager);
  private final ApprovalStep second = step(32L, 2, Role.SYSTEM_OWNER, owner);
  private final ChangeDetail expected = mock(ChangeDetail.class);

  @BeforeEach
  void prepare() {
    change.setId(ID);
    change.setType(ChangeType.SYSTEM_CHANGE);
    change.setRequester(requester);
    change.setStatus(ChangeStatus.PENDING_APPROVAL);
    change.setRiskLevel(RiskLevel.LOW);
    change.setRiskFloor(RiskLevel.LOW);
    change.setRevision(2);
    change.setVersion(VERSION);
    when(stepRepository.findByChangeIdAndRevisionOrderByStepOrderAsc(ID, 2))
        .thenReturn(List.of(first, second));
    when(stepRepository.saveAndFlush(any()))
        .thenAnswer(
            call -> {
              call.<ApprovalStep>getArgument(0).setId(33L);
              return call.getArgument(0);
            });
    when(userRepository.findByLeastPendingSteps(eq(Role.SECURITY), anyCollection(), any()))
        .thenReturn(List.of(security));
    when(changeService.detail(ID)).thenReturn(expected);
    when(changeService.requireVisible(ID, manager)).thenReturn(change);
    signIn(manager);
  }

  @Test
  @Tag("R7")
  void mediumOnlyRaisesTheFloor() {
    assertSame(expected, raise(RiskLevel.MEDIUM, " Etkisi büyük\r\n"));

    assertAll(
        () -> assertEquals(RiskLevel.MEDIUM, change.getRiskLevel()),
        () -> assertEquals(RiskLevel.MEDIUM, change.getRiskFloor()),
        () -> assertEquals(RiskLevel.MEDIUM, change.getRaisedRiskFloor()),
        () -> assertEquals(ChangeStatus.PENDING_APPROVAL, change.getStatus()),
        () -> assertEquals(2, change.getRevision()),
        () -> assertEquals(NOW, change.getUpdatedAt()),
        () -> assertEquals("Etkisi büyük", first.getComment()),
        () -> assertEquals(Decision.PENDING, first.getDecision()),
        () -> assertNull(first.getActedBy()));
    verify(changeRepository).saveAndFlush(change);
    verifyRaised("LOW", "MEDIUM");
    verifyNoMoreInteractions(auditService, eventPublisher);
    verify(stepRepository, never()).saveAndFlush(any());
  }

  @Test
  @Tag("R7")
  @Tag("R9")
  void highAddsASecurityStepAndKeepsTheApprovals() {
    first.setDecision(Decision.APPROVED);
    first.setActedBy(manager);
    signIn(owner);

    raise(RiskLevel.HIGH, null);

    ArgumentCaptor<ApprovalStep> added = ArgumentCaptor.forClass(ApprovalStep.class);
    verify(stepRepository).saveAndFlush(added.capture());
    assertAll(
        () -> assertEquals(3, added.getValue().getStepOrder()),
        () -> assertEquals(security, added.getValue().getApprover()),
        () -> assertEquals(Decision.APPROVED, first.getDecision()),
        () -> assertEquals(Decision.PENDING, second.getDecision()),
        () -> assertNull(second.getComment()),
        () -> assertEquals(ChangeStatus.PENDING_APPROVAL, change.getStatus()));
    verify(userRepository)
        .findByLeastPendingSteps(eq(Role.SECURITY), eq(Set.of(1L, 2L, 4L)), any());
    verifyRaised("LOW", "HIGH");
    verify(auditService)
        .record(
            AuditAction.STEP_ADDED,
            "APPROVAL_STEP",
            33L,
            null,
            Map.of("changeId", ID, "stepOrder", 3, "approverId", 5L));
    verifyNoMoreInteractions(auditService, eventPublisher);
  }

  @Test
  void secondRaiseKeepsTheFirstComment() {
    raise(RiskLevel.MEDIUM, "Etkisi büyük");
    raise(RiskLevel.HIGH, "Ödeme akışı da etkileniyor");

    assertEquals("Etkisi büyük\nÖdeme akışı da etkileniyor", first.getComment());
    assertEquals(RiskLevel.HIGH, change.getRaisedRiskFloor());
    verifyRaised("MEDIUM", "HIGH");
  }

  @ParameterizedTest
  @CsvSource({"LOW, LOW", "MEDIUM, LOW", "MEDIUM, MEDIUM", "HIGH, HIGH"})
  void riskIsOnlyRaised(RiskLevel from, RiskLevel to) {
    change.setRiskLevel(from);

    assertRejected(ErrorCode.RISK_DOWNGRADE_FORBIDDEN, () -> raise(to, null));
    assertUnchanged(from);
  }

  @Test
  @Tag("R2")
  void onlyTheApproverWhoseTurnItIsRaisesTheRisk() {
    signIn(owner);
    assertRejected(ErrorCode.NOT_YOUR_TURN, () -> raise(RiskLevel.LOW, null));

    signIn(requester);
    assertRejected(ErrorCode.SELF_APPROVAL_FORBIDDEN, () -> raise(RiskLevel.HIGH, null));

    signIn(manager);
    assertRejected(
        ErrorCode.CONCURRENT_MODIFICATION,
        () -> service.raise(ID, new RiskRaiseRequest(VERSION - 1, RiskLevel.HIGH, null)));
    assertUnchanged(RiskLevel.LOW);
  }

  @Test
  @Tag("R9")
  void highNeedsAPersonForTheSecurityStep() {
    when(userRepository.findByLeastPendingSteps(any(), any(), any())).thenReturn(List.of());

    assertRejected(ErrorCode.APPROVER_NOT_FOUND, () -> raise(RiskLevel.HIGH, "Etkisi büyük"));
    assertUnchanged(RiskLevel.LOW);
  }

  @Test
  @Tag("R7")
  @Tag("R11")
  void tooLongAccessRequestReturnsToItsRequester() {
    accessRequestUntil(TODAY.plusDays(31));

    raise(RiskLevel.HIGH, "Kısa tutalım");

    assertAll(
        () -> assertEquals(ChangeStatus.DRAFT, change.getStatus()),
        () -> assertEquals(3, change.getRevision()),
        () -> assertEquals(RiskLevel.HIGH, change.getRiskLevel()),
        () -> assertEquals(RiskLevel.HIGH, change.getRaisedRiskFloor()),
        () -> assertEquals(Decision.VOID, first.getDecision()),
        () -> assertEquals("Kısa tutalım", first.getComment()),
        () -> assertNull(first.getActedBy()),
        () -> assertEquals(Decision.VOID, second.getDecision()),
        () -> assertEquals(NOW, second.getDecidedAt()));
    verifyRaised("LOW", "HIGH");
    verify(auditService)
        .record(
            AuditAction.STEPS_VOIDED,
            "APPROVAL_STEP",
            null,
            null,
            Map.of("changeId", ID, "stepIds", List.of(31L, 32L)));
    verify(auditService)
        .record(
            AuditAction.CHANGE_RETURNED_TO_DRAFT,
            "CHANGE",
            ID,
            null,
            Map.of("reason", "RISK_RAISED_DURATION", "newRevision", 3));
    verifyNoMoreInteractions(auditService);
    verify(eventPublisher)
        .publishEvent(
            new ChangeReturnedToDraftEvent(
                ID, ChangeReturnedToDraftEvent.Reason.RISK_RAISED_DURATION));
    verifyNoInteractions(userRepository);
  }

  @Test
  @Tag("R11")
  void thirtyDaysAreAllowedWithHighRisk() {
    accessRequestUntil(TODAY.plusDays(30));

    raise(RiskLevel.HIGH, null);

    assertEquals(ChangeStatus.PENDING_APPROVAL, change.getStatus());
    // The target user must not get the step either.
    verify(userRepository)
        .findByLeastPendingSteps(eq(Role.SECURITY), eq(Set.of(1L, 2L, 4L, 6L)), any());
    verify(stepRepository).saveAndFlush(any());
  }

  @Test
  @Tag("R11")
  void longAccessRequestMayBecomeMedium() {
    accessRequestUntil(TODAY.plusDays(90));

    raise(RiskLevel.MEDIUM, null);

    assertEquals(ChangeStatus.PENDING_APPROVAL, change.getStatus());
    assertEquals(2, change.getRevision());
  }

  @Test
  void outlookTellsWhatHighLeadsTo() {
    assertEquals(
        new RiskRaiseOutlook(List.of(RiskLevel.MEDIUM, RiskLevel.HIGH), null, false),
        service.outlook(ID));

    change.setRiskLevel(RiskLevel.MEDIUM);
    accessRequestUntil(TODAY.plusDays(60));
    assertEquals(new RiskRaiseOutlook(List.of(RiskLevel.HIGH), 60L, true), service.outlook(ID));

    accessRequestUntil(TODAY.plusDays(30));
    assertEquals(new RiskRaiseOutlook(List.of(RiskLevel.HIGH), 30L, false), service.outlook(ID));
  }

  private ChangeDetail raise(RiskLevel riskLevel, String comment) {
    return service.raise(ID, new RiskRaiseRequest(VERSION, riskLevel, comment));
  }

  private void accessRequestUntil(LocalDate validUntil) {
    change.setType(ChangeType.ACCESS_REQUEST);
    AccessRequestDetail detail = new AccessRequestDetail();
    detail.setChange(change);
    detail.setTargetUser(user(6L, Role.EMPLOYEE));
    detail.setValidUntil(validUntil);
    when(accessRequestRepository.findById(ID)).thenReturn(Optional.of(detail));
  }

  private void signIn(User user) {
    when(currentUser.require()).thenReturn(user);
    when(changeService.lockVisible(ID, user)).thenReturn(change);
  }

  private void verifyRaised(String from, String to) {
    verify(auditService)
        .record(
            AuditAction.RISK_RAISED,
            "CHANGE",
            ID,
            null,
            Map.of("from", from, "to", to, "newRiskFloor", to));
  }

  private void assertUnchanged(RiskLevel risk) {
    assertEquals(risk, change.getRiskLevel());
    assertNull(change.getRaisedRiskFloor());
    assertNull(first.getComment());
    verifyNoInteractions(changeRepository, auditService, eventPublisher);
  }

  private static void assertRejected(ErrorCode expected, Executable action) {
    assertEquals(expected, assertThrows(BusinessException.class, action).getErrorCode());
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
    user.setRoles(Set.of(role));
    return user;
  }
}
