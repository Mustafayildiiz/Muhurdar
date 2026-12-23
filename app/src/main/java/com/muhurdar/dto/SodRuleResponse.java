package com.muhurdar.dto;

import com.muhurdar.model.SodRule;

/** Pair of permissions that one user must not hold together (R8). */
public record SodRuleResponse(
    Long id, PermissionRef permissionA, PermissionRef permissionB, String description) {

  public static SodRuleResponse from(SodRule rule) {
    return new SodRuleResponse(
        rule.getId(),
        PermissionRef.from(rule.getPermissionA()),
        PermissionRef.from(rule.getPermissionB()),
        rule.getDescription());
  }
}
