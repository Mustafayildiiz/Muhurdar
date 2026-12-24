package com.muhurdar.dto;

import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;

/**
 * An approval or a rejection. That a rejection needs a comment is a business rule with a code of
 * its own, so it is not checked here.
 *
 * @param version version of the record the decision was made on
 */
public record DecisionRequest(
    @NotNull Long version,
    @Size(max = 1000) @Pattern(regexp = SystemChangeRequest.STORABLE) String comment) {}
