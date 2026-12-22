package com.muhurdar.core.exception;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.io.IOException;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.Properties;
import java.util.Set;
import java.util.TreeSet;
import org.junit.jupiter.api.Test;

class ErrorCodeMessagesTest {

  /** Expected catalog copied from docs/12-error-codes.md: code=HTTP status. */
  private static final String[] EXPECTED_CODES = {
    "VALIDATION_FAILED=400",
    "UNAUTHENTICATED=401",
    "ACCESS_DENIED=403",
    "NOT_FOUND=404",
    "CONCURRENT_MODIFICATION=409",
    "INVALID_STATE_TRANSITION=409",
    "TOO_MANY_REQUESTS=429",
    "INTERNAL_ERROR=500",
    "USER_INACTIVE=403",
    "ACCOUNT_LOCKED=423",
    "WEAK_PASSWORD=422",
    "USERNAME_TAKEN=409",
    "MANAGER_CYCLE=422",
    "ADMIN_SELF_APPROVER_ROLE=422",
    "DEMO_ACCOUNT_LOCKED=403",
    "SELF_APPROVAL_FORBIDDEN=403",
    "NOT_YOUR_TURN=409",
    "NOT_STEP_APPROVER=403",
    "APPROVALS_INCOMPLETE=409",
    "BACKOUT_PLAN_REQUIRED=422",
    "CHECKLIST_REQUIRED=422",
    "OUTCOME_REQUIRED=422",
    "SOD_CONFLICT=409",
    "DUPLICATE_APPROVER=409",
    "APPROVER_NOT_FOUND=422",
    "DELEGATION_EXPIRED=403",
    "PERMISSION_EXPIRED=403",
    "DURATION_LIMIT_EXCEEDED=422",
    "RISK_BELOW_FLOOR=422",
    "RISK_DOWNGRADE_FORBIDDEN=422",
    "PENDING_EDIT_FORBIDDEN=409",
    "CANCEL_FORBIDDEN=403",
    "REJECT_COMMENT_REQUIRED=422",
    "PLANNED_AT_IN_PAST=422",
    "TARGET_SYSTEM_NOT_FOUND=422",
    "PERMISSION_NOT_FOUND=422",
    "DELEGATION_INVALID_ROLE=422",
    "DELEGATION_TOO_LONG=422",
    "DELEGATION_SELF=422",
    "DELEGATION_OVERLAP=409",
    "REVOKE_FORBIDDEN=403",
    "PERMISSION_ALREADY_REVOKED=409"
  };

  @Test
  void catalogMatchesDocumentedCodesAndHttpStatuses() {
    Map<String, Integer> expected = new LinkedHashMap<>();
    for (String entry : EXPECTED_CODES) {
      String[] parts = entry.split("=");
      expected.put(parts[0], Integer.parseInt(parts[1]));
    }
    Map<String, Integer> actual = new LinkedHashMap<>();
    for (ErrorCode code : ErrorCode.values()) {
      actual.put(code.name(), code.getHttpStatus().value());
    }

    assertEquals(42, ErrorCode.values().length);
    assertEquals(expected, actual);
  }

  @Test
  void messageKeyIsLowerCaseCodeWithErrorPrefix() {
    assertEquals(
        "error.self_approval_forbidden", ErrorCode.SELF_APPROVAL_FORBIDDEN.getMessageKey());
  }

  @Test
  void everyErrorCodeHasTurkishAndEnglishMessage() throws IOException {
    Properties turkish = load("messages_tr.properties");
    Properties english = load("messages_en.properties");

    for (ErrorCode code : ErrorCode.values()) {
      String key = code.getMessageKey();
      assertFalse(turkish.getProperty(key, "").isBlank(), "Missing TR message: " + key);
      assertFalse(english.getProperty(key, "").isBlank(), "Missing EN message: " + key);
    }
  }

  @Test
  void messageFilesContainNoUnknownErrorKeys() throws IOException {
    Set<String> expectedKeys = new TreeSet<>();
    for (ErrorCode code : ErrorCode.values()) {
      expectedKeys.add(code.getMessageKey());
    }

    for (String file : new String[] {"messages_tr.properties", "messages_en.properties"}) {
      Set<String> actualKeys = new TreeSet<>();
      for (String key : load(file).stringPropertyNames()) {
        if (key.startsWith("error.")) {
          actualKeys.add(key);
        }
      }
      assertEquals(expectedKeys, actualKeys, "Unexpected error keys in " + file);
    }
  }

  @Test
  void turkishAndEnglishMessagesDiffer() throws IOException {
    Properties turkish = load("messages_tr.properties");
    Properties english = load("messages_en.properties");
    String key = ErrorCode.SELF_APPROVAL_FORBIDDEN.getMessageKey();

    assertTrue(!turkish.getProperty(key).equals(english.getProperty(key)));
  }

  private static Properties load(String file) throws IOException {
    try (InputStream stream = ErrorCodeMessagesTest.class.getResourceAsStream("/" + file)) {
      assertNotNull(stream, file + " must be on the classpath");
      Properties properties = new Properties();
      properties.load(new InputStreamReader(stream, StandardCharsets.UTF_8));
      return properties;
    }
  }
}
