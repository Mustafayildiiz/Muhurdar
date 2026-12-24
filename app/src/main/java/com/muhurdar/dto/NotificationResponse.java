package com.muhurdar.dto;

import java.time.OffsetDateTime;

/**
 * A notification of the current user.
 *
 * @param changeId the record it is about, which its receiver may no longer be allowed to see
 * @param readAt null while it is unread
 */
public record NotificationResponse(
    Long id,
    Long changeId,
    String displayNo,
    String message,
    OffsetDateTime createdAt,
    OffsetDateTime readAt) {}
