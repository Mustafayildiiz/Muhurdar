package com.muhurdar.dto;

import com.muhurdar.model.ChangeStatus;
import com.muhurdar.model.ChangeType;
import com.muhurdar.model.RiskLevel;
import java.time.OffsetDateTime;

/** A record as shown in lists (docs/11-api-contract.md). */
public record ChangeSummary(
    Long id,
    String displayNo,
    ChangeType type,
    String title,
    ChangeStatus status,
    RiskLevel riskLevel,
    UserRef requester,
    OffsetDateTime createdAt,
    OffsetDateTime updatedAt) {}
