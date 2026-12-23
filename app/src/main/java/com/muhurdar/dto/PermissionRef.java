package com.muhurdar.dto;

import com.muhurdar.model.Permission;
import com.muhurdar.model.RiskLevel;

/** Short form of a permission as used in other responses (docs/11-api-contract.md). */
public record PermissionRef(Long id, String code, RiskLevel riskLevel) {

  public static PermissionRef from(Permission permission) {
    return new PermissionRef(permission.getId(), permission.getCode(), permission.getRiskLevel());
  }
}
