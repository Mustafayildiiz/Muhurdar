package com.muhurdar.web;

import com.muhurdar.dto.AuditLogResponse;
import com.muhurdar.model.AuditAction;
import com.muhurdar.service.AuditService;
import java.time.OffsetDateTime;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Objects;

/**
 * An audit event as shown in lists.
 *
 * @param actor name of the user; null for a job and for somebody unknown, e.g. a failed login
 * @param system whether a job has caused the event
 * @param messageKey key of the translated action
 * @param changeId record the event is about; null when there is none
 * @param displayNo number of that record
 */
public record AuditRow(
    Long id,
    OffsetDateTime time,
    String actor,
    boolean system,
    String messageKey,
    Long changeId,
    String displayNo) {

  /**
   * @param numbers numbers of the records by their id
   */
  static AuditRow of(AuditLogResponse event, Map<Long, String> numbers) {
    Long changeId = changeIdOf(event);
    String displayNo = changeId == null ? null : numbers.get(changeId);
    return new AuditRow(
        event.id(),
        event.createdAt(),
        event.actor() == null ? null : event.actor().fullName(),
        Boolean.TRUE.equals(newValueOf(event).get(AuditService.SYSTEM_FLAG_KEY)),
        messageKeyOf(event.action()),
        displayNo == null ? null : changeId,
        displayNo);
  }

  /** Ids of the records that the events are about. */
  static List<Long> changeIdsOf(List<AuditLogResponse> events) {
    return events.stream().map(AuditRow::changeIdOf).filter(Objects::nonNull).distinct().toList();
  }

  static String messageKeyOf(AuditAction action) {
    // Locale.ROOT: the Turkish locale would turn "I" into a dotless "ı".
    return "audit.action." + action.name().toLowerCase(Locale.ROOT);
  }

  /** The record an event is about: its own id, or the one that the new values name. */
  static Long changeIdOf(AuditLogResponse event) {
    if ("CHANGE".equals(event.entityType())) {
      return event.entityId();
    }
    return AuditService.CHANGE_KEYS.stream()
        .map(newValueOf(event)::get)
        .filter(Number.class::isInstance)
        .map(value -> ((Number) value).longValue())
        .findFirst()
        .orElse(null);
  }

  static Map<String, Object> newValueOf(AuditLogResponse event) {
    return event.newValue() == null ? Map.of() : event.newValue();
  }
}
