package com.muhurdar.dto;

import com.muhurdar.model.RiskLevel;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;

/** Body of {@code POST /api/systems} (docs/11-api-contract.md). */
public record SystemCreateRequest(
    @NotBlank @Size(max = NAME_LENGTH) @Pattern(regexp = "\\P{Cntrl}*") String name,
    @NotNull Long ownerId,
    @NotNull RiskLevel riskLevel) {

  public static final int NAME_LENGTH = 120;
}
