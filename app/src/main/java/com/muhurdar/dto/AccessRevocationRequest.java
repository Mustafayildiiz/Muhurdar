package com.muhurdar.dto;

import static com.muhurdar.dto.SystemChangeRequest.STORABLE;
import static com.muhurdar.dto.SystemChangeRequest.TEXT_LENGTH;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;

/** Body of {@code POST /api/access-revocations} (docs/11-api-contract.md). */
public record AccessRevocationRequest(
    @NotNull Long userPermissionId,
    @NotBlank @Size(max = TEXT_LENGTH) @Pattern(regexp = STORABLE) String reason) {}
