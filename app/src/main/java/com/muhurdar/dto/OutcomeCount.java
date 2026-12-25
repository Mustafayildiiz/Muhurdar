package com.muhurdar.dto;

import com.muhurdar.model.Outcome;

/** Number of records with an outcome. */
public record OutcomeCount(Outcome outcome, long records) {}
