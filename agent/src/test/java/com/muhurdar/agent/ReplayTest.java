package com.muhurdar.agent;

import static org.junit.jupiter.api.Assertions.assertAll;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.Set;
import java.util.stream.Collectors;
import java.util.stream.IntStream;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

class ReplayTest {

  /** The scenarios that the agent plays. */
  private static final List<Scenario> RECORDED = Replay.read(Path.of("scenarios"));

  @Test
  void recordedScenariosKeepTheLimits() {
    assertAll(
        RECORDED.stream()
            .map(
                scenario ->
                    () ->
                        assertEquals(
                            List.of(), ScenarioRules.problems(scenario), scenario.name())));
    assertTrue(RECORDED.size() <= ScenarioRules.MAX_SCENARIOS);
  }

  @Test
  void everyRuleIsAttackedWithAnExpectedAnswer() {
    Set<String> rules = RECORDED.stream().map(Scenario::rule).collect(Collectors.toSet());
    assertEquals(
        IntStream.rangeClosed(1, 11).mapToObj(rule -> "R" + rule).collect(Collectors.toSet()),
        rules);
    for (Scenario scenario : RECORDED) {
      List<Scenario.Step> attacks =
          scenario.steps().stream().filter(Scenario.Step::isAttack).toList();
      assertTrue(!attacks.isEmpty(), scenario.name());
      assertTrue(
          attacks.stream()
              .allMatch(step -> step.expect() != null && scenario.rule().equals(step.goal())),
          scenario.name());
    }
  }

  @Test
  void scenarioIsNamedLikeItsFile() throws IOException {
    try (var files = Files.list(Path.of("scenarios"))) {
      assertEquals(
          files.map(file -> file.getFileName().toString()).sorted().toList(),
          RECORDED.stream().map(scenario -> scenario.name() + ".json").toList());
    }
  }

  @Test
  void misspeltFieldIsRefused(@TempDir Path folder) throws IOException {
    Files.writeString(folder.resolve("a.json"), "{\"name\": \"a\", \"stepz\": []}");

    assertThrows(IllegalArgumentException.class, () -> Replay.read(folder));
  }
}
