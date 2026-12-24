package com.muhurdar.service;

import static org.junit.jupiter.api.Assertions.assertAll;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import com.muhurdar.core.exception.BusinessException;
import com.muhurdar.core.exception.ErrorCode;
import com.muhurdar.model.ApprovalStep;
import com.muhurdar.model.Change;
import com.muhurdar.model.Decision;
import com.muhurdar.model.RiskLevel;
import com.muhurdar.model.Role;
import com.muhurdar.model.RoleEntity;
import com.muhurdar.model.TargetSystem;
import com.muhurdar.model.User;
import com.muhurdar.repository.UserRepository;
import com.muhurdar.support.MutableClock;
import java.time.Instant;
import java.util.ArrayList;
import java.util.Collection;
import java.util.List;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;

class ApprovalChainFactoryTest {

  private static final Instant NOW = Instant.parse("2026-12-23T09:00:00Z");

  private final UserRepository userRepository = mock(UserRepository.class);
  private final ApprovalChainFactory factory =
      new ApprovalChainFactory(new ApproverResolver(userRepository), new MutableClock(NOW));

  /** Everyone the repository knows, in the order of their workload. */
  private final List<User> byWorkload = new ArrayList<>();

  private final User director = user(1L, null, Role.MANAGER);
  private final User manager = user(2L, director, Role.MANAGER);
  private final User employee = user(3L, manager, Role.EMPLOYEE);
  private final User owner = user(4L, manager, Role.SYSTEM_OWNER);
  private final User otherOwner = user(5L, manager, Role.SYSTEM_OWNER);
  private final User security = user(6L, manager, Role.SECURITY);
  private final User otherSecurity = user(7L, manager, Role.SECURITY);
  private final TargetSystem system = new TargetSystem();

  @BeforeEach
  void prepare() {
    system.setOwner(owner);
    when(userRepository.findByLeastPendingSteps(any(), any(), any()))
        .thenAnswer(
            call -> {
              Role role = call.getArgument(0);
              Collection<Long> excluded = call.getArgument(1);
              return byWorkload.stream()
                  .filter(user -> user.isActive() && hasRole(user, role))
                  .filter(user -> !excluded.contains(user.getId()))
                  .limit(1)
                  .toList();
            });
  }

  @Test
  @Tag("R9")
  void managerAndSystemOwnerDecideOneAfterTheOther() {
    Change change = change(employee, RiskLevel.MEDIUM);
    change.setRevision(2);

    List<ApprovalStep> steps = factory.create(change, employee, system);

    assertEquals(List.of(manager, owner), approvers(steps));
    ApprovalStep second = steps.get(1);
    assertAll(
        () -> assertEquals(1, steps.getFirst().getStepOrder()),
        () -> assertEquals(Role.MANAGER, steps.getFirst().getRequiredRole()),
        () -> assertEquals(2, second.getStepOrder()),
        () -> assertEquals(Role.SYSTEM_OWNER, second.getRequiredRole()),
        () -> assertEquals(change, second.getChange()),
        () -> assertEquals(2, second.getRevision()),
        () -> assertEquals(Decision.PENDING, second.getDecision()),
        () -> assertEquals(NOW, second.getCreatedAt()));
  }

  @Test
  @Tag("R9")
  void highRiskNeedsThreeDifferentPeople() {
    List<ApprovalStep> steps = factory.create(change(employee, RiskLevel.HIGH), employee, system);

    assertEquals(List.of(manager, owner, security), approvers(steps));
    assertEquals(Role.SECURITY, steps.getLast().getRequiredRole());
  }

  @Test
  @Tag("R1")
  void requesterNeverDecides() {
    assertEquals(List.of(director, owner), chainOf(manager, RiskLevel.LOW));
    assertEquals(List.of(manager, otherOwner), chainOf(owner, RiskLevel.LOW));
    assertEquals(List.of(manager, owner, otherSecurity), chainOf(security, RiskLevel.HIGH));
  }

  @Test
  @Tag("R1")
  void targetUserOfAnAccessRequestNeverDecides() {
    // The manager of the target user has opened the request.
    assertEquals(
        List.of(director, owner),
        approvers(factory.create(change(manager, RiskLevel.LOW), employee, system)));
    // The target user owns the system.
    assertEquals(
        List.of(manager, otherOwner),
        approvers(factory.create(change(employee, RiskLevel.LOW), owner, system)));
  }

  @Test
  @Tag("R9")
  void nobodyDecidesTwice() {
    addRole(manager, Role.SYSTEM_OWNER);
    addRole(otherOwner, Role.SECURITY);
    byWorkload.addFirst(otherOwner);
    system.setOwner(manager);

    assertEquals(List.of(manager, otherOwner, security), chainOf(employee, RiskLevel.HIGH));
  }

