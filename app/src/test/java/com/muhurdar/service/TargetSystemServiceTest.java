package com.muhurdar.service;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

import com.muhurdar.core.exception.BusinessException;
import com.muhurdar.core.exception.ErrorCode;
import com.muhurdar.core.exception.FieldValidationError;
import com.muhurdar.core.exception.InvalidFieldException;
import com.muhurdar.core.security.CurrentUser;
import com.muhurdar.dto.PermissionCreateRequest;
import com.muhurdar.dto.PermissionRef;
import com.muhurdar.dto.SystemCreateRequest;
import com.muhurdar.dto.SystemResponse;
import com.muhurdar.dto.SystemUpdateRequest;
import com.muhurdar.model.AuditAction;
import com.muhurdar.model.Permission;
import com.muhurdar.model.RiskLevel;
import com.muhurdar.model.Role;
import com.muhurdar.model.RoleEntity;
import com.muhurdar.model.TargetSystem;
import com.muhurdar.model.User;
import com.muhurdar.repository.PermissionRepository;
import com.muhurdar.repository.TargetSystemRepository;
import com.muhurdar.repository.UserRepository;
import com.muhurdar.support.MutableClock;
import java.time.Instant;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.function.Executable;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.data.domain.Sort;

class TargetSystemServiceTest {

  private static final Instant CREATED = Instant.parse("2026-12-01T09:00:00Z");
  private static final Instant NOW = Instant.parse("2026-12-22T09:00:00Z");

  private final CurrentUser currentUser = mock(CurrentUser.class);
  private final TargetSystemRepository systemRepository = mock(TargetSystemRepository.class);
  private final PermissionRepository permissionRepository = mock(PermissionRepository.class);
  private final UserRepository userRepository = mock(UserRepository.class);
  private final AuditService auditService = mock(AuditService.class);
  private final TargetSystemService service =
      new TargetSystemService(
          currentUser,
          systemRepository,
          permissionRepository,
          userRepository,
          auditService,
          new MutableClock(NOW));

  private final User owner = user(1L, Role.SYSTEM_OWNER, true);
  private final TargetSystem erp = system(10L, "ERP");

  @BeforeEach
  void prepare() {
    user(2L, Role.SYSTEM_OWNER, true);
    user(3L, Role.EMPLOYEE, true);
    user(4L, Role.SYSTEM_OWNER, false);
    when(systemRepository.saveAndFlush(any()))
        .thenAnswer(
            call -> {
              TargetSystem system = call.getArgument(0);
              if (system.getId() == null) {
                system.setId(11L);
              }
              return system;
            });
    when(permissionRepository.saveAndFlush(any()))
        .thenAnswer(
            call -> {
              call.<Permission>getArgument(0).setId(21L);
              return call.getArgument(0);
            });
  }

  @Test
  void systemsAndPermissionsAreSorted() {
    TargetSystem payment = system(12L, "Ödeme");
    TargetSystem warehouse = system(13L, "Veri Ambarı");
    when(systemRepository.findAllWithOwner()).thenReturn(List.of(warehouse, erp, payment));
    when(permissionRepository.findAll(Sort.by("code")))
        .thenReturn(List.of(permission(5L, erp, "A"), permission(6L, erp, "B")));

    List<SystemResponse> systems = service.list();

    assertEquals(
        List.of("ERP", "Ödeme", "Veri Ambarı"),
        systems.stream().map(SystemResponse::name).toList());
    assertEquals(
        List.of("A", "B"),
        systems.getFirst().permissions().stream().map(PermissionRef::code).toList());
    assertEquals(List.of(), systems.getLast().permissions());
  }

  @Test
  @Tag("R7")
  void createdSystemIsRecorded() {
    SystemResponse response = service.create(new SystemCreateRequest(" CRM ", 1L, RiskLevel.LOW));

    assertEquals("CRM", response.name());
    verify(auditService)
        .record(
            AuditAction.SYSTEM_CREATED,
            "TARGET_SYSTEM",
            11L,
            null,
            Map.of("name", "CRM", "ownerId", 1L, "riskLevel", "LOW"));
  }

  @Test
  void ownerMustBeAnActiveSystemOwner() {
    for (long ownerId : List.of(3L, 4L, 99L)) {
      assertInvalid(
          "ownerId",
          "NOT_FOUND",
          () -> service.create(new SystemCreateRequest("CRM", ownerId, RiskLevel.LOW)));
      assertInvalid(
          "ownerId",
          "NOT_FOUND",
          () -> service.update(10L, new SystemUpdateRequest(null, ownerId, null)));
    }
    verifyNoInteractions(auditService);
  }

  @Test
  @Tag("R7")
  void onlyChangedFieldsOfASystemAreRecorded() {
    service.update(10L, new SystemUpdateRequest("ERP", 2L, RiskLevel.HIGH));

    assertEquals(NOW, erp.getUpdatedAt());
    verify(auditService)
        .record(
            AuditAction.SYSTEM_UPDATED,
            "TARGET_SYSTEM",
            10L,
            Map.of("ownerId", 1L, "riskLevel", "MEDIUM"),
            Map.of("ownerId", 2L, "riskLevel", "HIGH"));
  }

