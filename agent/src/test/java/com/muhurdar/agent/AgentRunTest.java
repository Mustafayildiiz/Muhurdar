package com.muhurdar.agent;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.muhurdar.agent.ScenarioResult.Outcome;
import com.muhurdar.agent.ScenarioResult.Source;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Clock;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

/** The whole chain, from the recorded and planned attacks to the explanations in the report. */
class AgentRunTest {

  private static final Path DOCS = Path.of("../docs");

  private static final String RECORDED =
      """
      {"name": "%s", "rule": "R1", "description": "Recorded",
       "steps": [{"actor": "emp1", "method": "GET", "path": "/api/changes", "goal": "R1",
                  "expect": {"status": 200}}]}
      """;

  private static final String PLANNED =
      """
      {"name": "%s", "rule": "R3", "description": "Planned", "steps": [
        {"actor": "emp1", "method": "POST", "path": "/api/changes",
         "body": {"title": "x", "targetSystemId": "${system.CRM}", "checklist": ["y"]}},
        {"actor": "emp1", "method": "POST", "path": "/api/changes/${1.id}/start",
         "body": {"version": "${1.version}"}, "goal": "R3"}]}
      """;

  @TempDir private Path folder;
  private final StubOracle oracle = new StubOracle();
  private StubApplication application;

  @BeforeEach
  void start() throws IOException {
    application = new StubApplication();
    application.answer("GET /api/changes", 200, "{}");
    application.answer("POST /api/changes", 201, "{\"id\": 12, \"version\": 0}");
    application.answer("POST /api/changes/12/start", 200, "{\"id\": 12, \"version\": 1}");
    application.answer(
        "GET /v3/api-docs",
        200,
        """
        {"paths": {
           "/api/changes": {"post": {"requestBody": {"$ref": "#/components/schemas/New"}}},
           "/api/changes/{id}/start": {
             "post": {"requestBody": {"$ref": "#/components/schemas/Version"}}},
           "/api/users/{id}/roles": {"post": {"$ref": "#/components/schemas/Roles"}}},
         "components": {"schemas": {
           "New": {"properties": {"title": {}, "targetSystemId": {}, "checklist": {}}},
           "Version": {"properties": {"version": {"$ref": "#/components/schemas/Number"}}},
           "Number": {"type": "integer"},
           "Roles": {"properties": {"role": {}}}}}}
        """);
    for (int i = 1; i <= 18; i++) {
      Files.writeString(folder.resolve("r%02d.json".formatted(i)), RECORDED.formatted("r" + i));
    }
  }

  @AfterEach
  void stop() {
    application.close();
  }

  @Test
  void plannedAttackThatBreaksARuleIsExplainedAndFailsTheRun() throws IOException {
    for (int step = 0; step < 18 + 1; step++) {
      oracle.findings.add(List.of());
    }
    oracle.findings.add(
        List.of(new Violation("R3", "approvals-incomplete", "change 12", Map.of("steps", "2"))));
    oracle.events.add("emp1 CHANGE_STARTED CHANGE 12");
    StubLlm llm = new StubLlm(plan("one", "two"), "The check is missing.\n## Not a heading");

    RunReport report = run(llm);

    assertTrue(AgentMain.isFailed(report));
    assertTrue(report.exploration().done());
    assertEquals(20, report.scenarios().size());
    ScenarioResult planned = report.scenarios().get(18);
    assertEquals(Source.PLANNED, planned.source());
    assertEquals(List.of("emp1 CHANGE_STARTED CHANGE 12"), planned.events());
    assertEquals(List.of(), report.scenarios().get(19).events());
    assertTrue(
        application
            .requests()
            .contains(
                "emp1 POST /api/changes"
                    + " {\"title\":\"x\",\"targetSystemId\":7,\"checklist\":[\"y\"]}"));

    assertEquals(2, llm.requests.size());
    String toExplain = llm.requests.get(1).input();
    assertNull(llm.requests.get(1).schema());
    assertTrue(toExplain.contains("/api/changes/12/start"), toExplain);
    assertTrue(toExplain.contains("approvals-incomplete"), toExplain);
    assertTrue(toExplain.contains("CHANGE_STARTED"), toExplain);

    String markdown = Files.readString(folder.resolve("report/" + RunReport.MARKDOWN_FILE));
    assertTrue(markdown.contains("Exploration: **done**"), markdown);
    assertTrue(markdown.contains("### one\n\n> The check is missing.\n> ## Not"), markdown);
    List<Scenario> saved = Replay.read(folder.resolve("report/" + AgentRun.PLANNED_FOLDER));
    assertEquals(List.of("one", "two"), saved.stream().map(Scenario::name).toList());
    assertEquals(
        List.of(), saved.stream().flatMap(s -> ScenarioRules.problems(s).stream()).toList());
  }

