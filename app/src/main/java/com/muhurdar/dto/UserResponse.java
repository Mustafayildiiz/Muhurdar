package com.muhurdar.dto;

import com.fasterxml.jackson.annotation.JsonProperty;
import com.muhurdar.model.Role;
import com.muhurdar.model.RoleEntity;
import com.muhurdar.model.User;
import java.util.List;

/** One user of {@code GET /api/users} (docs/11-api-contract.md). */
public record UserResponse(
    Long id,
    String username,
    String fullName,
    UserRef manager,
    List<Role> roles,
    boolean active,
    @JsonProperty("isDemo") boolean isDemo) {

  public static UserResponse from(User user) {
    return new UserResponse(
        user.getId(),
        user.getUsername(),
        user.getFullName(),
        UserRef.from(user.getManager()),
        user.getRoles().stream().map(RoleEntity::getName).sorted().toList(),
        user.isActive(),
        user.isDemo());
  }
}
