package com.muhurdar.dto;

import com.muhurdar.model.AuditAction;
import java.time.Instant;

/**
 * What the audit log is searched for; every value may be missing.
 *
 * @param changeId a record: its own events, and those of its steps and permissions that name it
 * @param to inclusive
 */
public record AuditFilter(
    String entityType,
    Long entityId,
    Long changeId,
    Long actorId,
    AuditAction action,
    Instant from,
    Instant to) {

  public static AuditFilter none() {
    return new AuditFilter(null, null, null, null, null, null, null);
  }

  public static AuditFilter ofChange(Long changeId) {
    return new AuditFilter(null, null, changeId, null, null, null, null);
  }
}
