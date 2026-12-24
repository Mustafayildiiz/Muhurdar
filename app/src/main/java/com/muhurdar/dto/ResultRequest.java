package com.muhurdar.dto;

import com.muhurdar.model.Outcome;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;

/**
 * Body of {@code POST /api/changes/{id}/result} (docs/11-api-contract.md). That the outcome and the
 * note are mandatory is a business rule with a code of its own (R6), so it is not checked here.
 */
public record ResultRequest(
    @NotNull Long version,
    Outcome outcome,
    @Size(max = SystemChangeRequest.TEXT_LENGTH) @Pattern(regexp = SystemChangeRequest.STORABLE)
        String resultNote) {}
