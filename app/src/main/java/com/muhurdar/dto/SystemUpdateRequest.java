package com.muhurdar.dto;

import com.muhurdar.model.RiskLevel;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;

/** Body of {@code PATCH /api/systems/{id}}; a missing field keeps its value. */
public record SystemUpdateRequest(
    @Size(max = SystemCreateRequest.NAME_LENGTH) @Pattern(regexp = "(?=.*\\S)\\P{Cntrl}*")
        String name,
    Long ownerId,
    RiskLevel riskLevel) {}
