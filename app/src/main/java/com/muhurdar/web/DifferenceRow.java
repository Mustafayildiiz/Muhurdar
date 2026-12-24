package com.muhurdar.web;

import com.muhurdar.dto.RevisionDifference;
import java.time.LocalDate;
import java.time.OffsetDateTime;
import java.util.List;
import java.util.Locale;

/**
 * A field that differs between two revisions, as the page shows it.
 *
 * @param messageKey name of the field
 * @param before null when the field was empty, like {@code after}
 */
public record DifferenceRow(
    String field, String messageKey, Kind kind, Object before, Object after) {

  /** How a value is written. */
  public enum Kind {
    TEXT,
    RISK,
    DATE,
    DATE_TIME,
    CHECKLIST
  }

  /**
   * One side of a changed checklist.
   *
   * @param count how many items it has
   * @param items the ones that the other side does not have; all when only their order differs
   */
  public record Checklist(int count, String items) {}

  static DifferenceRow of(RevisionDifference difference) {
    return switch (difference.field()) {
      case "title" -> text(difference, "changes.column.title");
      case "description" -> text(difference, "changes.description");
      case "targetSystem" -> text(difference, "changes.system");
      case "targetUser" -> text(difference, "changes.target_user");
      case "permission" -> text(difference, "changes.permission");
      case "plannedAt" ->
          new DifferenceRow(
              difference.field(),
              "changes.planned",
              Kind.DATE_TIME,
              dateTimeOf(difference.before()),
              dateTimeOf(difference.after()));
      case "validUntil" ->
          new DifferenceRow(
              difference.field(),
              "changes.valid_until",
              Kind.DATE,
              LocalDate.parse((String) difference.before()),
              LocalDate.parse((String) difference.after()));
      case "reason" -> text(difference, "changes.reason");
      case "steps" -> text(difference, "changes.steps");
      case "backoutPlan" -> text(difference, "changes.backout");
      case "checklist" -> checklist(difference);
      case "riskLevel" -> risk(difference, "changes.form.risk");
      case "riskFloor" -> risk(difference, "changes.risk_floor");
      default -> throw new IllegalArgumentException("Unknown field " + difference.field());
    };
  }

  private static DifferenceRow text(RevisionDifference difference, String messageKey) {
    return new DifferenceRow(
        difference.field(), messageKey, Kind.TEXT, difference.before(), difference.after());
  }

  private static DifferenceRow risk(RevisionDifference difference, String messageKey) {
    return new DifferenceRow(
        difference.field(),
        messageKey,
        Kind.RISK,
        riskKeyOf(difference.before()),
        riskKeyOf(difference.after()));
  }

  private static DifferenceRow checklist(RevisionDifference difference) {
    List<?> before = (List<?>) difference.before();
    List<?> after = (List<?>) difference.after();
    return new DifferenceRow(
        difference.field(),
        "changes.checklist",
        Kind.CHECKLIST,
        checklistOf(before, after),
        checklistOf(after, before));
  }

  private static Checklist checklistOf(List<?> items, List<?> others) {
    boolean reordered = items.size() == others.size() && items.containsAll(others);
    return new Checklist(
        items.size(),
        String.join(
            "; ",
            items.stream()
                .filter(item -> reordered || !others.contains(item))
                .map(String.class::cast)
                .toList()));
  }

  private static OffsetDateTime dateTimeOf(Object value) {
    return value == null ? null : OffsetDateTime.parse((String) value);
  }

  private static String riskKeyOf(Object value) {
    return "risk." + ((String) value).toLowerCase(Locale.ROOT);
  }
}
