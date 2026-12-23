package com.muhurdar.dto;

import com.muhurdar.model.Role;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotEmpty;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;
import java.util.Set;

/**
 * Body of {@code POST /api/users} (docs/11-api-contract.md). The password rule is checked by the
 * service because it has its own error code.
 *
 * @param managerId null for the top of the hierarchy
 */
public record UserCreateRequest(
    @NotBlank @Size(max = 64) @Pattern(regexp = USERNAME_PATTERN) String username,
    @NotBlank @Size(max = FULL_NAME_LENGTH) @Pattern(regexp = "\\P{Cntrl}*") String fullName,
    @NotNull String password,
    Long managerId,
    @NotEmpty Set<@NotNull Role> roles,
    @NotNull @Pattern(regexp = LocaleUpdateRequest.ALLOWED_VALUES) String locale) {

  /** Lower case only, so that two accounts never differ in case alone. */
  public static final String USERNAME_PATTERN = "[a-z0-9._-]*";

  public static final int FULL_NAME_LENGTH = 120;
}
