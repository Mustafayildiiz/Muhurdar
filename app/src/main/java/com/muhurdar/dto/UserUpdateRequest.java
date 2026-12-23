package com.muhurdar.dto;

import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;
import java.util.Optional;

/**
 * Body of {@code PATCH /api/users/{id}} (docs/11-api-contract.md): a missing field stays as it is.
 *
 * @param managerId null when the field is missing, empty when the manager is removed
 */
public record UserUpdateRequest(
    @Size(max = UserCreateRequest.FULL_NAME_LENGTH) @Pattern(regexp = "(?=.*\\S)\\P{Cntrl}*")
        String fullName,
    Optional<Long> managerId,
    Boolean active,
    String password) {}
