package com.muhurdar.dto;

import jakarta.validation.constraints.NotNull;

/** Body of an action that needs only the version the user has seen (docs/11-api-contract.md). */
public record VersionRequest(@NotNull Long version) {}
