package com.muhurdar.web;

import com.muhurdar.dto.AuditLogResponse;
import java.util.List;
import java.util.Map;

/**
 * A line of the audit log together with what its detail panel shows.
 *
 * @param action name of the event in the catalog (docs/13)
 * @param subject number of the record, or the type and id of any other entity
 * @param person name and user name, null when nobody is known
 * @param lines empty when the event has no values
 */
public record AuditDetail(
    AuditRow row, String action, String subject, String person, List<JsonDiffLine> lines) {

  static AuditDetail of(AuditLogResponse event, Map<Long, String> numbers) {
    AuditRow row = AuditRow.of(event, numbers);
    String entity =
        event.entityId() == null ? event.entityType() : event.entityType() + " " + event.entityId();
    return new AuditDetail(
        row,
        event.action().name(),
        row.displayNo() == null ? entity : row.displayNo(),
        event.actor() == null
            ? null
            : event.actor().fullName() + " (" + event.actor().username() + ")",
        JsonDiffLine.of(event.oldValue(), event.newValue()));
  }
}
