package com.muhurdar.dto;

import com.fasterxml.jackson.annotation.JsonIgnore;
import com.muhurdar.model.Role;
import java.time.OffsetDateTime;

/**
 * A step that waits for the decision of a user (docs/11-api-contract.md). The API leaves out what
 * only the pages need.
 *
 * @param asDelegateFor the approver the user stands in for; null for the user's own steps
 * @param version version of the record as listed, so that a decision from the list fails when the
 *     record has changed since
 * @param waitingSince when the step before this one was decided, or when the record was submitted
 * @param nextRole role of the step after this one; null for the last step
 */
public record PendingApproval(
    ChangeSummary change,
    ApprovalStepResponse step,
    UserRef asDelegateFor,
    @JsonIgnore Long version,
    @JsonIgnore OffsetDateTime waitingSince,
    @JsonIgnore Role nextRole) {}
