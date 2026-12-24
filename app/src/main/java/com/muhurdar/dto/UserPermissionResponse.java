package com.muhurdar.dto;

import java.time.OffsetDateTime;

/**
 * A permission a user has or had (docs/11-api-contract.md).
 *
 * @param grantedByChangeId null for a permission that no record granted
 * @param expiresSoon whether a permission that is still in force ends within a week
 */
public record UserPermissionResponse(
    Long id,
    PermissionRef permission,
    OffsetDateTime validUntil,
    Long grantedByChangeId,
    OffsetDateTime revokedAt,
    boolean expiresSoon) {}
