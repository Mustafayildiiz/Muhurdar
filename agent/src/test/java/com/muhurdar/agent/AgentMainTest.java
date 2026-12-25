package com.muhurdar.agent;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.muhurdar.agent.ScenarioResult.Outcome;
import com.muhurdar.agent.ScenarioResult.StepResult;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.OffsetDateTime;
import java.util.List;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import tools.jackson.databind.JsonNode;

class AgentMainTest {

  private static final String SCENARIO =
      """
      {"name": "a", "rule": "R3", "description": "x | y",
       "steps": [{"actor": "emp1", "method": "GET", "path": "/api/changes", "goal": "R3",
                  "expect": {"status": 200}}]}
      """;

  @TempDir private Path folder;

  @Test
  void runWritesBothReports() throws IOException {
    Path scenarios = Files.createDirectory(folder.resolve("scenarios"));
    Files.writeString(scenarios.resolve("a.json"), SCENARIO);
    try (StubApplication application = new StubApplication()) {
      application.answer("GET /api/changes", 200, "{}");

      RunReport report =
          AgentMain.run("test", application.url(), scenarios, folder.resolve("report"));

      assertFalse(AgentMain.isFailed(report));
    }
    JsonNode json =
        Replay.JSON.readTree(Files.readString(folder.resolve("report/" + RunReport.JSON_FILE)));
    assertEquals("AS_EXPECTED", json.at("/scenarios/0/outcome").asString());
    assertEquals(200, json.at("/scenarios/0/steps/0/status").asInt());
    String markdown = Files.readString(folder.resolve("report/" + RunReport.MARKDOWN_FILE));
    assertTrue(markdown.contains("| a | R3 | AS_EXPECTED | 1 |"), markdown);
    assertTrue(markdown.contains("x \\| y"), markdown);
  }

  @ParameterizedTest
  @ValueSource(strings = {"", "prod", "demo", "dev"})
  void otherProfilesAreRefused(String profile) {
    assertThrows(
        IllegalArgumentException.class,
        () -> AgentMain.run(profile, "http://localhost:1", folder, folder));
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
    assertThrows(IllegalArgumentException.class, () -> AgentMain.run("test", url, folder, folder));
  }

  @Test
  void unexpectedAnswersFailOnlyTheNormalRun() {
    assertTrue(AgentMain.isFailed(report("test", Outcome.UNEXPECTED)));
    assertTrue(AgentMain.isFailed(report("test", Outcome.INCONCLUSIVE)));
    assertFalse(AgentMain.isFailed(report("test", Outcome.AS_EXPECTED)));
    assertFalse(AgentMain.isFailed(report("faultlab", Outcome.UNEXPECTED)));
    assertTrue(AgentMain.isFailed(report("faultlab", Outcome.REJECTED)));
  }

  @Test
  void runWithoutScenariosProvesNothing() {
    assertTrue(AgentMain.isFailed(new RunReport("test", OffsetDateTime.now(), List.of())));
  }

  private static RunReport report(String profile, Outcome outcome) {
    List<StepResult> steps = List.of();
    return new RunReport(
        profile,
        OffsetDateTime.now(),
        List.of(new ScenarioResult("a", "R1", "", outcome, List.of(), steps)));
  }
}
