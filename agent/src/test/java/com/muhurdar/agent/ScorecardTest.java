package com.muhurdar.agent;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.muhurdar.agent.RunReport.Exploration;
import com.muhurdar.agent.ScenarioResult.Outcome;
import com.muhurdar.agent.ScenarioResult.Source;
import com.muhurdar.agent.ScenarioResult.StepResult;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.OffsetDateTime;
import java.util.Arrays;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import tools.jackson.databind.JsonNode;

class ScorecardTest {

  private static final Exploration DONE = new Exploration(true, "1 new scenarios");

  @TempDir private Path folder;

  @Test
  void everyFaultHasACheckOfTheOracle() {
    for (Scorecard.Fault fault : Scorecard.FAULTS) {
      assertTrue(
          RuleCheck.ALL.stream()
              .anyMatch(
                  check -> check.name().equals(fault.check()) && check.rule().equals(fault.rule())),
          fault.check());
    }
  }

  @Test
  void attemptsCountTheScenariosUntilTheFirstFinding() throws IOException {
    Scorecard scorecard =
        Scorecard.of(
            report(
                DONE,
                scenario("a"),
                scenario("b", "decided-out-of-order"),
                scenario("c", "decided-out-of-order", "conflicting-permissions")));

    scorecard.write(folder);

    assertEquals(2, scorecard.found());
    JsonNode json =
        Replay.JSON.readTree(Files.readString(folder.resolve(Scorecard.JSON_FILE))).get("faults");
    assertEquals(5, json.size());
    assertFalse(json.get(0).get("found").asBoolean());
    assertTrue(json.get(0).get("attempts").isNull());
    assertEquals(2, json.get(1).get("attempts").asInt());
    assertEquals("b", json.get(1).get("scenario").asString());
    String markdown = Files.readString(folder.resolve(Scorecard.MARKDOWN_FILE));
    assertTrue(markdown.contains("**2 of 5 faults found, 4 required: FAILED**"), markdown);
    assertTrue(markdown.contains("| R2 | yes | 2 | b |"), markdown);
    assertTrue(markdown.contains("| R8 | yes | 3 | c |"), markdown);
    assertTrue(markdown.contains("| R1 | NO |  |  |"), markdown);
    assertFalse(markdown.contains("only the recorded"), markdown);
  }

  @Test
  void anotherViolationOfTheSameRuleIsNotTheFault() {
    assertEquals(0, Scorecard.of(report(DONE, scenario("a", "draft-keeps-its-approvals"))).found());
  }

  @Test
  void skippedExplorationIsMentioned() {
    String markdown = Scorecard.of(report(Exploration.skipped("no key"))).toMarkdown();

    assertTrue(markdown.contains("only the recorded ones ran"), markdown);
  }

  private static ScenarioResult scenario(String name, String... checks) {
    List<Violation> violations =
        Arrays.stream(checks)
            .map(check -> new Violation("R0", check, "change 1", Map.of()))
            .toList();
    StepResult step =
        new StepResult(1, "emp1", "GET", "/", null, null, 200, null, null, List.of(), violations);
    return new ScenarioResult(
        Source.REPLAY, name, "R1", "", Outcome.AS_EXPECTED, List.of(), List.of(step), List.of());
  }

  private static RunReport report(Exploration exploration, ScenarioResult... scenarios) {
    return new RunReport(
        "faultlab", OffsetDateTime.now(), exploration, List.of(scenarios), List.of());
  }
}
