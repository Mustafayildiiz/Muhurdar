package com.muhurdar.web;

import com.muhurdar.model.Role;
import java.util.Locale;

/**
 * How a role is shown on the pages: icon and text, no badge (docs/05).
 *
 * @param slug lower case, hyphenated name used in {@code data-testid} values
 * @param messageKey key of the translated role name
 * @param icon icon name without the {@code md-icon-} prefix
 */
public record RoleView(String slug, String messageKey, String icon) {

  public static RoleView of(Role role) {
    // Locale.ROOT: the Turkish locale would turn "I" into a dotless "ı".
    String name = role.name().toLowerCase(Locale.ROOT);
    return new RoleView(name.replace('_', '-'), "role." + name, iconOf(role));
  }

  private static String iconOf(Role role) {
    return switch (role) {
      case EMPLOYEE -> "user";
      case MANAGER -> "users";
      case SYSTEM_OWNER -> "server";
      case SECURITY -> "shield";
      case AUDITOR -> "eye";
      case ADMIN -> "sliders";
    };
  }
}
