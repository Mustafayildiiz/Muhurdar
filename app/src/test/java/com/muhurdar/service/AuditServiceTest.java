package com.muhurdar.service;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import com.muhurdar.core.exception.BusinessException;
import com.muhurdar.core.exception.ErrorCode;
import com.muhurdar.core.security.CurrentActorProvider;
import com.muhurdar.dto.AuditFilter;
import com.muhurdar.model.AuditAction;
import com.muhurdar.model.AuditLog;
import com.muhurdar.model.Role;
import com.muhurdar.model.User;
import com.muhurdar.repository.AuditLogRepository;
import jakarta.persistence.EntityManager;
import java.lang.reflect.Method;
import java.time.Clock;
import java.time.Instant;
import java.time.ZoneId;
import java.util.Arrays;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.springframework.data.domain.PageRequest;

@Tag("R7")
class AuditServiceTest {

  private static final Instant FIXED_NOW = Instant.parse("2026-12-22T12:00:00Z");

  private AuditLogRepository repository;
  private CurrentActorProvider actorProvider;
  private AuditService auditService;

  @BeforeEach
  void setUp() {
    repository = mock(AuditLogRepository.class);
    actorProvider = mock(CurrentActorProvider.class);
    EntityManager entityManager = mock(EntityManager.class);
    auditService =
        new AuditService(
            repository, entityManager, actorProvider, Clock.fixed(FIXED_NOW, ZoneId.of("UTC")));
    when(repository.save(any(AuditLog.class))).thenAnswer(inv -> inv.getArgument(0));
  }

  @Test
  void recordStoresAuthenticatedActorAndSanitizesPasswords() {
    User actor = new User();
    actor.setId(5L);
    actor.setUsername("admin1");
    actor.setFullName("Onur Kurt");
    when(actorProvider.currentUser()).thenReturn(Optional.of(actor));

    AuditLog saved =
        auditService.record(
            AuditAction.USER_UPDATED,
            "USER",
            10L,
            Map.of("passwordHash", "$2a$10$old"),
            Map.of("password", "Secret1234", "passwordChanged", true));

    assertEquals(actor, saved.getActor());
    assertEquals(FIXED_NOW, saved.getCreatedAt());
    assertTrue(saved.getOldValue().isEmpty());
    assertEquals(Map.of("passwordChanged", true), saved.getNewValue());
    assertFalse(saved.getNewValue().containsKey("password"));
  }

  @Test
  void recordWithoutAuthenticatedUserMarksSystemTrue() {
    when(actorProvider.currentUser()).thenReturn(Optional.empty());

    AuditLog saved =
        auditService.record(
            AuditAction.PERMISSION_EXPIRED, "USER_PERMISSION", 99L, null, Map.of("id", 99L));

    assertNull(saved.getActor());
    assertEquals(true, saved.getNewValue().get(AuditService.SYSTEM_FLAG_KEY));
  }

  @Test
  void recordSystemAlwaysUsesNullActorAndSystemFlag() {
    User actor = new User();
    actor.setId(1L);
    when(actorProvider.currentUser()).thenReturn(Optional.of(actor));

    AuditLog saved =
        auditService.recordSystem(AuditAction.DELEGATION_EXPIRED, "DELEGATION", 7L, null, null);

    assertNull(saved.getActor());
    assertEquals(Map.of(AuditService.SYSTEM_FLAG_KEY, true), saved.getNewValue());
  }

  @Test
  void recordUnauthenticatedHasNoActorAndNoSystemFlag() {
    AuditLog saved =
        auditService.recordUnauthenticated(
            AuditAction.LOGIN_FAILED, "USER", 3L, null, Map.of("failedLoginCount", 1));

    assertNull(saved.getActor());
    assertEquals(Map.of("failedLoginCount", 1), saved.getNewValue());
  }

  @Test
  void searchRejectsRolesOtherThanSecurityAndAuditor() {
    for (Set<Role> roles :
        List.of(
            Set.<Role>of(),
            Set.of(Role.EMPLOYEE),
            Set.of(Role.MANAGER),
            Set.of(Role.SYSTEM_OWNER),
            Set.of(Role.ADMIN))) {
      when(actorProvider.currentRoles()).thenReturn(roles);
      BusinessException ex =
          assertThrows(
              BusinessException.class,
              () -> auditService.search(AuditFilter.ofChange(1L), PageRequest.of(0, 20)));
      assertEquals(ErrorCode.ACCESS_DENIED, ex.getErrorCode());
      BusinessException actors = assertThrows(BusinessException.class, auditService::actors);
      assertEquals(ErrorCode.ACCESS_DENIED, actors.getErrorCode());
    }
  }

  @Test
  void pageSizeIsClampedBetweenOneAndOneHundred() {
    assertEquals(1, AuditService.clampPageSize(0));
    assertEquals(20, AuditService.clampPageSize(20));
    assertEquals(100, AuditService.clampPageSize(500));
  }

  @Test
  void auditLogRepositoryExposesNoDeleteMethods() {
    boolean hasDelete =
        Arrays.stream(AuditLogRepository.class.getMethods())
            .map(Method::getName)
            .anyMatch(name -> name.startsWith("delete") || name.equals("remove"));
    assertFalse(hasDelete, "AuditLogRepository must be append-only");
  }
}
