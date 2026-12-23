package com.muhurdar.dto;

import java.time.LocalDate;

/** The part of a record that only an access request or revocation has (docs/11-api-contract.md). */
public record AccessRequestResponse(
    UserRef targetUser,
    PermissionRef permission,
    LocalDate validUntil,
    String reason,
    Long userPermissionId) {}
