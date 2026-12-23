package com.muhurdar.dto;

import com.muhurdar.model.RiskLevel;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;

/** Body of {@code POST /api/systems/{id}/permissions} (docs/11-api-contract.md). */
public record PermissionCreateRequest(
    @NotBlank @Size(max = 100) @Pattern(regexp = CODE_PATTERN) String code,
    @NotNull RiskLevel riskLevel) {

  /** Upper case only, so that two permissions never differ in case alone. */
  public static final String CODE_PATTERN = "[A-Z0-9._-]*";
}