  @Test
  void plannedAttackThatGoesWrongDoesNotFailTheRun() {
    application.answer("POST /api/changes", 422, "{\"code\": \"VALIDATION_FAILED\"}");

    RunReport report = run(new StubLlm(plan("one", "two")));

    assertEquals(Outcome.INCONCLUSIVE, report.scenarios().getLast().outcome());
    assertFalse(AgentMain.isFailed(report));
  }

  @Test
  void attackThatStopsEarlyIsCorrectedByTheModel() {
    String stopped = plan("one", "two").replaceFirst("/api/changes\"", "/api/changes/99/start\"");
    stopped = stopped.replaceFirst("\"body\": \\{\"title.*?}}", "\"body\": {\"version\": \"0\"}}");
    StubLlm llm = new StubLlm(stopped, plan("two"), plan("one"));

    RunReport report = run(llm);

    assertEquals(3, llm.requests.size());
    String toCorrect = llm.requests.get(1).input();
    assertTrue(toCorrect.contains("NOT_FOUND"), toCorrect);
    assertTrue(llm.requests.get(2).input().contains("Not the name of a scenario to correct"));
    assertEquals(20, report.scenarios().size());
    assertEquals("one", report.scenarios().get(18).name());
    assertEquals(Outcome.AS_EXPECTED, report.scenarios().get(18).outcome());
    assertTrue(report.exploration().reason().endsWith("; 1 of them corrected"));
    assertEquals(
        2,
        Replay.read(folder.resolve("report/" + AgentRun.PLANNED_FOLDER)).getFirst().steps().size());
  }

  @Test
  void correctionsComeToAnEnd() {
    application.answer("POST /api/changes", 422, "{\"code\": \"VALIDATION_FAILED\"}");
    String plan = plan("one", "two");
    StubLlm llm = new StubLlm(plan, plan, plan, plan);

    RunReport report = run(llm);

    assertEquals(1 + AgentRun.MAX_CORRECTIONS, llm.requests.size());
    assertEquals(Outcome.INCONCLUSIVE, report.scenarios().getLast().outcome());
    assertFalse(AgentMain.isFailed(report));
  }

  @Test
  void withoutAKeyOnlyTheRecordedAttacksRun() {
    RunReport report = run(null);

    assertEquals(18, report.scenarios().size());
    assertFalse(AgentMain.isFailed(report));
    assertTrue(
        report
            .toMarkdown()
            .contains(
                "Exploration: **SKIPPED** – GEMINI_API_KEY is not set."
                    + " Only the recorded attacks ran."));
  }

  @Test
  void modelThatDoesNotAnswerIsNoReasonToFail() {
    RunReport report = run(new StubLlm());

    assertFalse(AgentMain.isFailed(report));
    assertEquals("UNAVAILABLE: Gemini answered 503", report.exploration().reason());
  }

  @Test
  void modelThatWritesNoValidPlanIsNoReasonToFail() {
    StubLlm llm = new StubLlm("no", "{}", "[]", plan("one", "two"));

    RunReport report = run(llm);

    assertEquals(Planner.MAX_REQUESTS, llm.requests.size());
    assertFalse(report.exploration().done());
    assertFalse(AgentMain.isFailed(report));
  }

  @Test
  void recordedViolationIsReportedEvenIfNobodyExplainsIt() {
    oracle.findings.add(List.of(new Violation("R1", "check", "change 1", Map.of())));

    RunReport report = run(new StubLlm());

    assertTrue(AgentMain.isFailed(report));
    assertTrue(report.toMarkdown().contains("No explanation: Gemini answered 503"));
  }

  @Test
  void knownFaultsAreNotExplained() {
    oracle.findings.add(List.of(new Violation("R1", "check", "change 1", Map.of())));
    StubLlm llm = new StubLlm(plan("one", "two"), "An explanation");

    RunReport report = run("faultlab", llm);

    assertEquals(1, llm.requests.size());
    assertEquals(20, report.scenarios().size());
    assertEquals(List.of(), report.explanations());
  }

  @Test
  void fullRunLeavesNoRoomForNewAttacks() throws IOException {
    for (int i = 19; i <= 20; i++) {
      Files.writeString(folder.resolve("r%02d.json".formatted(i)), RECORDED.formatted("r" + i));
    }
    StubLlm llm = new StubLlm(plan("one"));

    RunReport report = run(llm);

    assertFalse(report.exploration().done());
    assertEquals(List.of(), llm.requests);
  }

  private RunReport run(StubLlm llm) {
    return run("test", llm);
  }

  private RunReport run(String profile, StubLlm llm) {
    return new AgentRun(
            new ApiClient(application.url(), "secret"), oracle, llm, Clock.systemDefaultZone())
        .run(profile, folder, DOCS, folder.resolve("report"));
  }

  private static String plan(String... names) {
    List<String> scenarios = new ArrayList<>();
    for (String name : names) {
      scenarios.add(PLANNED.formatted(name));
    }
    return "{\"scenarios\": [" + String.join(",", scenarios) + "]}";
  }
}
