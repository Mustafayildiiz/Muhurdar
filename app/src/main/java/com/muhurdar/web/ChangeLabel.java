package com.muhurdar.web;

import com.muhurdar.model.ChangeStatus;
import com.muhurdar.model.ChangeType;
import java.util.Locale;

/**
 * How the status or the type of a record is shown: icon and text, and a colour for the status
 * (docs/05).
 *
 * @param messageKey key of the translated name
 * @param icon icon name without the {@code md-icon-} prefix
 * @param style style class of the badge; empty for types, which are no badges
 */
public record ChangeLabel(String messageKey, String icon, String style) {

  public static ChangeLabel of(ChangeStatus status) {
    return switch (status) {
      case DRAFT -> statusLabel(status, "pencil", "draft");
      case PENDING_APPROVAL -> statusLabel(status, "clock", "pending");
      case APPROVED -> statusLabel(status, "check-circle", "approved");
      case IN_PROGRESS -> statusLabel(status, "play", "in-progress");
      case IMPLEMENTED -> statusLabel(status, "check-check", "implemented");
      case CLOSED -> statusLabel(status, "lock", "closed");
      case CANCELLED -> statusLabel(status, "ban", "cancelled");
    };
  }

  public static ChangeLabel of(ChangeType type) {
    String icon =
        switch (type) {
          case SYSTEM_CHANGE -> "server";
          case ACCESS_REQUEST -> "key";
          case ACCESS_REVOKE -> "lock";
        };
    return new ChangeLabel("changes.type." + nameOf(type), icon, "");
  }

  private static ChangeLabel statusLabel(ChangeStatus status, String icon, String style) {
    return new ChangeLabel("changes.status." + nameOf(status), icon, "badge-status-" + style);
  }

  /** Locale.ROOT: the Turkish locale would turn "I" into a dotless "ı". */
  private static String nameOf(Enum<?> value) {
    return value.name().toLowerCase(Locale.ROOT);
  }
}
