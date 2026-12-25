package com.muhurdar.web;

import com.muhurdar.dto.AuditFilter;
import com.muhurdar.model.AuditAction;
import com.muhurdar.service.ChangeService;
import java.nio.charset.StandardCharsets;
import java.time.Instant;
import java.time.LocalDate;
import java.time.temporal.ChronoUnit;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.Objects;
import org.springframework.format.annotation.DateTimeFormat;
import org.springframework.util.StringUtils;
import org.springframework.web.util.UriComponentsBuilder;
import org.springframework.web.util.UriUtils;

/**
 * Filters of the audit log as they appear in the address; every value may be missing.
 *
 * @param record number of a record, such as "CHG-12"
 * @param user id of the actor
 */
public record AuditListFilter(
    String record,
    Long user,
    AuditAction action,
    @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate from,
    @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate to) {

  public AuditListFilter {
    record = StringUtils.hasText(record) ? record.strip() : null;
  }

  /** The search behind the page; both days belong to the period as a whole. */
  AuditFilter toFilter(Long changeId) {
    Instant start = from == null ? null : ChangeService.startOf("from", from, 0);
    // The database keeps microseconds, so this is the last moment of the day.
    Instant end =
        to == null ? null : ChangeService.startOf("to", to, 1).minus(1, ChronoUnit.MICROS);
    return new AuditFilter(null, null, changeId, user, action, start, end);
  }

  boolean isSet() {
    return !values().isEmpty();
  }

  /** Address of the log with these filters, already encoded. */
  String listUrl() {
    UriComponentsBuilder url = UriComponentsBuilder.fromPath(AuditPageController.PATH);
    values()
        .forEach(
            (name, value) ->
                url.queryParam(name, UriUtils.encode(value.toString(), StandardCharsets.UTF_8)));
    return url.build(true).toUriString();
  }

  private Map<String, Object> values() {
    Map<String, Object> values = new LinkedHashMap<>();
    values.put("record", record);
    values.put("user", user);
    values.put("action", action);
    values.put("from", from);
    values.put("to", to);
    values.values().removeIf(Objects::isNull);
    return values;
  }
}
