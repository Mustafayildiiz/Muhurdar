package com.muhurdar.service;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.inOrder;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.verifyNoMoreInteractions;
import static org.mockito.Mockito.when;

import com.muhurdar.core.exception.BusinessException;
import com.muhurdar.core.exception.ErrorCode;
import com.muhurdar.core.exception.FieldValidationError;
import com.muhurdar.core.exception.InvalidFieldException;
import com.muhurdar.core.security.CurrentUser;
import com.muhurdar.dto.RoleUserCount;
import com.muhurdar.dto.UserCreateRequest;
import com.muhurdar.dto.UserResponse;
import com.muhurdar.dto.UserUpdateRequest;
import com.muhurdar.model.AuditAction;
import com.muhurdar.model.Role;
import com.muhurdar.model.RoleEntity;
import com.muhurdar.model.User;
import com.muhurdar.repository.RoleRepository;
import com.muhurdar.repository.UserRepository;
import com.muhurdar.support.MutableClock;
import java.time.Instant;
import java.util.Arrays;
import java.util.Collections;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.function.Executable;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.EnumSource;
import org.junit.jupiter.params.provider.ValueSource;
import org.mockito.ArgumentCaptor;
import org.mockito.InOrder;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.data.domain.PageRequest;
import org.springframework.security.crypto.password.PasswordEncoder;

class UserAdminServiceTest {

  private static final Instant CREATED = Instant.parse("2026-12-01T09:00:00Z");
  private static final Instant NOW = Instant.parse("2026-12-22T09:00:00Z");
  private static final String PASSWORD = "Yeniparola1";

  private final CurrentUser currentUser = mock(CurrentUser.class);
  private final UserRepository userRepository = mock(UserRepository.class);
  private final RoleRepository roleRepository = mock(RoleRepository.class);
  private final PasswordEncoder passwordEncoder = mock(PasswordEncoder.class);
  private final AuditService auditService = mock(AuditService.class);
  private final ApplicationEventPublisher eventPublisher = mock(ApplicationEventPublisher.class);
  private final UserAdminService service =
      new UserAdminService(
          currentUser,
          userRepository,
          roleRepository,
          new PasswordPolicy(),
          passwordEncoder,
          auditService,
          eventPublisher,
          new MutableClock(NOW));

  private final User director = user(1L, null);
  private final User manager = user(2L, director);
  private final User employee = user(3L, manager);

  @BeforeEach
  void prepare() {
    when(passwordEncoder.encode(any())).thenReturn("new-hash");
    when(roleRepository.findByNameIn(any()))
        .thenAnswer(call -> call.<Set<Role>>getArgument(0).stream().map(RoleEntity::new).toList());
  }

  @ParameterizedTest(name = "manager {0} of user 1")
  @ValueSource(longs = {1, 2, 3})
  void managerFromTheOwnTeamIsRejected(long managerId) {
    BusinessException exception =
        assertThrows(BusinessException.class, () -> service.update(1L, withManager(managerId)));

    assertEquals(ErrorCode.MANAGER_CYCLE, exception.getErrorCode());
    assertNull(director.getManager());
    verifyNoInteractions(auditService);
  }

  @Test
  void managerOutsideTheOwnTeamIsAccepted() {
    UserResponse response = service.update(3L, withManager(1L));

    assertEquals(1L, response.manager().id());
    verifyUpdateRecorded(3L, Map.of("managerId", 2L), Map.of("managerId", 1L));
  }

  @Test
  void hierarchyIsLockedBeforeTheUserAndOnlyForManagerChanges() {
    service.update(3L, withManager(1L));
    InOrder order = inOrder(userRepository);
    order.verify(userRepository).lockManagerHierarchy();
    order.verify(userRepository).findByIdForUpdate(3L);

    service.update(3L, new UserUpdateRequest("Yeni Ad", null, null, null));
    order.verify(userRepository, never()).lockManagerHierarchy();
  }

  @Test
  void existingLoopInTheDataDoesNotHangTheCheck() {
    User first = user(8L, null);
    User second = user(9L, first);
    link(first, second);

    assertEquals(8L, service.update(3L, withManager(8L)).manager().id());
  }

  @Test
  void missingManagerFieldKeepsTheManagerAndEmptyOneRemovesIt() {
    service.update(3L, new UserUpdateRequest("Yeni Ad", null, null, null));
    assertEquals(manager, employee.getManager());

    service.update(3L, new UserUpdateRequest(null, Optional.empty(), null, null));
    assertNull(employee.getManager());
    verifyUpdateRecorded(3L, Map.of("managerId", 2L), Collections.singletonMap("managerId", null));
  }

