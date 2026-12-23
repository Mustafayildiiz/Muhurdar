package com.muhurdar.web;

import com.muhurdar.dto.UserResponse;
import java.util.List;

/** One row of the user list. */
public record UserRow(
    Long id,
    String username,
    String fullName,
    String managerName,
    List<RoleView> roles,
    boolean active) {

  static UserRow of(UserResponse user) {
    return new UserRow(
        user.id(),
        user.username(),
        user.fullName(),
        user.manager() == null ? null : user.manager().fullName(),
        user.roles().stream().map(RoleView::of).toList(),
        user.active());
  }
}
