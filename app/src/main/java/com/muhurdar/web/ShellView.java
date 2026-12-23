package com.muhurdar.web;

import com.muhurdar.dto.UserProfileResponse;
import java.util.List;

/** What the application shell (side menu and top bar) shows about the signed-in user. */
public record ShellView(
    String username,
    String fullName,
    String initials,
    List<RoleView> roles,
    List<NavigationItem> mainItems,
    List<NavigationItem> administrationItems) {

  static ShellView of(UserProfileResponse profile) {
    return new ShellView(
        profile.username(),
        profile.fullName(),
        initials(profile.fullName()),
        profile.roles().stream().map(RoleView::of).toList(),
        NavigationItem.visibleTo(profile.roles(), false),
        NavigationItem.visibleTo(profile.roles(), true));
  }

  /** Whether the record list is open to the user, and with it the search of the top bar. */
  public boolean canListRecords() {
    return mainItems.contains(NavigationItem.CHANGES);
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
