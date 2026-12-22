package com.muhurdar.service;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.LinkedHashMap;
import java.util.Map;
import org.junit.jupiter.api.Test;

class AuditDiffHelperTest {

  @Test
  void diffIncludesOnlyChangedFields() {
    Map<String, Object> before =
        Map.of("title", "Old", "riskLevel", "LOW", "description", "Unchanged");
    Map<String, Object> after =
        Map.of("title", "New", "riskLevel", "HIGH", "description", "Unchanged");

    AuditDiff result = AuditDiffHelper.diff(before, after);

    assertEquals(Map.of("title", "Old", "riskLevel", "LOW"), result.oldValue());
    assertEquals(Map.of("title", "New", "riskLevel", "HIGH"), result.newValue());
  }

  @Test
  void diffNeverWritesPasswordOrHashAndEmitsPasswordChangedFlag() {
    Map<String, Object> before =
        Map.of("fullName", "Can", "passwordHash", "$2a$10$oldhash", "password", "OldPass1234");
    Map<String, Object> after =
        Map.of("fullName", "Can", "passwordHash", "$2a$10$newhash", "password", "NewPass1234");

    AuditDiff result = AuditDiffHelper.diff(before, after);

    assertTrue(result.oldValue().isEmpty());
    assertEquals(Map.of(AuditDiffHelper.PASSWORD_CHANGED_KEY, true), result.newValue());
    assertFalse(result.newValue().containsKey("passwordHash"));
    assertFalse(result.newValue().containsKey("password"));
  }

  @Test
  void sanitizeStripsSecretsAndPreservesPasswordChangedBoolean() {
    Map<String, Object> input = new LinkedHashMap<>();
    input.put("username", "emp1");
    input.put("password", "PlainSecret12");
    input.put("passwordHash", "$2a$10$hash");
    input.put("clientSecret", "top-secret");
    input.put("passwordChanged", true);

    Map<String, Object> sanitized = AuditDiffHelper.sanitize(input);

    assertEquals(Map.of("username", "emp1", "passwordChanged", true), sanitized);
    assertNull(AuditDiffHelper.sanitize(null));
  }
}
