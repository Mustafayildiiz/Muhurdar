package com.muhurdar.service;

import com.muhurdar.core.clock.ClockConfig;
import com.muhurdar.model.Change;
import com.muhurdar.model.Outcome;
import java.time.Instant;
import java.time.format.DateTimeFormatter;
import java.util.List;
import java.util.Locale;
import java.util.stream.Collectors;
import java.util.stream.Stream;
import org.springframework.context.MessageSource;
import org.springframework.stereotype.Component;

/**
 * Writes records as a CSV file for spreadsheets: with a byte order mark, so that they read it as
 * UTF-8, and with semicolons, because the comma is the decimal sign in Turkish.
 */
@Component
public class ChangeCsvWriter {

  private static final String BYTE_ORDER_MARK = "\uFEFF";
  private static final String SEPARATOR = ";";
  private static final String LINE_END = "\r\n";
  private static final DateTimeFormatter TIME =
      DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm", Locale.ROOT)
          .withZone(ClockConfig.ISTANBUL_ZONE);

  private static final List<String> COLUMNS =
      List.of(
          "changes.column.number",
          "changes.type",
          "changes.column.title",
          "changes.status",
          "risk.label",
          "changes.requester",
          "changes.created",
          "changes.planned",
          "changes.result.outcome");

  private final MessageSource messageSource;

  public ChangeCsvWriter(MessageSource messageSource) {
    this.messageSource = messageSource;
  }

  String write(List<Change> changes, Locale locale) {
    Stream<String> header = Stream.of(line(COLUMNS.stream().map(key -> text(key, locale))));
    return Stream.concat(header, changes.stream().map(change -> row(change, locale)))
        .collect(Collectors.joining("", BYTE_ORDER_MARK, ""));
  }

  private String row(Change change, Locale locale) {
    return line(
        Stream.of(
            change.getType().displayNo(change.getId()),
            text("changes.type." + nameOf(change.getType()), locale),
            change.getTitle(),
            text("changes.status." + nameOf(change.getStatus()), locale),
            text("risk." + nameOf(change.getRiskLevel()), locale),
            change.getRequester().getFullName(),
            time(change.getCreatedAt()),
            time(change.getPlannedAt()),
            outcome(change.getOutcome(), locale)));
  }

  private static String line(Stream<String> cells) {
    return cells.map(ChangeCsvWriter::cell).collect(Collectors.joining(SEPARATOR, "", LINE_END));
  }

  /**
   * A cell that a spreadsheet would run as a formula gets an apostrophe, which makes it a text.
   * Quotes alone do not help: the spreadsheet removes them first.
   */
  static String cell(String value) {
    String safe = value.matches("(?s)[=+\\-@\t\r].*") ? "'" + value : value;
    return safe.matches("(?s).*[;\"\r\n].*") ? '"' + safe.replace("\"", "\"\"") + '"' : safe;
  }

  private String outcome(Outcome outcome, Locale locale) {
    if (outcome == null) {
      return "";
    }
    String name = outcome == Outcome.FAILED_ROLLED_BACK ? "failed" : nameOf(outcome);
    return text("changes.outcome." + name, locale);
  }

  private static String time(Instant time) {
    return time == null ? "" : TIME.format(time);
  }

  private String text(String key, Locale locale) {
    return messageSource.getMessage(key, null, locale);
  }

  /** Locale.ROOT: the Turkish locale would turn "I" into a dotless "ı". */
  private static String nameOf(Enum<?> value) {
    return value.name().toLowerCase(Locale.ROOT);
  }
}
