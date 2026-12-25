package com.muhurdar.dto;

import com.fasterxml.jackson.annotation.JsonInclude;
import com.muhurdar.model.ChangeStatus;
import com.muhurdar.model.Outcome;
import java.util.List;
import java.util.Map;

/**
 * What the start page shows a user (docs/modules/dashboard.md). A section that the roles of the
 * user do not have is null and left out of the answer; an empty one has no entries.
 *
 * @param pendingApprovals first records that wait for the decision of the user, own and delegated
 * @param proxies delegations in force that the user has received
 * @param openRecords first unfinished records of the user
 * @param expiringPermissions permissions of the user that end within a week
 * @param byStatus number of records the user may see, for every status
 * @param outcomeCounts results recorded in the last 90 days, for every outcome
 * @param recentAudit latest audit events
 */
@JsonInclude(JsonInclude.Include.NON_NULL)
public record DashboardResponse(
    PageResponse<PendingApproval> pendingApprovals,
    List<DelegationResponse> proxies,
    PageResponse<ChangeSummary> openRecords,
    List<UserPermissionResponse> expiringPermissions,
    Map<ChangeStatus, Long> byStatus,
    Map<Outcome, Long> outcomeCounts,
    List<AuditLogResponse> recentAudit) {}
