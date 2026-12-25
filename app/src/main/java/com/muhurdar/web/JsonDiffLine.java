package com.muhurdar.web;

import java.util.ArrayList;
import java.util.Iterator;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import tools.jackson.databind.json.JsonMapper;

/**
 * A line of the difference between the old and the new values of an audit event, as JSON.
 *
 * @param sign "−" for an old value, "+" for a new one, empty when both have it
 */
public record JsonDiffLine(Kind kind, String sign, String text) {

  /** Where the line comes from. */
  public enum Kind {
    SAME,
    OLD,
    NEW
  }

  private static final JsonMapper JSON = JsonMapper.builder().build();

  /** The whole object with braces; empty when the event has no values. */
  static List<JsonDiffLine> of(Map<String, Object> oldValue, Map<String, Object> newValue) {
    Map<String, Object> before = oldValue == null ? Map.of() : oldValue;
    Map<String, Object> after = newValue == null ? Map.of() : newValue;
    if (before.isEmpty() && after.isEmpty()) {
      return List.of();
    }
    Set<String> keys = new LinkedHashSet<>(before.keySet());
    keys.addAll(after.keySet());
    List<JsonDiffLine> lines = new ArrayList<>();
    lines.add(new JsonDiffLine(Kind.SAME, "", "{"));
    for (Iterator<String> names = keys.iterator(); names.hasNext(); ) {
      String key = names.next();
      String end = names.hasNext() ? "," : "";
      boolean same =
          before.containsKey(key)
              && after.containsKey(key)
              && Objects.equals(before.get(key), after.get(key));
      if (same) {
        lines.add(new JsonDiffLine(Kind.SAME, "", member(key, after.get(key), end)));
        continue;
      }
      if (before.containsKey(key)) {
        lines.add(new JsonDiffLine(Kind.OLD, "−", member(key, before.get(key), end)));
      }
      if (after.containsKey(key)) {
        lines.add(new JsonDiffLine(Kind.NEW, "+", member(key, after.get(key), end)));
      }
    }
    lines.add(new JsonDiffLine(Kind.SAME, "", "}"));
    return lines;
  }

  private static String member(String key, Object value, String end) {
    return "  " + JSON.writeValueAsString(key) + ": " + JSON.writeValueAsString(value) + end;
  }
}
