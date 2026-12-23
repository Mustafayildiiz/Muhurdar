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
import com.muhurdar.dto.SodRuleCreateRequest;
import com.muhurdar.dto.SodRuleResponse;
import com.muhurdar.model.AuditAction;
import com.muhurdar.model.Permission;
import com.muhurdar.model.RiskLevel;
import com.muhurdar.model.Role;
import com.muhurdar.model.SodRule;
import com.muhurdar.repository.PermissionRepository;
import com.muhurdar.repository.SodRuleRepository;
import com.muhurdar.support.MutableClock;
import java.time.Instant;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.function.Executable;
import org.springframework.dao.DataIntegrityViolationException;

class SodRuleServiceTest {

  private final CurrentUser currentUser = mock(CurrentUser.class);
  private final SodRuleRepository sodRuleRepository = mock(SodRuleRepository.class);
  private final PermissionRepository permissionRepository = mock(PermissionRepository.class);
  private final AuditService auditService = mock(AuditService.class);
  private final SodRuleService service =
      new SodRuleService(
          currentUser,
          sodRuleRepository,
          permissionRepository,
          auditService,
          new MutableClock(Instant.parse("2026-12-22T09:00:00Z")));

  private final Permission create = permission(1L, "ERP.CREATE");
  private final Permission approve = permission(2L, "ERP.APPROVE");

  @BeforeEach
  void prepare() {
    when(sodRuleRepository.saveAndFlush(any()))
        .thenAnswer(
            call -> {
              call.<SodRule>getArgument(0).setId(7L);
              return call.getArgument(0);
            });
  }

  @Test
  @Tag("R7")
  void createdRuleIsRecorded() {
    SodRuleResponse rule = service.create(new SodRuleCreateRequest(1L, 2L, " Four eyes "));

    assertEquals("ERP.CREATE", rule.permissionA().code());
    assertEquals("ERP.APPROVE", rule.permissionB().code());
    verify(auditService)
        .record(
            AuditAction.SOD_RULE_CREATED,
            "SOD_RULE",
            7L,
            null,
            Map.of("permissionAId", 1L, "permissionBId", 2L, "description", "Four eyes"));
  }

  @Test
  void knownPairIsRejectedAlsoWhenAParallelRequestWasFaster() {
    when(sodRuleRepository.existsPair(2L, 1L)).thenReturn(true, false);
    doThrow(new DataIntegrityViolationException("pair"))
        .when(sodRuleRepository)
        .saveAndFlush(any());

    assertInvalid("DUPLICATE", 2L, 1L);
    assertInvalid("DUPLICATE", 2L, 1L);
    verifyNoInteractions(auditService);
  }

  @Test
  void permissionCannotConflictWithItself() {
    assertInvalid("SAME_PERMISSION", 1L, 1L);
  }

  @Test
  void unknownPermissionIsRejected() {
    assertEquals(
        ErrorCode.PERMISSION_NOT_FOUND,
        errorOf(() -> service.create(new SodRuleCreateRequest(1L, 99L, "x"))));
    assertEquals(
        ErrorCode.PERMISSION_NOT_FOUND,
        errorOf(() -> service.create(new SodRuleCreateRequest(99L, 2L, "x"))));
  }

  @Test
  @Tag("R7")
  void deletedRuleIsRecordedWithItsContent() {
    SodRule rule = rule(5L, create, approve);
    when(sodRuleRepository.findById(5L)).thenReturn(Optional.of(rule));

    service.delete(5L);

    verify(sodRuleRepository).delete(rule);
    verify(auditService)
        .record(
            AuditAction.SOD_RULE_DELETED,
            "SOD_RULE",
            5L,
            Map.of("permissionAId", 1L, "permissionBId", 2L, "description", "rule 5"),
            null);
    assertEquals(ErrorCode.NOT_FOUND, errorOf(() -> service.delete(6L)));
  }

  @Test
  void rulesAreSortedByTheirCodes() {
    Permission view = permission(3L, "ERP.VIEW");
    when(sodRuleRepository.findAllWithPermissions())
        .thenReturn(
            List.of(rule(1L, view, create), rule(2L, approve, view), rule(3L, approve, create)));

    assertEquals(List.of(3L, 2L, 1L), service.list().stream().map(SodRuleResponse::id).toList());
  }

  @Test
  void onlyAdminsChangeRules() {
    doThrow(new BusinessException(ErrorCode.ACCESS_DENIED))
        .when(currentUser)
        .requireAnyRole(Role.ADMIN);

    assertEquals(
        ErrorCode.ACCESS_DENIED,
        errorOf(() -> service.create(new SodRuleCreateRequest(1L, 2L, "x"))));
    assertEquals(ErrorCode.ACCESS_DENIED, errorOf(() -> service.delete(5L)));
    verify(sodRuleRepository, never()).delete(any());
    verifyNoInteractions(auditService);
  }

  private void assertInvalid(String code, long first, long second) {
    assertEquals(
        new FieldValidationError("permissionBId", code),
        assertThrows(
                InvalidFieldException.class,
                () -> service.create(new SodRuleCreateRequest(first, second, "x")))
            .getFieldError());
  }

  private static ErrorCode errorOf(Executable call) {
    return assertThrows(BusinessException.class, call).getErrorCode();
  }

  private Permission permission(Long id, String code) {
    Permission permission = new Permission();
    permission.setId(id);
    permission.setCode(code);
    permission.setRiskLevel(RiskLevel.LOW);
    when(permissionRepository.findById(id)).thenReturn(Optional.of(permission));
    return permission;
  }

  private static SodRule rule(Long id, Permission first, Permission second) {
    SodRule rule = new SodRule();
    rule.setId(id);
    rule.setPermissionA(first);
    rule.setPermissionB(second);
    rule.setDescription("rule " + id);
    return rule;
  }
}
