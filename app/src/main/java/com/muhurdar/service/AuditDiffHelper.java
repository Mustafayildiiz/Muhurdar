package com.muhurdar.service;

import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.Locale;
import java.util.Map;
import java.util.Objects;
import java.util.Set;

/**
 * Produces changed-only audit snapshots and strips password/secret fields so credentials or hashes
 * are never written to {@code audit_logs} (docs/13-audit-events.md).
 */
public final class AuditDiffHelper {

  public static final String PASSWORD_CHANGED_KEY = "passwordChanged";

  private AuditDiffHelper() {}

  public static AuditDiff diff(Map<String, ?> before, Map<String, ?> after) {
    Map<String, ?> safeBefore = before == null ? Map.of() : before;
    Map<String, ?> safeAfter = after == null ? Map.of() : after;
    Set<String> keys = new LinkedHashSet<>();
    keys.addAll(safeBefore.keySet());
    keys.addAll(safeAfter.keySet());

    Map<String, Object> oldOut = new LinkedHashMap<>();
    Map<String, Object> newOut = new LinkedHashMap<>();
    boolean passwordChanged = false;

    for (String key : keys) {
      Object beforeValue = safeBefore.get(key);
      Object afterValue = safeAfter.get(key);
      if (isSensitiveKey(key)) {
        if (!Objects.equals(beforeValue, afterValue)) {
          passwordChanged = true;
        }
        continue;
      }
      if (!Objects.equals(beforeValue, afterValue)) {
        oldOut.put(key, beforeValue);
        newOut.put(key, afterValue);
      }
    }

    if (passwordChanged) {
      newOut.put(PASSWORD_CHANGED_KEY, true);
    }

    return new AuditDiff(oldOut, newOut);
  }

  public static Map<String, Object> sanitize(Map<String, ?> values) {
    if (values == null) {
      return null;
    }
    Map<String, Object> sanitized = new LinkedHashMap<>();
    for (Map.Entry<String, ?> entry : values.entrySet()) {
      if (!isSensitiveKey(entry.getKey())) {
        sanitized.put(entry.getKey(), entry.getValue());
      }
    }
    return sanitized;
  }

  private static boolean isSensitiveKey(String key) {
    if (key == null) {
      return false;
    }
    String lower = key.toLowerCase(Locale.ROOT);
    if (lower.equals("passwordchanged")) {
      return false;
    }
    return lower.contains("password")
        || lower.contains("passhash")
        || lower.contains("secret")
        || lower.contains("credential");
  }
}
