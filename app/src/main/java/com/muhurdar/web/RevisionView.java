package com.muhurdar.web;

import com.muhurdar.dto.ApprovalStepResponse;
import com.muhurdar.dto.ChangeDetail;
import com.muhurdar.dto.UserRef;
import com.muhurdar.model.ChangeStatus;
import com.muhurdar.model.Decision;
import java.time.OffsetDateTime;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;

/**
 * An entry of the revision history.
 *
 * @param messageKey tells what became of the revision
 * @param time when it was rejected, otherwise when it was submitted or a draft was last saved; null
 *     when that is unknown
 * @param person who rejected it, otherwise the requester
 * @param comment why it was rejected; null when it was not
 * @param comparable whether its submitted copy can be compared with the one of the next revision
 */
public record RevisionView(
    int number,
    boolean current,
    String messageKey,
    OffsetDateTime time,
    UserRef person,
    String comment,
    boolean comparable) {

  static final String CURRENT = "changes.revision.current";
  static final String DRAFT = "changes.revision.draft";
  static final String REJECTED = "changes.revision.rejected";
  static final String RISK_RAISED = "changes.revision.risk_raised";
  static final String EDITED = "changes.revision.edited";

  /**
   * All revisions of a record, the present one first.
   *
   * @param submitted when the revisions were submitted, by their number
   */
  static List<RevisionView> of(ChangeDetail change, Map<Integer, OffsetDateTime> submitted) {
    List<RevisionView> revisions = new ArrayList<>();
    boolean draft = change.status() == ChangeStatus.DRAFT;
    revisions.add(
        new RevisionView(
            change.revision(),
            true,
            draft ? DRAFT : CURRENT,
            draft ? change.updatedAt() : submitted.get(change.revision()),
            change.requester(),
            null,
            false));
    for (int number = change.revision() - 1; number > 0; number--) {
      boolean comparable = submitted.containsKey(number) && submitted.containsKey(number + 1);
      ApprovalStepResponse rejection = firstStep(change, number, Decision.REJECTED);
      if (rejection != null) {
        revisions.add(
            new RevisionView(
                number,
                false,
                REJECTED,
                rejection.decidedAt(),
                rejection.actedBy(),
                rejection.comment(),
                comparable));
        continue;
      }
      // Without a rejection only a raised risk makes a draft of a record that waits for approval.
      boolean voided = firstStep(change, number, Decision.VOID) != null;
      revisions.add(
          new RevisionView(
              number,
              false,
              voided ? RISK_RAISED : EDITED,
              submitted.get(number),
              change.requester(),
              null,
              comparable));
    }
    return revisions;
  }

  /** The first step of a revision with the decision; null when there is none. */
  static ApprovalStepResponse firstStep(ChangeDetail change, int revision, Decision decision) {
    return change.approvalSteps().stream()
        .filter(step -> step.revision() == revision)
        .filter(step -> step.decision() == decision)
        .findFirst()
        .orElse(null);
  }
}
