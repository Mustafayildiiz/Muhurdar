package com.muhurdar.dto;

import com.muhurdar.model.ChangeStatus;
import com.muhurdar.model.ChangeType;
import com.muhurdar.model.Outcome;
import com.muhurdar.model.RiskLevel;
import java.time.OffsetDateTime;
import java.util.List;

/**
 * A complete record (docs/11-api-contract.md).
 *
 * @param plannedAtPassed an approved record was not started by its planned date
 * @param systemChange null unless the record is a system change
 * @param accessRequest null unless the record requests or revokes a permission
 * @param approvalSteps steps of all revisions, oldest first
 * @param allowedActions what the calling user may do now
 */
public record ChangeDetail(
    Long id,
    String displayNo,
    ChangeType type,
    String title,
    ChangeStatus status,
    RiskLevel riskLevel,
    UserRef requester,
    OffsetDateTime createdAt,
    OffsetDateTime updatedAt,
    String description,
    RiskLevel riskFloor,
    int revision,
    OffsetDateTime plannedAt,
    Outcome outcome,
    String resultNote,
    OffsetDateTime cancelledAt,
    Long version,
    boolean plannedAtPassed,
    SystemChangeResponse systemChange,
    AccessRequestResponse accessRequest,
    List<ApprovalStepResponse> approvalSteps,
    List<ChangeAction> allowedActions,
    List<String> planWarnings) {}
