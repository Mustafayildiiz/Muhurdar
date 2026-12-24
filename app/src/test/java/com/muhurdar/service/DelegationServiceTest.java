package com.muhurdar.service;

import static org.junit.jupiter.api.Assertions.assertAll;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertInstanceOf;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.ArgumentMatchers.isNull;
import static org.mockito.Mockito.clearInvocations;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.inOrder;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

import com.muhurdar.core.exception.BusinessException;
import com.muhurdar.core.exception.ErrorCode;
import com.muhurdar.core.exception.FieldValidationError;
import com.muhurdar.core.exception.InvalidFieldException;
import com.muhurdar.core.security.CurrentUser;
import com.muhurdar.dto.DelegationRequest;
import com.muhurdar.dto.DelegationResponse;
import com.muhurdar.dto.DelegationScope;
import com.muhurdar.dto.DelegationStatus;
import com.muhurdar.dto.UserRef;
import com.muhurdar.model.AuditAction;
import com.muhurdar.model.Delegation;
import com.muhurdar.model.Role;
import com.muhurdar.model.RoleEntity;
import com.muhurdar.model.User;
import com.muhurdar.repository.DelegationRepository;
import com.muhurdar.repository.UserRepository;
import com.muhurdar.support.MutableClock;
import java.time.Duration;
import java.time.Instant;
import java.time.OffsetDateTime;
import java.time.ZoneOffset;
import java.util.Arrays;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.stream.Collectors;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.function.Executable;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.EnumSource;
import org.mockito.ArgumentCaptor;
import org.mockito.InOrder;

class DelegationServiceTest {

  private static final Instant NOW = Instant.parse("2026-12-24T09:00:00Z");
  private static final Instant TOMORROW = NOW.plus(Duration.ofDays(1));
  private static final Instant NEXT_WEEK = NOW.plus(Duration.ofDays(7));
  private static final Long ID = 9L;

  private final CurrentUser currentUser = mock(CurrentUser.class);
  private final DelegationRepository delegationRepository = mock(DelegationRepository.class);
  private final UserRepository userRepository = mock(UserRepository.class);
  private final AuditService auditService = mock(AuditService.class);
  private final DelegationService service =
      new DelegationService(
          currentUser, delegationRepository, userRepository, auditService, new MutableClock(NOW));

  private final User giver = user(1L, Role.MANAGER, Role.EMPLOYEE);
  private final User delegate = user(2L, Role.MANAGER, Role.EMPLOYEE);

  @BeforeEach
  void prepare() {
    when(currentUser.require()).thenReturn(giver);
    when(userRepository.findById(2L)).thenReturn(Optional.of(delegate));
  }

  @Test
  @Tag("R7")
  void appointsADelegateAndRecordsIt() {
    DelegationResponse created = service.create(request(TOMORROW, NEXT_WEEK));

    ArgumentCaptor<Delegation> saved = ArgumentCaptor.forClass(Delegation.class);
    InOrder order = inOrder(userRepository, delegationRepository);
    order.verify(userRepository).findByIdForUpdate(1L);
    order
        .verify(delegationRepository)
        .existsOverlapping(1L, Role.MANAGER, TOMORROW, NEXT_WEEK, NOW);
    order.verify(delegationRepository).save(saved.capture());
    assertAll(
        () -> assertEquals(giver, saved.getValue().getFromUser()),
        () -> assertEquals(delegate, saved.getValue().getToUser()),
        () -> assertEquals(Role.MANAGER, saved.getValue().getRole()),
        () -> assertEquals(TOMORROW, saved.getValue().getStartsAt()),
        () -> assertEquals(NEXT_WEEK, saved.getValue().getEndsAt()),
        () -> assertEquals(NOW, saved.getValue().getCreatedAt()),
        () -> assertEquals("user2", created.toUser().username()),
        () -> assertEquals(DelegationStatus.UPCOMING, created.status()));
    verify(auditService)
        .record(
            eq(AuditAction.DELEGATION_CREATED),
            eq("DELEGATION"),
            any(),
            isNull(),
            eq(
                Map.of(
                    "fromUserId", 1L,
                    "toUserId", 2L,
                    "role", "MANAGER",
                    "startsAt", "2026-12-25T12:00+03:00",
                    "endsAt", "2026-12-31T12:00+03:00")));
  }