  @Test
  void unknownManagerIsAnInvalidField() {
    InvalidFieldException exception =
        assertThrows(InvalidFieldException.class, () -> service.update(3L, withManager(99L)));

    assertEquals(new FieldValidationError("managerId", "NOT_FOUND"), exception.getFieldError());
  }

  @Test
  void onlyChangedFieldsAreRecorded() {
    service.update(3L, new UserUpdateRequest("  Yeni Ad ", Optional.of(2L), true, null));

    assertEquals("Yeni Ad", employee.getFullName());
    assertEquals(NOW, employee.getUpdatedAt());
    verifyUpdateRecorded(3L, Map.of("fullName", "User 3"), Map.of("fullName", "Yeni Ad"));
    verifyNoMoreInteractions(auditService);
  }

  @Test
  void passwordChangeIsRecordedWithoutTheHash() {
    service.update(3L, new UserUpdateRequest(null, null, null, PASSWORD));

    assertEquals("new-hash", employee.getPasswordHash());
    verifyUpdateRecorded(3L, Map.of(), Map.of("passwordChanged", true));
  }

  @Test
  @Tag("R7")
  void requestWithoutChangesLeavesNoTrace() {
    service.update(3L, new UserUpdateRequest("User 3", Optional.of(2L), true, null));

    assertEquals(CREATED, employee.getUpdatedAt());
    verifyNoInteractions(auditService, eventPublisher);
  }

  @Test
  @Tag("R7")
  void deactivationIsRecordedAndPublishedOnce() {
    service.update(3L, withActive(false));
    service.update(3L, withActive(false));

    assertFalse(employee.isActive());
    assertEquals(NOW, employee.getUpdatedAt());
    verify(auditService)
        .record(
            AuditAction.USER_DEACTIVATED,
            "USER",
            3L,
            Map.of("active", true),
            Map.of("active", false));
    verify(eventPublisher).publishEvent(new UserDeactivatedEvent(3L));
    verifyNoMoreInteractions(auditService, eventPublisher);
  }

  @Test
  @Tag("R7")
  void activationIsRecordedButNotPublished() {
    employee.setActive(false);

    service.update(3L, withActive(true));

    assertTrue(employee.isActive());
    verify(auditService)
        .record(
            AuditAction.USER_ACTIVATED,
            "USER",
            3L,
            Map.of("active", false),
            Map.of("active", true));
    verifyNoInteractions(eventPublisher);
  }

  @Test
  void nameAndActivityInOneRequestAreTwoEvents() {
    service.update(3L, new UserUpdateRequest("Yeni Ad", null, false, null));

    verifyUpdateRecorded(3L, Map.of("fullName", "User 3"), Map.of("fullName", "Yeni Ad"));
    verify(auditService).record(eq(AuditAction.USER_DEACTIVATED), eq("USER"), eq(3L), any(), any());
  }

  @Test
  void demoAccountIsLockedEvenWithoutAChange() {
    employee.setDemo(true);

    BusinessException exception =
        assertThrows(
            BusinessException.class,
            () -> service.update(3L, new UserUpdateRequest(null, null, null, null)));

    assertEquals(ErrorCode.DEMO_ACCOUNT_LOCKED, exception.getErrorCode());
    verifyNoInteractions(auditService);
  }

  @Test
  void unknownUserIsNotFound() {
    assertEquals(
        ErrorCode.NOT_FOUND,
        assertThrows(BusinessException.class, () -> service.update(99L, withActive(false)))
            .getErrorCode());
    assertEquals(
        ErrorCode.NOT_FOUND,
        assertThrows(BusinessException.class, () -> service.editData(99L)).getErrorCode());
  }

  @Test
  void createdUserIsStoredAndRecordedWithoutPassword() {
    UserResponse response = service.create(newUser(2L), true);

    ArgumentCaptor<User> saved = ArgumentCaptor.captor();
    verify(userRepository).saveAndFlush(saved.capture());
    assertEquals("new-hash", saved.getValue().getPasswordHash());
    assertEquals(NOW, saved.getValue().getCreatedAt());
    assertEquals("Ece Yıldırım", response.fullName());
    assertEquals(List.of(Role.EMPLOYEE, Role.MANAGER), response.roles());
    assertFalse(response.isDemo());
    Map<String, Object> expected = new HashMap<>();
    expected.put("username", "ece.yildirim");
    expected.put("fullName", "Ece Yıldırım");
    expected.put("managerId", 2L);
    expected.put("roles", List.of("EMPLOYEE", "MANAGER"));
    expected.put("locale", "en");
    expected.put("active", true);
    verify(auditService).record(AuditAction.USER_CREATED, "USER", null, null, expected);
    verifyNoInteractions(eventPublisher);
  }

