package com.muhurdar.web;

import com.muhurdar.core.clock.ClockConfig;
import com.muhurdar.dto.ChangeDetail;
import com.muhurdar.dto.SystemChangeRequest;
import com.muhurdar.dto.SystemChangeResponse;
import com.muhurdar.model.RiskLevel;
import java.time.LocalDateTime;
import java.util.List;
import java.util.stream.Stream;
import org.springframework.format.annotation.DateTimeFormat;
import org.springframework.util.StringUtils;

/**
 * Input of the system change form.
 *
 * @param checklist the ticked items
 * @param plannedAt local time in Istanbul
 * @param version the version the edit is based on; null for a new record
 */
public record SystemChangeForm(
    String title,
    String description,
    Long targetSystemId,
    String steps,
    String backoutPlan,
    List<String> checklist,
    @DateTimeFormat(iso = DateTimeFormat.ISO.DATE_TIME) LocalDateTime plannedAt,
    RiskLevel riskLevel,
    Long version) {

  public SystemChangeForm {
    checklist = checklist == null ? List.of() : checklist;
  }

  static SystemChangeForm empty() {
    return new SystemChangeForm(null, null, null, null, null, null, null, null, null);
  }

  static SystemChangeForm of(ChangeDetail change) {
    SystemChangeResponse system = change.systemChange();
    return new SystemChangeForm(
        change.title(),
        change.description(),
        system.targetSystem().id(),
        system.steps(),
        system.backoutPlan(),
        system.checklist(),
        change.plannedAt() == null
            ? null
            : change.plannedAt().atZoneSameInstant(ClockConfig.ISTANBUL_ZONE).toLocalDateTime(),
        change.riskLevel(),
        change.version());
  }

  /**
   * Takes the checklist as sent by the browser. Data binding would split a single item at its
   * commas.
   *
   * @param ticked values of the ticked items, or null
   * @param typed values of the text field for a new item, or null
   */
  SystemChangeForm withChecklist(List<String> ticked, List<String> typed) {
    List<String> items =
        Stream.of(ticked, typed)
            .filter(values -> values != null)
            .flatMap(List::stream)
            .filter(StringUtils::hasText)
            .map(String::strip)
            .distinct()
            .toList();
    return new SystemChangeForm(
        title,
        description,
        targetSystemId,
        steps,
        backoutPlan,
        items,
        plannedAt,
        riskLevel,
        version);
  }

  SystemChangeRequest toRequest() {
    return new SystemChangeRequest(
        title,
        description,
        targetSystemId,
        steps,
        backoutPlan,
        checklist,
        plannedAt == null ? null : plannedAt.atZone(ClockConfig.ISTANBUL_ZONE).toOffsetDateTime(),
        riskLevel,
        version);
  }
}
