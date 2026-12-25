package com.muhurdar.dto;

import com.muhurdar.model.ChangeStatus;
import com.muhurdar.model.Outcome;
import java.util.Map;

/**
 * Numbers about the records created in a period (docs/11-api-contract.md).
 *
 * @param avgApprovalHours from the submission to the last approval; null without approved records
 * @param rejectionRate part of the decisions that are rejections, from 0 to 1; null without any
 * @param outcomeCounts number of records for every outcome
 * @param byStatus number of records for every status
 */
public record ReportSummary(
    Double avgApprovalHours,
    Double rejectionRate,
    Map<Outcome, Long> outcomeCounts,
    Map<ChangeStatus, Long> byStatus) {}