  @Test
  void userCanBeCreatedInactiveAndWithoutManager() {
    UserResponse response = service.create(newUser(null), false);

    assertFalse(response.active());
    assertNull(response.manager());
    verifyNoInteractions(eventPublisher);
  }

  @Test
  void takenUsernameIsRejectedAlsoWhenAParallelRequestWasFaster() {
    when(userRepository.saveAndFlush(any())).thenThrow(new DataIntegrityViolationException("dup"));
    assertEquals(ErrorCode.USERNAME_TAKEN, creationError());

    when(userRepository.existsByUsername("ece.yildirim")).thenReturn(true);
    assertEquals(ErrorCode.USERNAME_TAKEN, creationError());
    verifyNoInteractions(auditService);
  }

  @Test
  void weakPasswordIsRejected() {
    assertEquals(
        ErrorCode.WEAK_PASSWORD,
        assertThrows(
                BusinessException.class,
                () -> service.update(3L, new UserUpdateRequest(null, null, null, "kisa1")))
            .getErrorCode());
    assertEquals("old-hash", employee.getPasswordHash());
  }

  @Test
  @Tag("R7")
  void roleChangeIsRecordedWithBothLists() {
    giveRoles(employee, Role.EMPLOYEE);
    signIn(director);

    UserResponse response = service.changeRoles(3L, Set.of(Role.SECURITY, Role.EMPLOYEE));

    assertEquals(List.of(Role.EMPLOYEE, Role.SECURITY), response.roles());
    assertEquals(NOW, employee.getUpdatedAt());
    verify(auditService)
        .record(
            AuditAction.ROLES_CHANGED,
            "USER",
            3L,
            Map.of("roles", List.of("EMPLOYEE")),
            Map.of("roles", List.of("EMPLOYEE", "SECURITY")));
  }

  @Test
  @Tag("R7")
  void sameRoleListLeavesNoTrace() {
    giveRoles(employee, Role.EMPLOYEE, Role.MANAGER);

    service.changeRoles(3L, Set.of(Role.MANAGER, Role.EMPLOYEE));

    assertEquals(CREATED, employee.getUpdatedAt());
    verifyNoInteractions(auditService);
  }

  @ParameterizedTest
  @EnumSource(
      value = Role.class,
      names = {"MANAGER", "SYSTEM_OWNER", "SECURITY"})
  void adminCannotTakeAnApproverRole(Role approverRole) {
    giveRoles(employee, Role.ADMIN);
    signIn(employee);

    BusinessException exception =
        assertThrows(
            BusinessException.class,
            () -> service.changeRoles(3L, Set.of(Role.ADMIN, approverRole)));

    assertEquals(ErrorCode.ADMIN_SELF_APPROVER_ROLE, exception.getErrorCode());
    assertEquals(List.of(Role.ADMIN), UserResponse.from(employee).roles());
    verifyNoInteractions(auditService);
  }

  @Test
  void adminMayChangeTheOwnRolesThatDoNotApprove() {
    giveRoles(employee, Role.ADMIN, Role.MANAGER);
    signIn(employee);

    service.changeRoles(3L, Set.of(Role.ADMIN, Role.MANAGER, Role.AUDITOR));
    UserResponse response = service.changeRoles(3L, Set.of(Role.ADMIN));

    assertEquals(List.of(Role.ADMIN), response.roles());
  }

  @Test
  void lastActiveAdministratorIsKept() {
    giveRoles(employee, Role.ADMIN);

    assertLastAdministrator("active", () -> service.update(3L, withActive(false)));
    assertLastAdministrator("roles", () -> service.changeRoles(3L, Set.of(Role.EMPLOYEE)));
    assertTrue(employee.isActive());
    verifyNoInteractions(auditService, eventPublisher);

    when(userRepository.findOtherActiveUsersWithRole(Role.ADMIN, 3L)).thenReturn(List.of(director));
    service.update(3L, withActive(false));
    assertFalse(employee.isActive());
  }