  @Test
  void thirtyDaysAreTheLongestPeriod() {
    Instant longest = TOMORROW.plus(Duration.ofDays(30));

    assertEquals(
        longest, service.create(request(TOMORROW, longest)).endsAt().toInstant(), "still allowed");
    assertRefused(ErrorCode.DELEGATION_TOO_LONG, request(TOMORROW, longest.plusNanos(1_000)));
  }

  @Test
  void aStartThatHasJustPassedIsAccepted() {
    DelegationResponse created = service.create(request(NOW.minusSeconds(59), TOMORROW));

    assertEquals(DelegationStatus.ACTIVE, created.status());
  }

  @Test
  void nobodyAppointsThemselves() {
    assertRefused(
        ErrorCode.DELEGATION_SELF,
        new DelegationRequest(1L, Role.MANAGER, time(TOMORROW), time(NEXT_WEEK)));
  }

  @Test
  void bothPeopleNeedTheRole() {
    giver.setRoles(roles(Role.MANAGER, Role.SECURITY));
    assertRefused(ErrorCode.DELEGATION_INVALID_ROLE, requestFor(Role.SECURITY));

    delegate.setRoles(roles(Role.MANAGER, Role.SYSTEM_OWNER));
    assertRefused(ErrorCode.DELEGATION_INVALID_ROLE, requestFor(Role.SYSTEM_OWNER));
  }

  @ParameterizedTest
  @EnumSource(
      value = Role.class,
      names = {"EMPLOYEE", "AUDITOR", "ADMIN"})
  void onlyApproverRolesAreGivenAway(Role role) {
    giver.setRoles(roles(Role.MANAGER, role));
    delegate.setRoles(roles(Role.MANAGER, role));

    assertRefused(ErrorCode.DELEGATION_INVALID_ROLE, requestFor(role));
  }

  @Test
  void theDelegateMustBeAnActiveUser() {
    delegate.setActive(false);
    assertInvalid("toUserId", "NOT_FOUND", request(TOMORROW, NEXT_WEEK));

    when(userRepository.findById(2L)).thenReturn(Optional.empty());
    assertInvalid("toUserId", "NOT_FOUND", request(TOMORROW, NEXT_WEEK));
  }

  @Test
  void thePeriodMustLieAheadAndMakeSense() {
    assertInvalid("endsAt", "NOT_AFTER_START", request(TOMORROW, TOMORROW));
    assertInvalid("endsAt", "NOT_AFTER_START", request(NEXT_WEEK, TOMORROW));
    // Less than the database can tell apart.
    assertInvalid("endsAt", "NOT_AFTER_START", request(TOMORROW, TOMORROW.plusNanos(999)));
    assertInvalid("endsAt", "IN_PAST", request(NOW.minusSeconds(60), NOW));

    OffsetDateTime tooLate = OffsetDateTime.of(10_000, 1, 1, 0, 0, 0, 0, ZoneOffset.UTC);
    OffsetDateTime tooEarly = OffsetDateTime.of(0, 1, 1, 0, 0, 0, 0, ZoneOffset.UTC);
    assertInvalid("startsAt", "INVALID", new DelegationRequest(2L, Role.MANAGER, tooLate, tooLate));
    assertInvalid(
        "startsAt", "INVALID", new DelegationRequest(2L, Role.MANAGER, tooEarly, time(NOW)));
    assertInvalid("endsAt", "INVALID", new DelegationRequest(2L, Role.MANAGER, time(NOW), tooLate));
  }

  @Test
  void aRoleIsGivenAwayOnlyOnceAtATime() {
    when(delegationRepository.existsOverlapping(1L, Role.MANAGER, TOMORROW, NEXT_WEEK, NOW))
        .thenReturn(true);

    assertRefused(ErrorCode.DELEGATION_OVERLAP, request(TOMORROW, NEXT_WEEK));
  }

