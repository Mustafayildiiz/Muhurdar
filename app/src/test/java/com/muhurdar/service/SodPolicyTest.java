package com.muhurdar.service;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import com.muhurdar.model.Permission;
import com.muhurdar.model.SodRule;
import com.muhurdar.model.User;
import com.muhurdar.model.UserPermission;
import com.muhurdar.repository.SodRuleRepository;
import com.muhurdar.repository.UserPermissionRepository;
import java.time.Instant;
import java.util.Arrays;
import java.util.List;
import java.util.Optional;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;

class SodPolicyTest {

  private static final Instant NOW = Instant.parse("2026-12-24T09:00:00Z");

  private final SodRuleRepository ruleRepository = mock(SodRuleRepository.class);
  private final UserPermissionRepository permissionRepository =
      mock(UserPermissionRepository.class);
  private final SodPolicy policy = new SodPolicy(ruleRepository, permissionRepository);

  private final User user = new User();
  private final Permission enter = permission(1L, "ERP.INVOICE_CREATE");
  private final Permission approve = permission(2L, "ERP.PAYMENT_APPROVE");
  private final Permission vendors = permission(3L, "ERP.VENDOR_MANAGE");
  private final Permission reports = permission(4L, "ERP.REPORT_VIEW");

  @BeforeEach
  void prepare() {
    user.setId(9L);
    SodRule first = rule(enter, approve);
    SodRule second = rule(vendors, approve);
    rules(enter, first);
    rules(approve, first, second);
    rules(vendors, second);
    rules(reports);
  }

  @Test
  @Tag("R8")
  void bothPermissionsOfARuleExcludeEachOther() {
    has(enter);
    assertEquals(Optional.of(enter), policy.conflictOf(user, approve, NOW));

    has(approve);
    assertEquals(Optional.of(approve), policy.conflictOf(user, enter, NOW));
  }

  @Test
  @Tag("R8")
  void otherPermissionsDoNotMatter() {
    has(enter);
    assertEquals(Optional.empty(), policy.conflictOf(user, reports, NOW), "no rule");
    assertEquals(Optional.empty(), policy.conflictOf(user, vendors, NOW), "rule with another");
    assertEquals(Optional.empty(), policy.conflictOf(user, enter, NOW), "the same permission");

    has();
    assertEquals(Optional.empty(), policy.conflictOf(user, approve, NOW));
  }

  @Test
  void firstOfSeveralConflictsIsNamed() {
    has(reports, vendors, enter);

    assertEquals(Optional.of(enter), policy.conflictOf(user, approve, NOW));
  }

  private void has(Permission... permissions) {
    List<UserPermission> held =
        Arrays.stream(permissions)
            .map(
                permission -> {
                  UserPermission userPermission = new UserPermission();
                  userPermission.setPermission(permission);
                  return userPermission;
                })
            .toList();
    when(permissionRepository.findByUserIdAndRevokedAtIsNullAndValidUntilAfter(9L, NOW))
        .thenReturn(held);
  }

  private void rules(Permission permission, SodRule... rules) {
    Long id = permission.getId();
    when(ruleRepository.findByPermissionAIdOrPermissionBId(id, id)).thenReturn(List.of(rules));
  }

  private static SodRule rule(Permission a, Permission b) {
    SodRule rule = new SodRule();
    rule.setPermissionA(a);
    rule.setPermissionB(b);
    return rule;
  }

  private static Permission permission(Long id, String code) {
    Permission permission = new Permission();
    permission.setId(id);
    permission.setCode(code);
    return permission;
  }
}
