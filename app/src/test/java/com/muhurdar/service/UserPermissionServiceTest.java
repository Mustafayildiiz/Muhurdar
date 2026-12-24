package com.muhurdar.service;

import static org.junit.jupiter.api.Assertions.assertAll;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import com.muhurdar.core.exception.BusinessException;
import com.muhurdar.core.exception.ErrorCode;
import com.muhurdar.core.security.CurrentUser;
import com.muhurdar.dto.PermissionRef;
import com.muhurdar.dto.UserPermissionResponse;
import com.muhurdar.model.Change;
import com.muhurdar.model.Permission;
import com.muhurdar.model.RiskLevel;
import com.muhurdar.model.Role;
import com.muhurdar.model.User;
import com.muhurdar.model.UserPermission;
import com.muhurdar.repository.UserPermissionRepository;
import com.muhurdar.repository.UserRepository;
import com.muhurdar.support.MutableClock;
import java.time.Instant;
import java.time.OffsetDateTime;
import java.time.temporal.ChronoUnit;
import java.util.List;
import java.util.Optional;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;

class UserPermissionServiceTest {

  private static final Instant NOW = Instant.parse("2026-12-24T09:00:00Z");

  private final CurrentUser currentUser = mock(CurrentUser.class);
  private final UserRepository userRepository = mock(UserRepository.class);
  private final UserPermissionRepository permissionRepository =
      mock(UserPermissionRepository.class);
  private final UserPermissionService service =
      new UserPermissionService(
          currentUser, userRepository, permissionRepository, new MutableClock(NOW));

  private final User director = user(1L, null);
  private final User manager = user(2L, director);
  private final User owner = user(3L, manager);
  private final User colleague = user(4L, manager);

  @BeforeEach
  void prepare() {
    when(userRepository.findById(3L)).thenReturn(Optional.of(owner));
    when(userRepository.findById(1L)).thenReturn(Optional.of(director));
    when(currentUser.require()).thenReturn(owner);
  }

  @Test
  @Tag("R10")
  void activePermissionsAreNeitherRevokedNorExpired() {
    UserPermission later = permission(10L, 8);
    UserPermission soon = permission(11L, 7);
    UserPermission expired = permission(12L, 0);
    UserPermission revoked = permission(13L, 5);
    revoked.setRevokedAt(NOW.minusSeconds(60));
    when(permissionRepository.findByUserId(3L)).thenReturn(List.of(later, soon, expired, revoked));

    assertEquals(List.of(11L, 10L), ids(service.list(3L, true)));

    List<UserPermissionResponse> all = service.list(3L, false);
    assertAll(
        () -> assertEquals(List.of(12L, 13L, 11L, 10L), ids(all)),
        () -> assertFalse(all.get(0).expiresSoon(), "expired"),
        () -> assertFalse(all.get(1).expiresSoon(), "revoked"),
        () -> assertTrue(all.get(2).expiresSoon(), "7 days"),
        () -> assertFalse(all.get(3).expiresSoon(), "8 days"));
  }

  @Test
  void permissionTellsWhichRecordGrantedIt() {
    Change change = new Change();
    change.setId(70L);
    UserPermission granted = permission(10L, 20);
    granted.setGrantedByChange(change);
    when(permissionRepository.findByUserId(3L)).thenReturn(List.of(granted, permission(11L, 30)));

    List<UserPermissionResponse> permissions = service.list(3L, false);

    assertEquals(
        new UserPermissionResponse(
            10L,
            new PermissionRef(30L, "ERP.REPORT_VIEW", RiskLevel.LOW),
            OffsetDateTime.parse("2027-01-13T12:00:00+03:00"),
            70L,
            null,
            false),
        permissions.get(0));
    assertNull(permissions.get(1).grantedByChangeId());
  }

  @Test
  void permissionsAreShownToTheUserTheManagerAndTheOversight() {
    assertEquals(List.of(), service.list(3L, true));

    when(currentUser.require()).thenReturn(manager);
    assertEquals(List.of(), service.list(3L, true));

    when(currentUser.require()).thenReturn(colleague);
    assertRejected(ErrorCode.ACCESS_DENIED, 3L);
    assertRejected(ErrorCode.ACCESS_DENIED, 1L);

    // Only the direct manager.
    when(currentUser.require()).thenReturn(director);
    assertRejected(ErrorCode.ACCESS_DENIED, 3L);

    when(currentUser.hasAnyRole(Role.SECURITY, Role.AUDITOR, Role.ADMIN)).thenReturn(true);
    assertEquals(List.of(), service.list(3L, true));
    assertRejected(ErrorCode.NOT_FOUND, 99L);
  }

  private void assertRejected(ErrorCode expected, Long userId) {
    BusinessException exception =
        assertThrows(BusinessException.class, () -> service.list(userId, true));
    assertEquals(expected, exception.getErrorCode());
  }

  private static List<Long> ids(List<UserPermissionResponse> permissions) {
    return permissions.stream().map(UserPermissionResponse::id).toList();
  }

  private static UserPermission permission(Long id, int daysLeft) {
    Permission permission = new Permission();
    permission.setId(30L);
    permission.setCode("ERP.REPORT_VIEW");
    permission.setRiskLevel(RiskLevel.LOW);
    UserPermission userPermission = new UserPermission();
    userPermission.setId(id);
    userPermission.setPermission(permission);
    userPermission.setValidUntil(NOW.plus(daysLeft, ChronoUnit.DAYS));
    return userPermission;
  }

  private static User user(Long id, User manager) {
    User user = new User();
    user.setId(id);
    user.setManager(manager);
    return user;
  }
}