  @Test
  void managerWhoIsInactiveOrNoLongerAManagerIsSkipped() {
    manager.setActive(false);
    assertEquals(director, chainOf(employee, RiskLevel.LOW).getFirst());

    manager.setActive(true);
    manager.getRoles().clear();
    assertEquals(director, chainOf(employee, RiskLevel.LOW).getFirst());
  }

  @Test
  void ownerWhoIsInactiveOrNoLongerAnOwnerIsReplaced() {
    owner.setActive(false);
    assertEquals(otherOwner, chainOf(employee, RiskLevel.LOW).getLast());

    owner.setActive(true);
    owner.getRoles().clear();
    assertEquals(otherOwner, chainOf(employee, RiskLevel.LOW).getLast());
  }

  @Test
  @Tag("R9")
  void stepWithoutASuitablePersonStopsTheChain() {
    assertNoApprover(director, RiskLevel.LOW);

    otherSecurity.setActive(false);
    assertNoApprover(security, RiskLevel.HIGH);

    otherOwner.setActive(false);
    assertNoApprover(owner, RiskLevel.LOW);
  }

  @Test
  @Tag("R9")
  void raisedRiskAddsASecurityStepToTheEnd() {
    Change change = change(employee, RiskLevel.MEDIUM);
    change.setRevision(2);
    List<ApprovalStep> chain = factory.create(change, employee, system);

    ApprovalStep added = factory.securityStep(change, employee, chain, manager);

    assertAll(
        () -> assertEquals(3, added.getStepOrder()),
        () -> assertEquals(2, added.getRevision()),
        () -> assertEquals(change, added.getChange()),
        () -> assertEquals(Role.SECURITY, added.getRequiredRole()),
        () -> assertEquals(security, added.getApprover()),
        () -> assertEquals(Decision.PENDING, added.getDecision()),
        () -> assertEquals(NOW, added.getCreatedAt()),
        () -> assertTrue(added.isAddedByRiskRaise()),
        () -> assertFalse(chain.getLast().isAddedByRiskRaise()));
  }

  /** Everyone else who could have the added step is part of the record or its chain already. */
  @Test
  @Tag("R1")
  @Tag("R9")
  void addedStepGoesToSomebodyNew() {
    User raisingDelegate = user(8L, null, Role.SECURITY);
    User decidingDelegate = user(9L, null, Role.SECURITY);
    List.of(employee, otherOwner, manager, owner).forEach(user -> addRole(user, Role.SECURITY));
    byWorkload.remove(security);
    byWorkload.add(security);
    otherSecurity.setActive(false);
    Change change = change(employee, RiskLevel.LOW);
    List<ApprovalStep> chain = factory.create(change, otherOwner, system);
    assertEquals(List.of(manager, owner), approvers(chain));
    chain.getFirst().setActedBy(decidingDelegate);

    assertEquals(
        security, factory.securityStep(change, otherOwner, chain, raisingDelegate).getApprover());

    security.setActive(false);
    BusinessException exception =
        assertThrows(
            BusinessException.class,
            () -> factory.securityStep(change, otherOwner, chain, raisingDelegate));
    assertEquals(ErrorCode.APPROVER_NOT_FOUND, exception.getErrorCode());
  }

  private void assertNoApprover(User requester, RiskLevel risk) {
    BusinessException exception =
        assertThrows(BusinessException.class, () -> chainOf(requester, risk));
    assertEquals(ErrorCode.APPROVER_NOT_FOUND, exception.getErrorCode());
  }

  private List<User> chainOf(User requester, RiskLevel risk) {
    return approvers(factory.create(change(requester, risk), requester, system));
  }

  private static List<User> approvers(List<ApprovalStep> steps) {
    return steps.stream().map(ApprovalStep::getApprover).toList();
  }

  private static Change change(User requester, RiskLevel risk) {
    Change change = new Change();
    change.setRequester(requester);
    change.setRiskLevel(risk);
    return change;
  }

  private User user(Long id, User manager, Role role) {
    User user = new User();
    user.setId(id);
    user.setManager(manager);
    addRole(user, role);
    byWorkload.add(user);
    return user;
  }

  private static void addRole(User user, Role role) {
    RoleEntity entity = new RoleEntity();
    entity.setName(role);
    user.getRoles().add(entity);
  }

  private static boolean hasRole(User user, Role role) {
    return user.getRoles().stream().anyMatch(entity -> entity.getName() == role);
  }
}