  @Test
  @Tag("R7")
  void unchangedSystemLeavesNoTraceAndMayKeepAnInactiveOwner() {
    owner.setActive(false);

    service.update(10L, new SystemUpdateRequest(null, 1L, null));

    assertEquals(CREATED, erp.getUpdatedAt());
    verify(systemRepository, never()).saveAndFlush(any());
    verifyNoInteractions(auditService);
  }

  @Test
  void takenSystemNameIsAnInvalidField() {
    doThrow(new DataIntegrityViolationException("name")).when(systemRepository).saveAndFlush(any());

    assertInvalid(
        "name",
        "DUPLICATE",
        () -> service.create(new SystemCreateRequest("ERP", 1L, RiskLevel.LOW)));
    assertInvalid(
        "name", "DUPLICATE", () -> service.update(10L, new SystemUpdateRequest("CRM", null, null)));
    verifyNoInteractions(auditService);
  }

  @Test
  @Tag("R7")
  void definedPermissionIsRecorded() {
    PermissionRef permission =
        service.definePermission(10L, new PermissionCreateRequest("ERP.X", RiskLevel.HIGH));

    assertEquals(new PermissionRef(21L, "ERP.X", RiskLevel.HIGH), permission);
    verify(auditService)
        .record(
            AuditAction.PERMISSION_DEFINED,
            "PERMISSION",
            21L,
            null,
            Map.of("systemId", 10L, "code", "ERP.X", "riskLevel", "HIGH"));
  }

  @Test
  void takenPermissionCodeIsAnInvalidFieldAlsoWhenAParallelRequestWasFaster() {
    PermissionCreateRequest request = new PermissionCreateRequest("ERP.X", RiskLevel.LOW);
    when(permissionRepository.findByCode("ERP.X"))
        .thenReturn(Optional.of(permission(5L, erp, "ERP.X")), Optional.empty());
    doThrow(new DataIntegrityViolationException("code"))
        .when(permissionRepository)
        .saveAndFlush(any());

    assertInvalid("code", "DUPLICATE", () -> service.definePermission(10L, request));
    assertInvalid("code", "DUPLICATE", () -> service.definePermission(10L, request));
    verifyNoInteractions(auditService);
  }

  @Test
  void unknownSystemIsNotFound() {
    assertEquals(
        ErrorCode.NOT_FOUND,
        errorOf(() -> service.update(99L, new SystemUpdateRequest("X", null, null))));
    assertEquals(
        ErrorCode.NOT_FOUND,
        errorOf(
            () -> service.definePermission(99L, new PermissionCreateRequest("X", RiskLevel.LOW))));
  }

  @Test
  void onlyAdminsChangeSystems() {
    doThrow(new BusinessException(ErrorCode.ACCESS_DENIED))
        .when(currentUser)
        .requireAnyRole(Role.ADMIN);

    for (Executable call :
        List.<Executable>of(
            () -> service.create(new SystemCreateRequest("CRM", 1L, RiskLevel.LOW)),
            () -> service.update(10L, new SystemUpdateRequest("X", null, null)),
            () -> service.definePermission(10L, new PermissionCreateRequest("X", RiskLevel.LOW)),
            service::ownerOptions)) {
      assertEquals(ErrorCode.ACCESS_DENIED, errorOf(call));
    }
    verify(systemRepository, never()).saveAndFlush(any());
    verifyNoInteractions(permissionRepository, auditService);
  }

  private static void assertInvalid(String field, String code, Executable call) {
    assertEquals(
        new FieldValidationError(field, code),
        assertThrows(InvalidFieldException.class, call).getFieldError());
  }

  private static ErrorCode errorOf(Executable call) {
    return assertThrows(BusinessException.class, call).getErrorCode();
  }

  private User user(Long id, Role role, boolean active) {
    User user = new User();
    user.setId(id);
    user.setUsername("user" + id);
    user.setFullName("User " + id);
    user.setActive(active);
    user.setRoles(Set.of(new RoleEntity(role)));
    when(userRepository.findById(id)).thenReturn(Optional.of(user));
    return user;
  }

  private TargetSystem system(Long id, String name) {
    TargetSystem system = new TargetSystem();
    system.setId(id);
    system.setName(name);
    system.setOwner(owner);
    system.setRiskLevel(RiskLevel.MEDIUM);
    system.setUpdatedAt(CREATED);
    when(systemRepository.findById(id)).thenReturn(Optional.of(system));
    when(systemRepository.findByIdForUpdate(id)).thenReturn(Optional.of(system));
    return system;
  }

  private static Permission permission(Long id, TargetSystem system, String code) {
    Permission permission = new Permission();
    permission.setId(id);
    permission.setSystem(system);
    permission.setCode(code);
    permission.setRiskLevel(RiskLevel.LOW);
    return permission;
  }
}
