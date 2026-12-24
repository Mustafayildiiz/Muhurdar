package com.muhurdar.service;

import static org.junit.jupiter.api.Assertions.assertAll;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import com.muhurdar.core.exception.BusinessException;
import com.muhurdar.core.exception.ErrorCode;
import com.muhurdar.model.AccessRequestDetail;
import com.muhurdar.model.ApprovalStep;
import com.muhurdar.model.Change;
import com.muhurdar.model.ChangeStatus;
import com.muhurdar.model.Decision;
import com.muhurdar.model.Role;
import com.muhurdar.model.RoleEntity;
import com.muhurdar.model.User;
import com.muhurdar.repository.AccessRequestDetailRepository;
import com.muhurdar.repository.DelegationRepository;
import com.muhurdar.service.DecisionPolicy.Turn;
import com.muhurdar.support.MutableClock;
import java.time.Duration;
import java.time.Instant;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.Optional;
import java.util.stream.Collectors;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.EnumSource;

class DecisionPolicyTest {

  private static final Instant NOW = Instant.parse("2026-12-24T09:00:00Z");
  private static final Long ID = 7L;

  private final MutableClock clock = new MutableClock(NOW);
  private final DelegationRepository delegationRepository = mock(DelegationRepository.class);
  private final AccessRequestDetailRepository accessRequestRepository =
      mock(AccessRequestDetailRepository.class);
  private final DecisionPolicy policy =
      new DecisionPolicy(
          new DelegationResolver(delegationRepository, clock), accessRequestRepository);

  private final User requester = user(1L, Role.EMPLOYEE);
  private final User manager = user(2L, Role.MANAGER);
  private final User otherManager = user(3L, Role.MANAGER);
  private final User owner = user(4L, Role.SYSTEM_OWNER);
  private final Change change = new Change();
  private final List<ApprovalStep> steps = new ArrayList<>();

  @BeforeEach
  void prepare() {
    change.setId(ID);
    change.setRequester(requester);
    change.setStatus(ChangeStatus.PENDING_APPROVAL);
    change.setRevision(1);
    steps.add(step(1, 1, Role.MANAGER, manager));
    steps.add(step(1, 2, Role.SYSTEM_OWNER, owner));
  }

  @Test
  @Tag("R1")
  @Tag("R2")
  @Tag("R9")
  void approversDecideOneAfterTheOther() {
    assertTurn(steps.getFirst(), false, manager);
    assertEquals(ErrorCode.NOT_YOUR_TURN, objectionTo(owner));

    decided(steps.getFirst(), manager);

    assertTurn(steps.getLast(), false, owner);
  }

  @Test
  @Tag("R2")
  void nobodyElseDecides() {
    assertEquals(ErrorCode.NOT_STEP_APPROVER, objectionTo(otherManager));
  }

  @Test
  @Tag("R1")
  void requesterNeverDecides() {
    steps.getFirst().setApprover(requester);

    assertEquals(ErrorCode.SELF_APPROVAL_FORBIDDEN, objectionTo(requester));
  }

  @Test
  @Tag("R1")
  @Tag("R10")
  void requesterDoesNotDecideAsADelegateEither() {
    change.setRequester(otherManager);
    delegate(manager, otherManager, Role.MANAGER, NOW, NOW.plusSeconds(60));

    assertEquals(ErrorCode.SELF_APPROVAL_FORBIDDEN, objectionTo(otherManager));
  }

  @Test
  @Tag("R1")
  void targetUserOfAnAccessRequestNeverDecides() {
    AccessRequestDetail request = new AccessRequestDetail();
    request.setTargetUser(manager);
    when(accessRequestRepository.findById(ID)).thenReturn(Optional.of(request));

    assertEquals(ErrorCode.SELF_APPROVAL_FORBIDDEN, objectionTo(manager));

    request.setTargetUser(otherManager);
    assertTurn(steps.getFirst(), false, manager);
  }

  @Test
  @Tag("R9")
  void whoHasDecidedAsADelegateDoesNotDecideTheOwnStep() {
    decided(steps.getFirst(), owner);

    assertEquals(ErrorCode.DUPLICATE_APPROVER, objectionTo(owner));
    assertEquals(
        ErrorCode.NOT_STEP_APPROVER,
        objectionTo(manager),
        "the approver whose delegate has decided is not a duplicate");
  }

  @Test
  @Tag("R4")
  @Tag("R9")
  void decisionsOnOlderRevisionsDoNotCount() {
    decided(steps.getFirst(), manager);
    change.setRevision(2);
    steps.add(step(2, 1, Role.MANAGER, manager));
    steps.add(step(2, 2, Role.SYSTEM_OWNER, owner));

    assertTurn(steps.get(2), false, manager);
    assertEquals(ErrorCode.NOT_YOUR_TURN, objectionTo(owner));
  }

