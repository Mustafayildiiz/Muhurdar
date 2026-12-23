package com.muhurdar.dto;

import com.muhurdar.model.Role;

/** Number of users holding a role, active or not. */
public record RoleUserCount(Role role, long users) {}
