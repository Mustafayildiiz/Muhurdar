package com.muhurdar.dto;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;

/** Body of {@code POST /api/sod-rules} (docs/11-api-contract.md). */
public record SodRuleCreateRequest(
    @NotNull Long permissionAId,
    @NotNull Long permissionBId,
    @NotBlank @Size(max = DESCRIPTION_LENGTH) @Pattern(regexp = "\\P{Cntrl}*") String description) {

  public static final int DESCRIPTION_LENGTH = 500;
}
