package com.muhurdar.web;

import com.muhurdar.dto.AccessRequestRequest;
import com.muhurdar.dto.AccessRequestResponse;
import com.muhurdar.dto.ChangeDetail;
import com.muhurdar.model.RiskLevel;
import java.time.LocalDate;

/**
 * Input of the access request form.
 *
 * @param durationDays the days from today to the last day of the permission
 * @param version the version the edit is based on; null for a new record
 */
public record AccessRequestForm(
    Long targetUserId,
    Long permissionId,
    Integer durationDays,
    RiskLevel riskLevel,
    String reason,
    Long version) {

  public AccessRequestForm {
    reason = DecisionHandler.withPlainLines(reason);
  }

  static AccessRequestForm emptyFor(Long targetUserId) {
    return new AccessRequestForm(targetUserId, null, null, null, null, null);
  }

  /**
   * @param daysLeft the days that are left of the requested period; none of them when it is over
   */
  static AccessRequestForm of(ChangeDetail change, long daysLeft) {
    AccessRequestResponse request = change.accessRequest();
    return new AccessRequestForm(
        request.targetUser().id(),
        request.permission().id(),
        daysLeft < 1 ? null : Math.toIntExact(daysLeft),
        change.riskLevel(),
        request.reason(),
        change.version());
  }

  AccessRequestRequest toRequest(String title, LocalDate validUntil) {
    return new AccessRequestRequest(
        title, targetUserId, permissionId, validUntil, riskLevel, reason, version);
  }
}
