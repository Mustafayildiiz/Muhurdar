package com.muhurdar.dto;

import com.muhurdar.model.RiskLevel;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;

/**
 * An approver raises the risk of a record (docs/11-api-contract.md).
 *
 * @param version version of the record the approver has looked at
 */
public record RiskRaiseRequest(
    @NotNull Long version,
    @NotNull RiskLevel riskLevel,
    @Size(max = 1000) @Pattern(regexp = SystemChangeRequest.STORABLE) String comment) {}
