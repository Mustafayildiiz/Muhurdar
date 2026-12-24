package com.muhurdar.dto;

import com.muhurdar.model.RiskLevel;
import java.util.List;

/**
 * What an approver should know before raising the risk of a record.
 *
 * @param levels the levels above the present one
 * @param requestedDays for how many days from today a permission is requested; null for records
 *     that request none
 * @param returnsToDraft whether HIGH sends the record back to its requester, because the permission
 *     is requested for too long (R11)
 */
public record RiskRaiseOutlook(
    List<RiskLevel> levels, Long requestedDays, boolean returnsToDraft) {}
