package com.muhurdar.dto;

import com.muhurdar.model.Role;
import jakarta.validation.constraints.NotEmpty;
import jakarta.validation.constraints.NotNull;
import java.util.Set;

/** Body of {@code POST /api/users/{id}/roles}: the complete list, not a change of it. */
public record UserRolesRequest(@NotEmpty Set<@NotNull Role> roles) {}
