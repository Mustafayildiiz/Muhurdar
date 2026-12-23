package com.muhurdar.web;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.muhurdar.model.ChangeStatus;
import com.muhurdar.model.ChangeType;
import com.muhurdar.model.RiskLevel;
import java.time.LocalDate;
import java.util.Locale;
import org.junit.jupiter.api.Test;

class ChangeListFilterTest {

  @Test
  void blankSearchIsNoFilter() {
    ChangeListFilter filter = new ChangeListFilter(null, null, null, null, null, "  ");

    assertFalse(filter.isSet());
    assertEquals("/changes", filter.listUrl());
  }

  @Test
  void addressContainsEveryFilterEncoded() {
    ChangeListFilter filter =
        new ChangeListFilter(
            ChangeStatus.DRAFT,
            ChangeType.ACCESS_REQUEST,
            RiskLevel.LOW,
            LocalDate.of(2026, 12, 1),
            LocalDate.of(2026, 12, 13),
            " a&b=ç ");

    assertTrue(filter.isSet());
    assertEquals(
        "/changes?q=a%26b%3D%C3%A7&status=DRAFT&type=ACCESS_REQUEST&riskLevel=LOW"
            + "&from=2026-12-01&to=2026-12-13",
        filter.listUrl());
    assertEquals(
        "/changes?status=DRAFT&type=ACCESS_REQUEST&riskLevel=LOW&from=2026-12-01&to=2026-12-13",
        filter.urlWithout("q"));
  }

  @Test
  void labelsDoNotDependOnTheTurkishLocale() {
    Locale previous = Locale.getDefault();
    Locale.setDefault(Locale.forLanguageTag("tr"));
    try {
      assertEquals(
          "changes.status.in_progress", ChangeLabel.of(ChangeStatus.IN_PROGRESS).messageKey());
      assertEquals("badge-status-in-progress", ChangeLabel.of(ChangeStatus.IN_PROGRESS).style());
      assertEquals(
          "changes.type.system_change", ChangeLabel.of(ChangeType.SYSTEM_CHANGE).messageKey());
    } finally {
      Locale.setDefault(previous);
    }
  }
}
