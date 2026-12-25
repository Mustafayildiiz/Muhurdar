package com.muhurdar.model;

import java.util.Arrays;
import java.util.Optional;

/**
 * What a notification is about. Only the message key is stored, the text is made when it is shown;
 * its arguments must therefore mean the same in every language.
 */
public enum NotificationType {
  TURN("notification.turn"),
  TURN_AS_DELEGATE("notification.turn_as_delegate"),
  REJECTED("notification.rejected"),
  RETURNED_FOR_DURATION("notification.returned_for_duration"),
  APPROVED("notification.approved"),
  CANCELLED("notification.cancelled"),
  PERMISSION_GRANTED("notification.permission_granted"),
  PERMISSION_GRANT_FAILED("notification.permission_grant_failed"),
  PERMISSION_REVOKED("notification.permission_revoked"),
  STEP_REASSIGNED("notification.step_reassigned"),
  LATER_STEP_REASSIGNED("notification.later_step_reassigned"),
  STEP_WITHOUT_APPROVER("notification.step_without_approver");

  private final String messageKey;

  NotificationType(String messageKey) {
    this.messageKey = messageKey;
  }

  public String messageKey() {
    return messageKey;
  }

  public static Optional<NotificationType> ofMessageKey(String messageKey) {
    return Arrays.stream(values()).filter(type -> type.messageKey.equals(messageKey)).findFirst();
  }
}
