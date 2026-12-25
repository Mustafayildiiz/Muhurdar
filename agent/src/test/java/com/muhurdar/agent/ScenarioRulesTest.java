package com.muhurdar.agent;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.muhurdar.agent.Scenario.Step;
import java.util.Collections;
import java.util.List;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

class ScenarioRulesTest {

  private static final Step STEP = step("emp1", "GET", "/api/changes");

  @ParameterizedTest
  @ValueSource(
      strings = {
        "/api/changes",
        "/api/changes?mine=true&size=5",
        "/api/changes/12/raise-risk",
        "/api/approvals/pending",
        "/api/access-requests",
        "/api/access-revocations",
        "/api/delegations",
        "/api/users/3/permissions"
      })
  void pathsOfTheListAreAllowed(String path) {
    assertTrue(ScenarioRules.isAllowed(path));
  }

  @ParameterizedTest
  @ValueSource(
      strings = {
        "/api/users",
        "/api/users/3",
        "/api/users/3/roles",
        "/api/users/3/permissions/4",
        "/api/audit",
        "/api/test/reset",
        "/api/changesets",
        "/api/access-requests/1",
        "/api/delegations/1",
        "/login",
        "/api/changes/../users",
        "/api/changes/%2e%2e/users",
        "/api/changes//1",
        "/api/changes;a=b",
        "/api/changes/1#x",
        "/api/changes/",
        "//example.com/api/changes",
        "http://example.com/api/changes",
        "@example.com/api/changes",
        "api/changes",
        ""
      })
  void everythingElseIsNot(String path) {
    assertFalse(ScenarioRules.isAllowed(path));
  }

  @Test
  void scenarioHasAtMostFifteenSteps() {
    assertEquals(List.of(), problems(Collections.nCopies(15, STEP)));
    assertEquals(
        List.of("A scenario has 1 to 15 steps, not 16"), problems(Collections.nCopies(16, STEP)));
    assertEquals(List.of("A scenario has 1 to 15 steps, not 0"), problems(List.of()));
  }

  @Test
  void stepWithAForbiddenPathIsNamed() {
    assertEquals(
        List.of("Step 2: The path is not allowed: /api/audit"),
        problems(List.of(STEP, step("emp1", "GET", "/api/audit"))));
  }

  @Test
  void onlyTestUsersAndKnownMethodsAreAccepted() {
    assertEquals(
        List.of("Step 1: Not a test user: root", "Step 1: Unknown method: TRACE"),
        problems(List.of(step("root", "TRACE", "/api/changes"))));
    assertEquals(3, problems(List.of(step(null, null, null))).size());
  }

  @Test
  void variablesUseEarlierAnswersOnly() {
    assertEquals(List.of(), problems(List.of(STEP, step("emp1", "GET", "/api/changes/${1.id}"))));
    assertEquals(
        List.of("Step 2: Only answers of earlier steps can be used: ${2.id}"),
        problems(List.of(STEP, step("emp1", "GET", "/api/changes/${2.id}"))));
  }

  @Test
  void nameAndRuleMustBeValid() {
    assertEquals(2, ScenarioRules.problems(new Scenario("../x", "R12", "", List.of(STEP))).size());
    assertEquals(2, ScenarioRules.problems(new Scenario(null, null, "", List.of(STEP))).size());
  }

  private static List<String> problems(List<Step> steps) {
    return ScenarioRules.problems(new Scenario("name", "R1", "", steps));
  }

  private static Step step(String actor, String method, String path) {
    return new Step(actor, method, path, null, null, null);
  }
}