  @Test
  @Tag("R10")
  void delegateDecidesOnlyWithinThePeriod() {
    delegate(manager, otherManager, Role.MANAGER, NOW.plusSeconds(60), NOW.plusSeconds(120));
    assertEquals(ErrorCode.NOT_STEP_APPROVER, objectionTo(otherManager), "not yet");

    clock.advance(Duration.ofSeconds(60));
    assertTurn(steps.getFirst(), true, otherManager);
    assertTurn(steps.getFirst(), false, manager);

    clock.advance(Duration.ofSeconds(60));
    assertEquals(ErrorCode.DELEGATION_EXPIRED, objectionTo(otherManager));
  }

  @Test
  @Tag("R2")
  @Tag("R10")
  void delegateOfALaterStepWaitsForTheTurn() {
    User otherOwner = user(5L, Role.SYSTEM_OWNER);
    delegate(owner, otherOwner, Role.SYSTEM_OWNER, NOW, NOW.plusSeconds(60));

    assertEquals(ErrorCode.NOT_YOUR_TURN, objectionTo(otherOwner));
  }

  @Test
  void delegationCountsOnlyForItsRole() {
    delegate(manager, otherManager, Role.SECURITY, NOW, NOW.plusSeconds(60));

    assertEquals(ErrorCode.NOT_STEP_APPROVER, objectionTo(otherManager));
  }

  @Test
  void whoHasLostTheRoleNoLongerDecides() {
    delegate(manager, otherManager, Role.MANAGER, NOW, NOW.plusSeconds(60));
    manager.getRoles().clear();
    otherManager.getRoles().clear();

    assertEquals(ErrorCode.NOT_STEP_APPROVER, objectionTo(manager));
    assertEquals(ErrorCode.NOT_STEP_APPROVER, objectionTo(otherManager));
  }

  @ParameterizedTest
  @EnumSource(
      value = ChangeStatus.class,
      names = "PENDING_APPROVAL",
      mode = EnumSource.Mode.EXCLUDE)
  void onlyPendingRecordsAreDecided(ChangeStatus status) {
    change.setStatus(status);

    assertEquals(ErrorCode.INVALID_STATE_TRANSITION, objectionTo(manager));
  }

  @Test
  void recordWithoutOpenStepsWaitsForNobody() {
    steps.clear();

    assertEquals(ErrorCode.NOT_STEP_APPROVER, objectionTo(manager));
  }

  private void assertTurn(ApprovalStep step, boolean asDelegate, User user) {
    Turn turn = policy.require(change, steps, user);
    assertAll(
        () -> assertTrue(turn.isAllowed()),
        () -> assertSame(step, turn.step()),
        () -> assertEquals(asDelegate, turn.asDelegate()));
  }

  private ErrorCode objectionTo(User user) {
    assertFalse(policy.turnOf(change, steps, user).isAllowed());
    return assertThrows(BusinessException.class, () -> policy.require(change, steps, user))
        .getErrorCode();
  }

  /** Answers like the queries of the repository would. */
  private void delegate(User from, User to, Role role, Instant starts, Instant ends) {
    when(delegationRepository.existsActive(eq(from.getId()), eq(to.getId()), eq(role), any()))
        .thenAnswer(
            call -> {
              Instant now = call.getArgument(3);
              return !starts.isAfter(now) && ends.isAfter(now);
            });
    when(delegationRepository.existsByFromUserIdAndToUserIdAndRoleAndEndsAtLessThanEqual(
            eq(from.getId()), eq(to.getId()), eq(role), any()))
        .thenAnswer(call -> !ends.isAfter(call.getArgument(3)));
  }

  private static void decided(ApprovalStep step, User by) {
    step.setDecision(Decision.APPROVED);
    step.setActedBy(by);
  }

  @Test
  @Tag("R1")
  @Tag("R9")
  void onlyDelegatesWhoCouldDecideStandIn() {
    User inactive = user(5L, Role.MANAGER);
    inactive.setActive(false);
    User withoutTheRole = user(6L, Role.EMPLOYEE);
    User targetUser = user(7L, Role.MANAGER);
    User hasDecided = user(8L, Role.MANAGER);
    ApprovalStep open = steps.getFirst();
    steps.getLast().setActedBy(hasDecided);
    AccessRequestDetail request = new AccessRequestDetail();
    request.setTargetUser(targetUser);
    when(accessRequestRepository.findById(ID)).thenReturn(Optional.of(request));
    when(delegationRepository.findActiveDelegates(2L, Role.MANAGER, NOW))
        .thenReturn(
            List.of(requester, otherManager, inactive, withoutTheRole, targetUser, hasDecided));

    assertEquals(List.of(otherManager), policy.delegatesFor(change, open, steps));
  }

  private static ApprovalStep step(int revision, int order, Role role, User approver) {
    ApprovalStep step = new ApprovalStep();
    step.setRevision(revision);
    step.setStepOrder(order);
    step.setRequiredRole(role);
    step.setApprover(approver);
    return step;
  }

  private static User user(Long id, Role... roles) {
    User user = new User();
    user.setId(id);
    user.setRoles(
        Arrays.stream(roles)
            .map(
                name -> {
                  RoleEntity role = new RoleEntity();
                  role.setName(name);
                  return role;
                })
            .collect(Collectors.toSet()));
    return user;
  }
}
