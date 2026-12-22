package com.muhurdar.dto;

import com.muhurdar.model.User;

/** Lightweight user reference embedded in API responses (docs/11-api-contract.md). */
public record UserRef(Long id, String username, String fullName) {

  public static UserRef from(User user) {
    if (user == null) {
      return null;
    }
    return new UserRef(user.getId(), user.getUsername(), user.getFullName());
  }
}
