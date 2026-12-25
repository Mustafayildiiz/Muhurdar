package com.muhurdar.web;

import com.muhurdar.dto.UserProfileResponse;
import java.util.List;

/**
 * What the application shell (side menu and top bar) shows about the signed-in user.
 *
 * @param pendingApprovals number of records that wait for a decision of the user
 */
public record ShellView(
    String username,
    String fullName,
    String initials,
    List<RoleView> roles,
    List<NavigationItem> mainItems,
    List<NavigationItem> administrationItems,
    long pendingApprovals,
    NotificationBell bell) {

  static ShellView of(UserProfileResponse profile, long pendingApprovals, NotificationBell bell) {
    return new ShellView(
        profile.username(),
        profile.fullName(),
        initials(profile.fullName()),
        profile.roles().stream().map(RoleView::of).toList(),
        NavigationItem.visibleTo(profile.roles(), false),
        NavigationItem.visibleTo(profile.roles(), true),
        pendingApprovals,
        bell);
  }

  /** Whether the record list is open to the user, and with it the search of the top bar. */
  public boolean canListRecords() {
    return mainItems.contains(NavigationItem.CHANGES);
  }

  /** Whether the audit log is open to the user, and with it the audit tab of a record. */
  public boolean canReadAudit() {
    return mainItems.contains(NavigationItem.AUDIT);
  }

  private static String initials(String fullName) {
    String[] names = fullName.strip().split("\\s+");
    String first = firstLetter(names[0]);
    return names.length == 1 ? first : first + firstLetter(names[names.length - 1]);
  }

  private static String firstLetter(String name) {
    return name.isEmpty() ? "" : name.substring(0, name.offsetByCodePoints(0, 1));
  }
}
