package com.muhurdar.web;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.muhurdar.core.exception.InvalidFieldException;
import com.muhurdar.dto.AuditFilter;
import com.muhurdar.model.AuditAction;
import java.time.Instant;
import java.time.LocalDate;
import org.junit.jupiter.api.Test;

class AuditListFilterTest {

  @Test
  void blankRecordIsNoFilter() {
    AuditListFilter filter = new AuditListFilter("  ", null, null, null, null);

    assertFalse(filter.isSet());
    assertEquals("/audit", filter.listUrl());
    assertNull(filter.toFilter(null).from());
    assertNull(filter.toFilter(null).to());
  }

  @Test
  void addressContainsEveryFilterEncoded() {
    AuditListFilter filter =
        new AuditListFilter(
            " a&b ",
            7L,
            AuditAction.RISK_RAISED,
            LocalDate.of(2026, 12, 1),
            LocalDate.of(2026, 12, 13));

    assertTrue(filter.isSet());
    assertEquals(
        "/audit?record=a%26b&user=7&action=RISK_RAISED&from=2026-12-01&to=2026-12-13",
        filter.listUrl());
  }

  @Test
  void bothDaysCountAsAWholeInIstanbul() {
    LocalDate day = LocalDate.of(2026, 12, 13);

    AuditFilter search = new AuditListFilter(null, null, null, day, day).toFilter(5L);

    assertEquals(5L, search.changeId());
    assertEquals(Instant.parse("2026-12-12T21:00:00Z"), search.from());
    assertEquals(Instant.parse("2026-12-13T20:59:59.999999Z"), search.to());
  }

  @Test
  void impossibleYearIsRefused() {
    AuditListFilter filter = new AuditListFilter(null, null, null, null, LocalDate.of(10000, 1, 1));

    assertThrows(InvalidFieldException.class, () -> filter.toFilter(null));
  }
}
