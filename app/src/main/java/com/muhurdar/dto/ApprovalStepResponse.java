package com.muhurdar.dto;

import com.muhurdar.model.Decision;
import com.muhurdar.model.Role;
import java.time.OffsetDateTime;

/** One step of an approval chain (docs/11-api-contract.md, ApprovalStep). */
public record ApprovalStepResponse(
    Long id,
    int revision,
    int stepOrder,
    Role requiredRole,
    UserRef approver,
    UserRef actedBy,
    boolean actedAsDelegate,
    Decision decision,
    String comment,
    OffsetDateTime decidedAt,
    boolean addedByRiskRaise) {}
