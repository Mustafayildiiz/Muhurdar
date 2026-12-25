package com.muhurdar.web;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.muhurdar.dto.AuditLogResponse;
import com.muhurdar.dto.UserRef;
import com.muhurdar.model.AuditAction;
import java.time.OffsetDateTime;
import java.util.Map;
import org.junit.jupiter.api.Test;

class AuditRowTest {

  private static final OffsetDateTime TIME = OffsetDateTime.parse("2026-12-24T10:00:00+03:00");
  private static final Map<Long, String> NUMBERS = Map.of(12L, "CHG-12", 13L, "RVK-13");

  @Test
  void recordComesFromTheEventOrItsNewValues() {
    assertEquals("CHG-12", row(event("CHANGE", 12L, null)).displayNo());
    // Numbers in JSON are read as Integer when they fit.
    assertEquals("CHG-12", row(event("APPROVAL_STEP", 5L, Map.of("changeId", 12))).displayNo());
    assertEquals(
        "RVK-13", row(event("USER_PERMISSION", 5L, Map.of("revokeChangeId", 13L))).displayNo());
  }

  @Test
  void eventWithoutARecordOrWithAnUnknownOneHasNoLink() {
    assertNull(row(event("USER", 12L, Map.of())).changeId());
    AuditRow unknown = row(event("CHANGE", 99L, null));
    assertNull(unknown.changeId());
    assertNull(unknown.displayNo());
  }

  @Test
  void onlyAJobIsTheSystem() {
    AuditRow job = row(event("CHANGE", 12L, Map.of("system", true)));
    AuditRow unknownPerson = row(event("USER", 1L, null));
    AuditRow person =
        AuditRow.of(
            new AuditLogResponse(
                1L,
                new UserRef(3L, "mgr1", "Burak Demir"),
                AuditAction.CHANGE_CLOSED,
                "CHANGE",
                12L,
                null,
                null,
                TIME),
            NUMBERS);

    assertTrue(job.system());
    assertNull(job.actor());
    assertFalse(unknownPerson.system());
    assertNull(unknownPerson.actor());
    assertEquals("Burak Demir", person.actor());
    assertEquals("audit.action.change_closed", person.messageKey());
  }

  private static AuditRow row(AuditLogResponse event) {
    return AuditRow.of(event, NUMBERS);
  }

  private static AuditLogResponse event(String type, Long id, Map<String, Object> newValue) {
    return new AuditLogResponse(
        1L, null, AuditAction.CHANGE_UPDATED, type, id, null, newValue, TIME);
  }
}
