package com.muhurdar.dto;

import static com.muhurdar.dto.SystemChangeRequest.STORABLE;
import static com.muhurdar.dto.SystemChangeRequest.TEXT_LENGTH;
import static com.muhurdar.dto.SystemChangeRequest.TITLE_LENGTH;

import com.muhurdar.model.RiskLevel;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;
import java.time.LocalDate;

/**
 * Body of {@code POST /api/access-requests}, and of {@code PUT /api/changes} for an access request
 * (docs/11-api-contract.md).
 *
 * @param validUntil the last day of the permission
 * @param version the version the edit is based on; ignored for a new record
 */
public record AccessRequestRequest(
    @NotBlank @Size(max = TITLE_LENGTH) @Pattern(regexp = "\\P{Cntrl}*") String title,
    @NotNull Long targetUserId,
    @NotNull Long permissionId,
    @NotNull LocalDate validUntil,
    @NotNull RiskLevel riskLevel,
    @NotBlank @Size(max = TEXT_LENGTH) @Pattern(regexp = STORABLE) String reason,
    Long version) {}
