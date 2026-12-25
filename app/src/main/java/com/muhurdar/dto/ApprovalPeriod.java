package com.muhurdar.dto;

import java.time.Instant;

/**
 * How long a completely approved record waited for its approvals.
 *
 * @param createdAt when the record was created
 * @param submittedAt when its present revision was submitted
 * @param approvedAt when the last approval was given
 */
public record ApprovalPeriod(Instant createdAt, Instant submittedAt, Instant approvedAt) {}