  @Test
  void inactiveAdministratorMayLoseTheRole() {
    giveRoles(employee, Role.ADMIN);
    employee.setActive(false);

    UserResponse response = service.changeRoles(3L, Set.of(Role.EMPLOYEE));

    assertEquals(List.of(Role.EMPLOYEE), response.roles());
  }

  private static void assertLastAdministrator(String field, Executable call) {
    InvalidFieldException exception = assertThrows(InvalidFieldException.class, call);
    assertEquals(new FieldValidationError(field, "LAST_ADMIN"), exception.getFieldError());
  }

  @Test
  void rolesOfDemoAccountsAndUnknownUsersCannotBeChanged() {
    employee.setDemo(true);

    assertEquals(
        ErrorCode.DEMO_ACCOUNT_LOCKED,
        assertThrows(BusinessException.class, () -> service.changeRoles(3L, Set.of(Role.EMPLOYEE)))
            .getErrorCode());
    assertEquals(
        ErrorCode.NOT_FOUND,
        assertThrows(BusinessException.class, () -> service.changeRoles(99L, Set.of(Role.EMPLOYEE)))
            .getErrorCode());
    verifyNoInteractions(auditService);
  }

  @Test
  void rolesWithoutUsersAreCountedAsZero() {
    when(userRepository.countUsersByRole()).thenReturn(List.of(new RoleUserCount(Role.ADMIN, 2)));

    Map<Role, Long> counts = service.countByRole();

    assertEquals(Set.of(Role.values()), counts.keySet());
    assertEquals(2, counts.get(Role.ADMIN));
    assertEquals(0, counts.get(Role.SECURITY));
  }

  @Test
  void onlyAdminsManageUsers() {
    doThrow(new BusinessException(ErrorCode.ACCESS_DENIED))
        .when(currentUser)
        .requireAnyRole(Role.ADMIN);
    doThrow(new BusinessException(ErrorCode.ACCESS_DENIED))
        .when(currentUser)
        .requireAnyRole(Role.ADMIN, Role.SECURITY, Role.AUDITOR);

    for (Executable call :
        List.<Executable>of(
            () -> service.create(newUser(2L), true),
            () -> service.update(3L, withActive(false)),
            () -> service.changeRoles(3L, Set.of(Role.EMPLOYEE)),
            () -> service.countByRole(),
            () -> service.editData(3L),
            () -> service.managerOptions(3L),
            () -> service.search(null, null, null, PageRequest.of(0, 20)))) {
      assertEquals(
          ErrorCode.ACCESS_DENIED, assertThrows(BusinessException.class, call).getErrorCode());
    }
    verifyNoInteractions(userRepository, auditService);
  }

  private ErrorCode creationError() {
    return assertThrows(BusinessException.class, () -> service.create(newUser(2L), true))
        .getErrorCode();
  }

  private void verifyUpdateRecorded(Long id, Map<String, ?> before, Map<String, ?> after) {
    verify(auditService).record(AuditAction.USER_UPDATED, "USER", id, before, after);
  }

  private static UserCreateRequest newUser(Long managerId) {
    return new UserCreateRequest(
        "ece.yildirim",
        " Ece Yıldırım ",
        PASSWORD,
        managerId,
        Set.of(Role.MANAGER, Role.EMPLOYEE),
        "en");
  }

  private static UserUpdateRequest withManager(long managerId) {
    return new UserUpdateRequest(null, Optional.of(managerId), null, null);
  }

  private static UserUpdateRequest withActive(boolean active) {
    return new UserUpdateRequest(null, null, active, null);
  }

  private User user(Long id, User manager) {
    User user = new User();
    user.setId(id);
    user.setUsername("user" + id);
    user.setFullName("User " + id);
    user.setPasswordHash("old-hash");
    user.setUpdatedAt(CREATED);
    link(user, manager);
    when(userRepository.findById(id)).thenReturn(Optional.of(user));
    when(userRepository.findByIdForUpdate(id)).thenReturn(Optional.of(user));
    return user;
  }

  private void signIn(User user) {
    when(currentUser.require()).thenReturn(user);
  }

  private static void giveRoles(User user, Role... roles) {
    user.setRoles(new HashSet<>(Arrays.stream(roles).map(RoleEntity::new).toList()));
  }

  private void link(User user, User manager) {
    user.setManager(manager);
    when(userRepository.findManagerId(user.getId()))
        .thenReturn(Optional.ofNullable(manager).map(User::getId));
  }
}
