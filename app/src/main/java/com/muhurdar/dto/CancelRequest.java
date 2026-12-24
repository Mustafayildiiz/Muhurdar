package com.muhurdar.dto;

import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;

/**
 * Body of {@code POST /api/changes/{id}/cancel} (docs/11-api-contract.md).
 *
 * @param reason kept in the audit log only
 */
public record CancelRequest(
    @NotNull Long version,
    @Size(max = 1000) @Pattern(regexp = SystemChangeRequest.STORABLE) String reason) {}
