package com.muhurdar.dto;

import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Pattern;

/** Body of {@code PATCH /api/users/me/locale} (docs/11-api-contract.md). */
public record LocaleUpdateRequest(
    @NotNull @Pattern(regexp = LocaleUpdateRequest.ALLOWED_VALUES) String locale) {

  public static final String ALLOWED_VALUES = "tr|en";
}
