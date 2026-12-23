package com.muhurdar.dto;

import com.muhurdar.model.Role;
import jakarta.validation.constraints.NotNull;
import java.time.OffsetDateTime;

/** Body of {@code POST /api/delegations} (docs/11-api-contract.md). */
public record DelegationRequest(
    @NotNull Long toUserId,
    @NotNull Role role,
    @NotNull OffsetDateTime startsAt,
    @NotNull OffsetDateTime endsAt) {}
