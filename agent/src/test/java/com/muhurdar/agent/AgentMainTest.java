package com.muhurdar.agent;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.muhurdar.agent.ScenarioResult.Outcome;
import com.muhurdar.agent.ScenarioResult.Source;
import com.muhurdar.agent.ScenarioResult.StepResult;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Clock;
import java.time.OffsetDateTime;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.ValueSource;
import tools.jackson.databind.JsonNode;

class AgentMainTest {

  private static final String SCENARIO =
      """
      {"name": "a", "rule": "R3", "description": "x | y",
       "steps": [{"actor": "emp1", "method": "GET", "path": "/api/changes", "goal": "R3",
                  "expect": {"status": 200}}]}
      """;

  private static final String NO_DATABASE = "jdbc:postgresql://localhost:1/none";

  @TempDir private Path folder;

  @Test
  void runWritesBothReports() throws IOException {
    Path scenarios = Files.createDirectory(folder.resolve("scenarios"));
    Files.writeString(scenarios.resolve("a.json"), SCENARIO);
    try (StubApplication application = new StubApplication()) {
      application.answer("GET /api/changes", 200, "{}");
      StubOracle oracle = new StubOracle();
      oracle.findings.add(
          List.of(new Violation("R3", "check", "change 1", Map.of("status", "APPROVED"))));

      RunReport report =
          new AgentRun(
                  new ApiClient(application.url(), "secret"),
                  oracle,
                  null,
                  Clock.systemDefaultZone())
              .run("test", scenarios, folder, folder.resolve("report"));

      assertTrue(AgentMain.isFailed(report));
    }
    JsonNode json =
        Replay.JSON.readTree(Files.readString(folder.resolve("report/" + RunReport.JSON_FILE)));
    assertEquals("AS_EXPECTED", json.at("/scenarios/0/outcome").asString());
    assertEquals(200, json.at("/scenarios/0/steps/0/status").asInt());
    String markdown = Files.readString(folder.resolve("report/" + RunReport.MARKDOWN_FILE));
    assertTrue(markdown.contains("| a | REPLAY | R3 | AS_EXPECTED | 1 | 1 |"), markdown);
    assertTrue(markdown.contains("x \\| y"), markdown);
    assertTrue(
        markdown.contains("**R3 violated** after step 1: check, change 1 {status=APPROVED}"),
        markdown);
  }

  @ParameterizedTest
  @ValueSource(strings = {"", "prod", "demo", "dev"})
  void otherProfilesAreRefused(String profile) {
    assertThrows(
        IllegalArgumentException.class,
        () -> AgentMain.run(profile, "http://localhost:1", NO_DATABASE, folder, folder, folder));
  }

  @ParameterizedTest
  @ValueSource(
      strings = {
        "https://muhurdar.onrender.com",
        "http://localhost.example.com",
        "http://localhost@example.com",
        "http://192.168.1.10:8080"
      })
  void otherComputersAreRefused(String url) {
    assertThrows(
        IllegalArgumentException.class,
        () -> AgentMain.run("test", url, NO_DATABASE, folder, folder, folder));
  }

  @Test
  void unexpectedAnswersFailTheNormalRun() {
    assertTrue(AgentMain.isFailed(report("test", Outcome.UNEXPECTED)));
    assertTrue(AgentMain.isFailed(report("test", Outcome.INCONCLUSIVE)));
    assertFalse(AgentMain.isFailed(report("test", Outcome.AS_EXPECTED)));
  }

  @ParameterizedTest
  @CsvSource({"0, true", "3, true", "4, false", "5, false"})
  void faultLabFailsWhenItFindsTooFewFaults(int found, boolean failed) {
    StepResult step = step(faults(found));

    assertEquals(failed, AgentMain.isFailed(report("faultlab", Outcome.UNEXPECTED, step)));
    assertTrue(AgentMain.isFailed(report("faultlab", Outcome.REJECTED, step)));
  }

  @Test
  void runWithoutScenariosProvesNothing() {
    assertTrue(AgentMain.isFailed(report("test")));
  }

  @Test
  void violationFailsTheNormalRun() {
    assertTrue(AgentMain.isFailed(report("test", Outcome.AS_EXPECTED, step(faults(1)))));
  }

  @Test
  void missingDatabaseStopsTheRun() {
    assertThrows(
        IllegalStateException.class,
        () -> AgentMain.run("test", "http://localhost:1", NO_DATABASE, folder, folder, folder));
  }

  private static List<Violation> faults(int number) {
    return Scorecard.FAULTS.stream()
        .limit(number)
        .map(fault -> new Violation(fault.rule(), fault.check(), "change 1", Map.of()))
        .toList();
  }

  private static StepResult step(List<Violation> violations) {
    return new StepResult(
        1, "emp1", "GET", "/", null, null, 200, null, null, List.of(), violations);
  }

  private static RunReport report(String profile, Outcome outcome, StepResult... steps) {
    return report(
        profile,
        new ScenarioResult(
            Source.REPLAY, "a", "R1", "", outcome, List.of(), List.of(steps), List.of()));
  }

  private static RunReport report(String profile, ScenarioResult... scenarios) {
    return new RunReport(
        profile,
        OffsetDateTime.now(),
        RunReport.Exploration.skipped("no key"),
        List.of(scenarios),
        List.of());
  }
}
