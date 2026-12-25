package com.muhurdar.web;

import com.muhurdar.dto.NotificationItem;
import com.muhurdar.dto.NotificationResponse;
import com.muhurdar.model.NotificationType;

/** A notification as the bell and the notification page show it. */
public record NotificationRow(NotificationResponse notification, String icon) {

  static NotificationRow of(NotificationItem item) {
    return new NotificationRow(item.notification(), iconOf(item.type()));
  }

  public boolean unread() {
    return notification.readAt() == null;
  }

  private static String iconOf(NotificationType type) {
    return switch (type) {
      case null -> "bell";
      case TURN, TURN_AS_DELEGATE -> "inbox";
      case APPROVED -> "check-circle";
      case REJECTED -> "x-circle";
      case CANCELLED -> "ban";
      case RETURNED_FOR_DURATION, PERMISSION_GRANT_FAILED -> "alert-triangle";
      case PERMISSION_GRANTED -> "key";
      case PERMISSION_REVOKED -> "lock";
      case STEP_REASSIGNED, LATER_STEP_REASSIGNED -> "user-check";
      case STEP_WITHOUT_APPROVER -> "alert-circle";
    };
  }
}
