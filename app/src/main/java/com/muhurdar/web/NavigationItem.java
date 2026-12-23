package com.muhurdar.web;

import static com.muhurdar.model.Role.ADMIN;
import static com.muhurdar.model.Role.AUDITOR;
import static com.muhurdar.model.Role.EMPLOYEE;
import static com.muhurdar.model.Role.MANAGER;
import static com.muhurdar.model.Role.SECURITY;
import static com.muhurdar.model.Role.SYSTEM_OWNER;

import com.muhurdar.model.Role;
import java.util.Arrays;
import java.util.Collection;
import java.util.EnumSet;
import java.util.List;
import java.util.Set;

/**
 * Entries of the side menu in display order, with the roles that see them (docs/05). The menu only
 * hides links; access itself is enforced by the security configuration.
 */
public enum NavigationItem {
  DASHBOARD("dashboard", "/", "home", false, EnumSet.allOf(Role.class)),
  CHANGES(
      "changes",
      "/changes",
      "file-text",
      false,
      EnumSet.of(EMPLOYEE, MANAGER, SYSTEM_OWNER, SECURITY)),
  APPROVALS("approvals", "/approvals", "inbox", false, EnumSet.of(MANAGER, SYSTEM_OWNER, SECURITY)),
  DELEGATIONS(
      "delegations", "/delegations", "repeat", false, EnumSet.of(MANAGER, SYSTEM_OWNER, SECURITY)),
  NOTIFICATIONS("notifications", "/notifications", "bell", false, EnumSet.allOf(Role.class)),
  REPORTS("reports", "/reports", "bar-chart", false, EnumSet.of(SECURITY, AUDITOR)),
  AUDIT("audit", "/audit", "clipboard-list", false, EnumSet.of(SECURITY, AUDITOR)),
  USERS("users", "/admin/users", "users", true, EnumSet.of(ADMIN)),
  ROLES("roles", "/admin/roles", "sliders", true, EnumSet.of(ADMIN)),
  SYSTEMS("systems", "/admin/systems", "server", true, EnumSet.of(ADMIN)),
  SOD("sod", "/admin/sod-rules", "ban", true, EnumSet.of(ADMIN));

  private final String slug;
  private final String path;
  private final String icon;
  private final boolean administration;
  private final Set<Role> roles;

  NavigationItem(String slug, String path, String icon, boolean administration, Set<Role> roles) {
    this.slug = slug;
    this.path = path;
    this.icon = icon;
    this.administration = administration;
    this.roles = roles;
  }

  static List<NavigationItem> visibleTo(Collection<Role> userRoles, boolean administration) {
    return Arrays.stream(values())
        .filter(item -> item.administration == administration)
        .filter(item -> item.isVisibleTo(userRoles))
        .toList();
  }

  boolean isVisibleTo(Collection<Role> userRoles) {
    return userRoles.stream().anyMatch(roles::contains);
  }

  public String getSlug() {
    return slug;
  }

  public String getPath() {
    return path;
  }

  public String getIcon() {
    return icon;
  }

  public String getTestId() {
    return "nav-" + slug;
  }

  public String getMessageKey() {
    return "nav." + slug;
  }
}
