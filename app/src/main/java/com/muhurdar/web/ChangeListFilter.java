package com.muhurdar.web;

import com.muhurdar.dto.ChangeFilter;
import com.muhurdar.model.ChangeStatus;
import com.muhurdar.model.ChangeType;
import com.muhurdar.model.RiskLevel;
import java.nio.charset.StandardCharsets;
import java.time.LocalDate;
import java.util.LinkedHashMap;
import java.util.Map;
import org.springframework.format.annotation.DateTimeFormat;
import org.springframework.util.StringUtils;
import org.springframework.web.util.UriComponentsBuilder;
import org.springframework.web.util.UriUtils;

/** Filters of the record list as they appear in the address; every value may be missing. */
public record ChangeListFilter(
    ChangeStatus status,
    ChangeType type,
    RiskLevel riskLevel,
    @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate from,
    @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate to,
    String q) {

  public ChangeListFilter {
    q = StringUtils.hasText(q) ? q.strip() : null;
  }

  ChangeFilter toFilter() {
    return new ChangeFilter(status, type, riskLevel, from, to, q, false);
  }

  /** The values in use by the name of their parameter, in the order of the form. */
  private Map<String, Object> values() {
    Map<String, Object> values = new LinkedHashMap<>();
    values.put("q", q);
    values.put("status", status);
    values.put("type", type);
    values.put("riskLevel", riskLevel);
    values.put("from", from);
    values.put("to", to);
    values.values().removeIf(value -> value == null);
    return values;
  }

  boolean isSet() {
    return !values().isEmpty();
  }

  /** Address of the list with these filters, already encoded. */
  String listUrl() {
    return urlOf(values());
  }

  /** Address of the list without one of the filters, already encoded. */
  public String urlWithout(String parameter) {
    Map<String, Object> others = values();
    others.remove(parameter);
    return urlOf(others);
  }

  private static String urlOf(Map<String, Object> values) {
    UriComponentsBuilder url = UriComponentsBuilder.fromPath(ChangePageController.PATH);
    values.forEach(
        (name, value) ->
            url.queryParam(name, UriUtils.encode(value.toString(), StandardCharsets.UTF_8)));
    return url.build(true).toUriString();
  }
}