  @Test
  @Tag("R7")
  @Tag("R10")
  void endingAnActiveDelegationEndsItNow() {
    Delegation delegation = stored(giver, delegate, NOW.minusSeconds(60), NEXT_WEEK);

    DelegationResponse before = service.end(ID);

    assertEquals(NOW, delegation.getEndsAt());
    assertEquals(NOW, delegation.getClosedAt(), "the scheduled job must not record an expiry");
    assertEquals(
        DelegationStatus.EXPIRED,
        DelegationStatus.at(NOW, delegation.getStartsAt(), delegation.getEndsAt()));
    assertEquals(DelegationStatus.ACTIVE, before.status());
    verify(delegationRepository, never()).delete(any());
    ArgumentCaptor<Map<String, Object>> oldValue = ArgumentCaptor.captor();
    ArgumentCaptor<Map<String, Object>> newValue = ArgumentCaptor.captor();
    verify(auditService)
        .record(
            eq(AuditAction.DELEGATION_ENDED),
            eq("DELEGATION"),
            eq(ID),
            oldValue.capture(),
            newValue.capture());
    assertEquals("2026-12-31T12:00+03:00", oldValue.getValue().get("endsAt"));
    assertEquals("2026-12-24T12:00+03:00", newValue.getValue().get("endsAt"));
  }

  @Test
  void cancellingADelegationThatHasNotStartedDeletesIt() {
    for (Instant start : List.of(NOW, TOMORROW)) {
      Delegation delegation = stored(giver, delegate, start, NEXT_WEEK);

      service.end(ID);

      verify(delegationRepository).delete(delegation);
      assertEquals(NEXT_WEEK, delegation.getEndsAt());
    }
    ArgumentCaptor<Map<String, Object>> newValue = ArgumentCaptor.captor();
    verify(auditService, times(2))
        .record(
            eq(AuditAction.DELEGATION_ENDED), eq("DELEGATION"), eq(ID), any(), newValue.capture());
    assertNull(newValue.getValue());
  }

  @Test
  @Tag("R10")
  void anExpiredDelegationIsNotEndedAgain() {
    Delegation delegation = stored(giver, delegate, NOW.minusSeconds(60), NOW);

    assertThrowsCode(ErrorCode.INVALID_STATE_TRANSITION, () -> service.end(ID));

    assertEquals(NOW, delegation.getEndsAt());
    verifyNoInteractions(auditService);
  }

  @Test
  void onlyTheGiverEndsADelegation() {
    Delegation delegation = stored(delegate, giver, NOW.minusSeconds(60), NEXT_WEEK);
    assertThrowsCode(ErrorCode.ACCESS_DENIED, () -> service.end(ID));

    delegation.setToUser(user(3L, Role.MANAGER));
    assertThrowsCode(ErrorCode.NOT_FOUND, () -> service.end(ID));
    assertThrowsCode(ErrorCode.NOT_FOUND, () -> service.end(404L));

    assertEquals(NEXT_WEEK, delegation.getEndsAt());
    verify(delegationRepository, never()).delete(any());
    verifyNoInteractions(auditService);
  }

  @Test
  void listIsFilteredByDirectionAndStatus() {
    Delegation givenUpcoming = delegation(11L, giver, delegate, TOMORROW, NEXT_WEEK);
    Delegation receivedActive = delegation(12L, delegate, giver, NOW, TOMORROW);
    Delegation givenExpired = delegation(13L, giver, delegate, NOW.minusSeconds(60), NOW);
    when(delegationRepository.findGivenOrReceived(1L))
        .thenReturn(List.of(givenUpcoming, receivedActive, givenExpired));

    assertAll(
        () -> assertEquals(List.of(11L, 12L, 13L), ids(null, null)),
        () -> assertEquals(List.of(11L, 13L), ids(DelegationScope.GIVEN, null)),
        () -> assertEquals(List.of(12L), ids(DelegationScope.RECEIVED, null)),
        () -> assertEquals(List.of(11L), ids(null, DelegationStatus.UPCOMING)),
        () -> assertEquals(List.of(12L), ids(null, DelegationStatus.ACTIVE)),
        () -> assertEquals(List.of(13L), ids(DelegationScope.GIVEN, DelegationStatus.EXPIRED)),
        () -> assertEquals(List.of(), ids(DelegationScope.RECEIVED, DelegationStatus.EXPIRED)));
  }

