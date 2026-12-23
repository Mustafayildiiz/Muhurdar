package com.muhurdar.dto;

import com.fasterxml.jackson.annotation.JsonProperty;
import com.muhurdar.model.Role;
import com.muhurdar.model.RoleEntity;
import com.muhurdar.model.Theme;
import com.muhurdar.model.User;
import java.util.List;

/** Response of {@code GET /api/users/me} (docs/11-api-contract.md). */
public record UserProfileResponse(
    Long id,
    String username,
    String fullName,
    List<Role> roles,
    String locale,
    Theme theme,
    @JsonProperty("isDemo") boolean isDemo) {

  public static UserProfileResponse from(User user) {
    return new UserProfileResponse(
        user.getId(),
        user.getUsername(),
        user.getFullName(),
        user.getRoles().stream().map(RoleEntity::getName).sorted().toList(),
        user.getLocale(),
        user.getTheme(),
        user.isDemo());
  }
}
