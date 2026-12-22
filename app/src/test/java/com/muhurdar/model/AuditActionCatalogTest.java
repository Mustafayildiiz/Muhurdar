package com.muhurdar.model;

import static org.junit.jupiter.api.Assertions.assertEquals;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Arrays;
import java.util.LinkedHashSet;
import java.util.Set;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import java.util.stream.Collectors;
import org.junit.jupiter.api.Test;

class AuditActionCatalogTest {

  private static final Pattern TABLE_ACTION_PATTERN = Pattern.compile("^\\|.*`([A-Z0-9_]+)`.*\\|$");
  private static final Pattern ACTION_TOKEN_PATTERN = Pattern.compile("`([A-Z][A-Z0-9_]+)`");

  private static final Set<String> EXPECTED_ACTIONS =
      Set.of(
          "CHANGE_CREATED",
          "CHANGE_UPDATED",
          "CHANGE_SUBMITTED",
          "CHANGE_RETURNED_TO_DRAFT",
          "RISK_RAISED",
          "CHANGE_APPROVED",
          "CHANGE_STARTED",
          "RESULT_RECORDED",
          "CHANGE_CLOSED",
          "CHANGE_CANCELLED",
          "STEP_APPROVED",
          "STEP_REJECTED",
          "STEP_ADDED",
          "STEP_REASSIGNED",
          "STEPS_VOIDED",
          "PERMISSION_GRANTED",
          "PERMISSION_GRANT_FAILED",
          "PERMISSION_REVOKED",
          "PERMISSION_EXPIRED",
          "DELEGATION_CREATED",
          "DELEGATION_ENDED",
          "DELEGATION_EXPIRED",
          "USER_CREATED",
          "USER_UPDATED",
          "USER_DEACTIVATED",
          "USER_ACTIVATED",
          "ROLES_CHANGED",
          "SYSTEM_CREATED",
          "SYSTEM_UPDATED",
          "PERMISSION_DEFINED",
          "SOD_RULE_CREATED",
          "SOD_RULE_DELETED",
          "LOGIN_FAILED",
          "ACCOUNT_LOCKED");

  @Test
  void enumMatchesCatalogSet() {
    Set<String> actual =
        Arrays.stream(AuditAction.values()).map(Enum::name).collect(Collectors.toSet());

    assertEquals(34, AuditAction.values().length);
    assertEquals(EXPECTED_ACTIONS, actual);
  }

  @Test
  void enumMatchesAuditEventsDocWhenAvailable() throws IOException {
    Path docPath = findAuditEventsDoc();
    if (docPath == null) {
      return;
    }
    Set<String> docActions = new LinkedHashSet<>();
    for (String line : Files.readAllLines(docPath, StandardCharsets.UTF_8)) {
      if (!TABLE_ACTION_PATTERN.matcher(line).matches()) {
        continue;
      }
      String firstCell = line.split("\\|", -1)[1];
      Matcher matcher = ACTION_TOKEN_PATTERN.matcher(firstCell);
      while (matcher.find()) {
        docActions.add(matcher.group(1));
      }
    }

    Set<String> actual =
        Arrays.stream(AuditAction.values()).map(Enum::name).collect(Collectors.toSet());
    assertEquals(docActions, actual);
  }

  private static Path findAuditEventsDoc() {
    Path fromModule = Path.of("..", "docs", "13-audit-events.md");
    if (Files.exists(fromModule)) {
      return fromModule;
    }
    Path fromRoot = Path.of("docs", "13-audit-events.md");
    if (Files.exists(fromRoot)) {
      return fromRoot;
    }
    return null;
  }
}
