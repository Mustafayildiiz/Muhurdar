package com.muhurdar.web;

import com.muhurdar.dto.AuditLogResponse;
import com.muhurdar.model.AuditAction;
import com.muhurdar.model.ChangeStatus;
import com.muhurdar.model.ChangeType;
import com.muhurdar.model.Outcome;
import java.util.Locale;
import java.util.Map;

/**
 * A line of the audit tab of a record.
 *
 * @param step number of the approval step, null when the event is not about one
 * @param before message key, null when only the new value says something
 * @param after message key, null when the event has changed no state
 */
public record ChangeAuditRow(AuditRow row, Integer step, String before, String after) {

  static final String NOTHING = "common.none";
  static final String STEP_PENDING = "audit.step.pending";
  static final String STEP_APPROVED = "audit.step.approved";
  static final String STEP_REJECTED = "audit.step.rejected";
  static final String STEP_VOID = "audit.step.void";

  private record Transition(String before, String after) {}

  private static final Transition NONE = new Transition(null, null);

  static ChangeAuditRow of(AuditLogResponse event, ChangeType type) {
    Map<String, Object> values = AuditRow.newValueOf(event);
    Transition transition = transitionOf(event.action(), type, values);
    return new ChangeAuditRow(
        AuditRow.of(event, Map.of()),
        values.get("stepOrder") instanceof Number order ? order.intValue() : null,
        transition.before(),
        transition.after());
  }

  /** Only what the event itself tells; the log does not store the status before every event. */
  private static Transition transitionOf(
      AuditAction action, ChangeType type, Map<String, Object> values) {
    // A revocation is carried out at once: its record is closed from the start.
    boolean revocation = type == ChangeType.ACCESS_REVOKE;
    return switch (action) {
      case CHANGE_CREATED ->
          new Transition(NOTHING, keyOf(revocation ? ChangeStatus.CLOSED : ChangeStatus.DRAFT));
      case CHANGE_SUBMITTED -> between(ChangeStatus.DRAFT, ChangeStatus.PENDING_APPROVAL);
      case CHANGE_RETURNED_TO_DRAFT ->
          between(
              "EDITED_AFTER_APPROVAL".equals(values.get("reason"))
                  ? ChangeStatus.APPROVED
                  : ChangeStatus.PENDING_APPROVAL,
              ChangeStatus.DRAFT);
      case CHANGE_APPROVED -> between(ChangeStatus.PENDING_APPROVAL, ChangeStatus.APPROVED);
      case CHANGE_STARTED -> between(ChangeStatus.APPROVED, ChangeStatus.IN_PROGRESS);
      case CHANGE_CLOSED ->
          revocation ? NONE : between(ChangeStatus.IMPLEMENTED, ChangeStatus.CLOSED);
      case CHANGE_CANCELLED ->
          values.get("fromStatus") instanceof String from
              ? between(ChangeStatus.valueOf(from), ChangeStatus.CANCELLED)
              : NONE;
      case RESULT_RECORDED ->
          values.get("outcome") instanceof String outcome
              ? new Transition(null, ChangeLabel.of(Outcome.valueOf(outcome)).messageKey())
              : NONE;
      case RISK_RAISED ->
          values.get("from") instanceof String from && values.get("to") instanceof String to
              ? new Transition(riskKeyOf(from), riskKeyOf(to))
              : NONE;
      case STEP_APPROVED -> new Transition(STEP_PENDING, STEP_APPROVED);
      case STEP_REJECTED -> new Transition(STEP_PENDING, STEP_REJECTED);
      case STEP_ADDED -> new Transition(NOTHING, STEP_PENDING);
      case STEPS_VOIDED -> new Transition(STEP_PENDING, STEP_VOID);
      default -> NONE;
    };
  }

  private static Transition between(ChangeStatus before, ChangeStatus after) {
    return new Transition(keyOf(before), keyOf(after));
  }

  private static String keyOf(ChangeStatus status) {
    return ChangeLabel.of(status).messageKey();
  }

  private static String riskKeyOf(String level) {
    // Locale.ROOT: the Turkish locale would turn "I" into a dotless "ı".
    return "risk." + level.toLowerCase(Locale.ROOT);
  }
}
