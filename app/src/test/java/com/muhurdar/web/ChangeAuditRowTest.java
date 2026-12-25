package com.muhurdar.web;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;

import com.muhurdar.dto.AuditLogResponse;
import com.muhurdar.model.AuditAction;
import com.muhurdar.model.ChangeType;
import java.time.OffsetDateTime;
import java.util.Locale;
import java.util.Map;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.EnumSource;

class ChangeAuditRowTest {

  @ParameterizedTest
  @CsvSource({
    "CHANGE_CREATED, , , common.none, changes.status.draft",
    "CHANGE_SUBMITTED, , , changes.status.draft, changes.status.pending_approval",
    "CHANGE_RETURNED_TO_DRAFT, reason, REJECTED,"
        + " changes.status.pending_approval, changes.status.draft",
    "CHANGE_RETURNED_TO_DRAFT, reason, RISK_RAISED_DURATION,"
        + " changes.status.pending_approval, changes.status.draft",
    "CHANGE_RETURNED_TO_DRAFT, reason, EDITED_AFTER_APPROVAL,"
        + " changes.status.approved, changes.status.draft",
    "CHANGE_APPROVED, , , changes.status.pending_approval, changes.status.approved",
    "CHANGE_STARTED, , , changes.status.approved, changes.status.in_progress",
    "RESULT_RECORDED, outcome, FAILED_ROLLED_BACK, , changes.outcome.failed",
    "CHANGE_CLOSED, , , changes.status.implemented, changes.status.closed",
    "CHANGE_CANCELLED, fromStatus, APPROVED, changes.status.approved, changes.status.cancelled",
    "STEP_APPROVED, , , audit.step.pending, audit.step.approved",
    "STEP_REJECTED, , , audit.step.pending, audit.step.rejected",
    "STEP_ADDED, , , common.none, audit.step.pending",
    "STEPS_VOIDED, , , audit.step.pending, audit.step.void",
    "PERMISSION_GRANTED, , , , ",
    "CHANGE_UPDATED, , , , "
  })
  void showsTheStateBeforeAndAfter(
      AuditAction action, String key, String value, String before, String after) {
    ChangeAuditRow row =
        row(action, ChangeType.SYSTEM_CHANGE, key == null ? null : Map.of(key, value));

    assertEquals(before, row.before());
    assertEquals(after, row.after());
  }

  @Test
  void raisedRiskDoesNotDependOnTheTurkishLocale() {
    Locale previous = Locale.getDefault();
    Locale.setDefault(Locale.forLanguageTag("tr"));
    try {
      ChangeAuditRow row =
          row(
              AuditAction.RISK_RAISED,
              ChangeType.SYSTEM_CHANGE,
              Map.of("from", "MEDIUM", "to", "HIGH"));

      assertEquals("risk.medium", row.before());
      assertEquals("risk.high", row.after());
    } finally {
      Locale.setDefault(previous);
    }
  }

  @Test
  void revocationIsClosedFromTheStart() {
    ChangeAuditRow created = row(AuditAction.CHANGE_CREATED, ChangeType.ACCESS_REVOKE, null);
    ChangeAuditRow closed = row(AuditAction.CHANGE_CLOSED, ChangeType.ACCESS_REVOKE, null);

    assertEquals("changes.status.closed", created.after());
    assertNull(closed.after());
  }

  @ParameterizedTest
  @EnumSource(AuditAction.class)
  void missingValuesNeverBreakTheTab(AuditAction action) {
    assertNull(row(action, ChangeType.SYSTEM_CHANGE, null).step());
  }

  @Test
  void stepNumberComesFromTheEvent() {
    ChangeAuditRow row =
        row(AuditAction.STEP_APPROVED, ChangeType.SYSTEM_CHANGE, Map.of("stepOrder", 2));

    assertEquals(2, row.step());
  }

  private static ChangeAuditRow row(
      AuditAction action, ChangeType type, Map<String, Object> newValue) {
    return ChangeAuditRow.of(
        new AuditLogResponse(
            1L,
            null,
            action,
            "CHANGE",
            12L,
            null,
            newValue,
            OffsetDateTime.parse("2026-12-24T10:00:00+03:00")),
        type);
  }
}
