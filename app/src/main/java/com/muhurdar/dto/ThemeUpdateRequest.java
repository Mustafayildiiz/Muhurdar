package com.muhurdar.dto;

import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Pattern;

/**
 * Body of {@code PATCH /api/users/me/theme} (docs/11-api-contract.md). The theme is a string, so
 * that an unknown value is reported as a field error like any other invalid input.
 */
public record ThemeUpdateRequest(
    @NotNull @Pattern(regexp = ThemeUpdateRequest.ALLOWED_VALUES) String theme) {

  public static final String ALLOWED_VALUES = "LIGHT|DARK|SYSTEM";
}