  @Test
  void candidatesAreTheOthersWithAnApproverRoleOfTheUser() {
    giver.setRoles(roles(Role.SECURITY, Role.EMPLOYEE, Role.MANAGER));
    when(userRepository.findOtherActiveUsersWithRole(Role.MANAGER, 1L))
        .thenReturn(List.of(delegate));

    assertEquals(
        Map.of(Role.MANAGER, List.of(UserRef.from(delegate)), Role.SECURITY, List.of()),
        service.candidates());
  }

  @Test
  void otherRolesHaveNoDelegations() {
    doThrow(new BusinessException(ErrorCode.ACCESS_DENIED))
        .when(currentUser)
        .requireAnyRole(Role.MANAGER, Role.SYSTEM_OWNER, Role.SECURITY);

    assertAll(
        () -> assertThrowsCode(ErrorCode.ACCESS_DENIED, () -> service.list(null, null)),
        () -> assertThrowsCode(ErrorCode.ACCESS_DENIED, service::candidates),
        () -> assertThrowsCode(ErrorCode.ACCESS_DENIED, () -> service.end(ID)));
    assertRefused(ErrorCode.ACCESS_DENIED, request(TOMORROW, NEXT_WEEK));
  }

  private List<Long> ids(DelegationScope scope, DelegationStatus status) {
    return service.list(scope, status).stream().map(DelegationResponse::id).toList();
  }

  private Delegation stored(User from, User to, Instant startsAt, Instant endsAt) {
    Delegation delegation = delegation(ID, from, to, startsAt, endsAt);
    when(delegationRepository.findById(ID)).thenReturn(Optional.of(delegation));
    return delegation;
  }

  private void assertInvalid(String field, String code, DelegationRequest request) {
    BusinessException thrown = assertRefused(ErrorCode.VALIDATION_FAILED, request);
    assertEquals(
        new FieldValidationError(field, code),
        assertInstanceOf(InvalidFieldException.class, thrown).getFieldError());
  }

  private BusinessException assertRefused(ErrorCode expected, DelegationRequest request) {
    clearInvocations(delegationRepository, auditService);
    BusinessException thrown = assertThrowsCode(expected, () -> service.create(request));
    verify(delegationRepository, never()).save(any());
    verifyNoInteractions(auditService);
    return thrown;
  }

  private static BusinessException assertThrowsCode(ErrorCode expected, Executable action) {
    BusinessException thrown = assertThrows(BusinessException.class, action);
    assertEquals(expected, thrown.getErrorCode());
    return thrown;
  }

  private static DelegationRequest request(Instant startsAt, Instant endsAt) {
    return new DelegationRequest(2L, Role.MANAGER, time(startsAt), time(endsAt));
  }

  private static DelegationRequest requestFor(Role role) {
    return new DelegationRequest(2L, role, time(TOMORROW), time(NEXT_WEEK));
  }

  private static OffsetDateTime time(Instant instant) {
    return instant.atOffset(ZoneOffset.UTC);
  }

  private static Delegation delegation(
      Long id, User from, User to, Instant startsAt, Instant endsAt) {
    Delegation delegation = new Delegation();
    delegation.setId(id);
    delegation.setFromUser(from);
    delegation.setToUser(to);
    delegation.setRole(Role.MANAGER);
    delegation.setStartsAt(startsAt);
    delegation.setEndsAt(endsAt);
    return delegation;
  }

  private static User user(Long id, Role... names) {
    User user = new User();
    user.setId(id);
    user.setUsername("user" + id);
    user.setFullName("User " + id);
    user.setActive(true);
    user.setRoles(roles(names));
    return user;
  }

  private static Set<RoleEntity> roles(Role... names) {
    return Arrays.stream(names)
        .map(
            name -> {
              RoleEntity role = new RoleEntity();
              role.setName(name);
              return role;
            })
        .collect(Collectors.toSet());
  }
}
