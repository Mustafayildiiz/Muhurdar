package com.muhurdar.service;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import com.muhurdar.model.Change;
import com.muhurdar.model.ChangeStatus;
import com.muhurdar.model.ChangeType;
import com.muhurdar.model.Outcome;
import com.muhurdar.model.Permission;
import com.muhurdar.model.Role;
import com.muhurdar.model.RoleEntity;
import com.muhurdar.model.TargetSystem;
import com.muhurdar.model.User;
import com.muhurdar.model.UserPermission;
import com.muhurdar.repository.UserPermissionRepository;
import com.muhurdar.support.MutableClock;
import java.time.Instant;
import java.util.Arrays;
import java.util.Optional;
import java.util.stream.Collectors;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.EnumSource;

class RevocationPolicyTest {

  private static final Instant NOW = Instant.parse("2026-12-24T09:00:00Z");

  private final UserPermissionRepository repository = mock(UserPermissionRepository.class);
  private final RevocationPolicy policy = new RevocationPolicy(repository, new MutableClock(NOW));

  private final User director = user(1L, Role.MANAGER);
  private final User manager = user(2L, Role.MANAGER);
  private final User holder = user(3L, Role.EMPLOYEE);
  private final User owner = user(4L, Role.SYSTEM_OWNER);
  private final UserPermission permission = new UserPermission();
  private final Change change = new Change();

  @BeforeEach
  void prepare() {
    manager.setManager(director);
    holder.setManager(manager);
    TargetSystem system = new TargetSystem();
    system.setOwner(owner);
    Permission granted = new Permission();
    granted.setSystem(system);
    permission.setUser(holder);
    permission.setPermission(granted);
    permission.setValidUntil(NOW.plusSeconds(1));
    change.setId(7L);
    change.setType(ChangeType.ACCESS_REQUEST);
    change.setStatus(ChangeStatus.CLOSED);
    change.setOutcome(Outcome.SUCCESS);
    when(repository.findByGrantedByChangeId(7L)).thenReturn(Optional.of(permission));
  }

  @Test
  void holderManagerOwnerAndSecurityAreInScope() {
    assertTrue(policy.isInScope(holder, permission));
    assertTrue(policy.isInScope(manager, permission));
    assertTrue(policy.isInScope(owner, permission));
    assertTrue(policy.isInScope(user(5L, Role.SECURITY), permission));
  }

  @Test
  void nobodyElseIsInScope() {
    assertFalse(policy.isInScope(director, permission), "only the direct manager");
    assertFalse(policy.isInScope(user(6L, Role.MANAGER), permission));
    assertFalse(policy.isInScope(user(6L, Role.SYSTEM_OWNER), permission));
    assertFalse(policy.isInScope(user(6L, Role.EMPLOYEE), permission));
    assertFalse(policy.isInScope(user(6L, Role.AUDITOR), permission));
    assertFalse(policy.isInScope(user(6L, Role.ADMIN), permission));
    holder.setManager(null);
    assertFalse(policy.isInScope(manager, permission));
  }

  @ParameterizedTest
  @EnumSource(ChangeStatus.class)
  void onlyAGrantThatWasCarriedOutIsOffered(ChangeStatus status) {
    change.setStatus(status);

    assertEquals(
        status == ChangeStatus.IMPLEMENTED || status == ChangeStatus.CLOSED,
        policy.canRevokeGrantOf(change, manager));
  }

  @ParameterizedTest
  @CsvSource({
    "ACCESS_REQUEST, SUCCESS, true",
    "ACCESS_REQUEST, FAILED_ROLLED_BACK, false",
    "ACCESS_REVOKE, SUCCESS, false",
    "SYSTEM_CHANGE, SUCCESS, false"
  })
  void onlyASuccessfulAccessRequestIsOffered(ChangeType type, Outcome outcome, boolean offered) {
    change.setType(type);
    change.setOutcome(outcome);

    assertEquals(offered, policy.canRevokeGrantOf(change, manager));
  }

  @Test
  @Tag("R10")
  void permissionThatIsOverIsNotOffered() {
    assertTrue(policy.canRevokeGrantOf(change, manager));
    assertFalse(policy.canRevokeGrantOf(change, director));

    permission.setValidUntil(NOW);
    assertFalse(policy.canRevokeGrantOf(change, manager));

    permission.setValidUntil(NOW.plusSeconds(1));
    permission.setRevokedAt(NOW);
    assertFalse(policy.canRevokeGrantOf(change, manager));

    when(repository.findByGrantedByChangeId(7L)).thenReturn(Optional.empty());
    assertFalse(policy.canRevokeGrantOf(change, manager));
  }

  private static User user(Long id, Role... roles) {
    User user = new User();
    user.setId(id);
    user.setRoles(
        Arrays.stream(roles)
            .map(
                role -> {
                  RoleEntity entity = new RoleEntity();
                  entity.setName(role);
                  return entity;
                })
            .collect(Collectors.toSet()));
    return user;
  }
}
