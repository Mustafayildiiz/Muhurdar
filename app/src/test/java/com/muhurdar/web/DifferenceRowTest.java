package com.muhurdar.web;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.muhurdar.dto.RevisionDifference;
import com.muhurdar.service.ChangeRevisionService;
import com.muhurdar.web.DifferenceRow.Checklist;
import com.muhurdar.web.DifferenceRow.Kind;
import java.io.IOException;
import java.io.InputStreamReader;
import java.io.Reader;
import java.nio.charset.StandardCharsets;
import java.time.LocalDate;
import java.time.OffsetDateTime;
import java.util.List;
import java.util.Properties;
import org.junit.jupiter.api.Test;

class DifferenceRowTest {

  @Test
  void everyComparedFieldHasANameInTheMessages() throws IOException {
    Properties messages = new Properties();
    try (Reader reader =
        new InputStreamReader(
            getClass().getResourceAsStream("/messages_tr.properties"), StandardCharsets.UTF_8)) {
      messages.load(reader);
    }
    for (String field : ChangeRevisionService.FIELDS) {
      Object value =
          switch (field) {
            case "checklist" -> List.of("Yedek");
            case "plannedAt" -> "2026-12-24T23:00+03:00";
            case "validUntil" -> "2027-01-20";
            default -> "HIGH";
          };
      DifferenceRow row = DifferenceRow.of(new RevisionDifference(field, value, value));
      assertTrue(messages.containsKey(row.messageKey()), field);
      if (row.kind() == Kind.RISK) {
        assertTrue(messages.containsKey(row.before().toString()), field);
      }
    }
    assertThrows(
        IllegalArgumentException.class,
        () -> DifferenceRow.of(new RevisionDifference("targetSystemId", 1, 2)));
  }

  @Test
  void valuesAreReadFromTheStoredCopy() {
    DifferenceRow planned = row("plannedAt", null, "2026-12-24T23:00+03:00");
    assertEquals(Kind.DATE_TIME, planned.kind());
    assertNull(planned.before());
    assertEquals(OffsetDateTime.parse("2026-12-24T23:00:00+03:00"), planned.after());

    assertEquals(LocalDate.of(2027, 1, 20), row("validUntil", "2027-01-20", "2027-01-10").before());
    assertEquals("risk.high", row("riskLevel", "LOW", "HIGH").after());
    assertEquals("Eski", row("backoutPlan", "Eski", "Yeni").before());
  }

  @Test
  void checklistNamesWhatTheOtherSideDoesNotHave() {
    DifferenceRow replaced = row("checklist", List.of("A", "B"), List.of("A", "C", "D"));
    assertEquals(new Checklist(2, "B"), replaced.before());
    assertEquals(new Checklist(3, "C; D"), replaced.after());

    DifferenceRow added = row("checklist", List.of("A"), List.of("A", "B"));
    assertEquals(new Checklist(1, ""), added.before());

    DifferenceRow reordered = row("checklist", List.of("A", "B"), List.of("B", "A"));
    assertEquals(new Checklist(2, "A; B"), reordered.before());
    assertEquals(new Checklist(2, "B; A"), reordered.after());
  }

  private static DifferenceRow row(String field, Object before, Object after) {
    return DifferenceRow.of(new RevisionDifference(field, before, after));
  }
}
