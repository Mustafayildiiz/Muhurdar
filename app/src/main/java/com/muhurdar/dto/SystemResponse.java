package com.muhurdar.dto;

import com.muhurdar.model.RiskLevel;
import com.muhurdar.model.TargetSystem;
import java.util.List;

/** Target system with its permissions (docs/11-api-contract.md). */
public record SystemResponse(
    Long id, String name, UserRef owner, RiskLevel riskLevel, List<PermissionRef> permissions) {

  public static SystemResponse of(TargetSystem system, List<PermissionRef> permissions) {
    return new SystemResponse(
        system.getId(),
        system.getName(),
        UserRef.from(system.getOwner()),
        system.getRiskLevel(),
        permissions);
  }
}
