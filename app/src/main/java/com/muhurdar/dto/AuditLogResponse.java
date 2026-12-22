package com.muhurdar.dto;

import com.muhurdar.model.AuditAction;
import java.time.OffsetDateTime;
import java.util.Map;

/** API response item for {@code GET /api/audit} (docs/11-api-contract.md). */
public record AuditLogResponse(
    Long id,
    UserRef actor,
    AuditAction action,
    String entityType,
    Long entityId,
    Map<String, Object> oldValue,
    Map<String, Object> newValue,
    OffsetDateTime createdAt) {}
