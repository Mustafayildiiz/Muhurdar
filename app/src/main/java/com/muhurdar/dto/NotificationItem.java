package com.muhurdar.dto;

import com.muhurdar.model.NotificationType;

/**
 * A notification together with what it is about, which the pages show as an icon.
 *
 * @param type null for a message that this version does not know
 */
public record NotificationItem(NotificationResponse notification, NotificationType type) {}
