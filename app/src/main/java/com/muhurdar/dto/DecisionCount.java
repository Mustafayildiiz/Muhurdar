package com.muhurdar.dto;

import com.muhurdar.model.Decision;

/** Number of approval steps with a decision. */
public record DecisionCount(Decision decision, long steps) {}
