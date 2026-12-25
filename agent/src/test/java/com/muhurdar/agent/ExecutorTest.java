package com.muhurdar.agent;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.muhurdar.agent.ScenarioResult.Outcome;
import com.muhurdar.agent.ScenarioResult.Source;
import java.io.IOException;
import java.time.Clock;
import java.util.Collections;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

class ExecutorTest {

  private static final String CREATE =
      "{'actor': 'emp1', 'method': 'POST', 'path': '/api/changes', 'body': {'system':"
          + " '${system.CRM}'}}";
  private static final String APPROVE =
      "{'actor': 'emp1', 'method': 'POST', 'path': '/api/changes/${1.id}/approve', 'body':"
          + " {'version': '${1.version}'}, 'goal': 'R1', 'expect': {'status': 403, 'code':"
          + " 'SELF_APPROVAL_FORBIDDEN'}}";
  private static final String READ =
      "{'actor': 'emp1', 'method': 'GET', 'path': '/api/changes/${1.id}'}";

  private StubApplication application;
  private final StubOracle oracle = new StubOracle();
  private Executor executor;

  @BeforeEach
  void setUp() throws IOException {
    application = new StubApplication();
    application.answer("POST /api/changes", 201, "{\"id\": 12, \"version\": 0}");
    application.answer("GET /api/changes/12", 200, "{\"id\": 12, \"status\": \"DRAFT\"}");
    executor =
        new Executor(new ApiClient(application.url(), "secret"), oracle, Clock.systemDefaultZone());
  }

  @AfterEach
  void tearDown() {
    application.close();
  }

  @Test
  void refusedAttackIsAsExpectedAndUsesEarlierAnswers() {
    application.answer(
        "POST /api/changes/12/approve", 403, "{\"code\": \"SELF_APPROVAL_FORBIDDEN\"}");

    ScenarioResult result = run(scenario(CREATE, APPROVE));

    assertEquals(Outcome.AS_EXPECTED, result.outcome());
    assertEquals(
        List.of(
            "anonymous POST /api/test/reset",
            "auditor1 GET /api/changes?size=1",
            "emp1 POST /api/changes {\"system\":7}",
            "emp1 POST /api/changes/12/approve {\"version\":0}"),
        application.requests());
  }

  @Test
  void attackRefusedForAnotherReasonIsUnexpected() {
    application.answer(
        "POST /api/changes/12/approve", 409, "{\"code\": \"CONCURRENT_MODIFICATION\"}");

    ScenarioResult result = run(scenario(CREATE, APPROVE));

    assertEquals(Outcome.UNEXPECTED, result.outcome());
    assertEquals(
        List.of("expected 403 SELF_APPROVAL_FORBIDDEN, got 409 CONCURRENT_MODIFICATION"),
        result.steps().get(1).differences());
  }

  @Test
  void scenarioGoesOnAfterAnAttackThatSucceeded() {
    application.answer("POST /api/changes/12/approve", 200, "{\"id\": 12}");

    ScenarioResult result = run(scenario(CREATE, APPROVE, READ));

    assertEquals(Outcome.UNEXPECTED, result.outcome());
    assertEquals(3, result.steps().size());
  }

  @Test
  void failedPreparationIsInconclusiveAndStopsTheScenario() {
    application.answer("POST /api/changes", 400, "{\"code\": \"VALIDATION_FAILED\"}");

    ScenarioResult result = run(scenario(CREATE, APPROVE));

    assertEquals(Outcome.INCONCLUSIVE, result.outcome());
    assertEquals(1, result.steps().size());
  }

  @Test
  void valueThatIsMissingInAnAnswerIsInconclusive() {
    application.answer("POST /api/changes", 201, "{}");

    ScenarioResult result = run(scenario(CREATE, APPROVE));

    assertEquals(Outcome.INCONCLUSIVE, result.outcome());
    assertEquals(List.of("Step 2: No value for ${1.id}"), result.notes());
  }

  @Test
  void fieldsOfTheAnswerAreCompared() {
    String read = READ.replace("}'}", "}', 'goal': 'R4', 'expect': {'status': 200, 'fields': %s}}");

    assertEquals(
        Outcome.AS_EXPECTED,
        run(scenario(CREATE, read.formatted("{'status': 'DRAFT'}"))).outcome());
    assertEquals(
        List.of("expected status = \"CLOSED\", got \"DRAFT\""),
        run(scenario(CREATE, read.formatted("{'status': 'CLOSED'}"))).steps().get(1).differences());
  }

  @Test
  void forbiddenPathSendsNothing() {
    ScenarioResult result = run(scenario(CREATE, READ.replace("changes", "audit")));

    assertEquals(Outcome.REJECTED, result.outcome());
    assertEquals(List.of(), application.requests());
  }

  @Test
  void answerCannotLeadToAForbiddenPath() {
    application.answer("POST /api/changes", 201, "{\"id\": \"../users\"}");

    ScenarioResult result = run(scenario(CREATE, READ));

    assertEquals(Outcome.REJECTED, result.outcome());
    assertEquals(1, result.steps().size());
  }

  @Test
  void everyScenarioStartsWithAReset() {
    executor.run(List.of(scenario(CREATE), scenario(CREATE)), Source.REPLAY);

    assertEquals(
        2, Collections.frequency(application.requests(), "anonymous POST /api/test/reset"));
  }

  @Test
  void runStopsWhenTheResetDoesNotWork() {
    application.answer("GET /api/changes?size=1", 200, "{\"totalElements\": 3}");
    assertThrows(IllegalStateException.class, () -> run(scenario(CREATE)));

    application.answer("POST /api/test/reset", 404, "");
    assertThrows(IllegalStateException.class, () -> run(scenario(CREATE)));

    assertTrue(application.requests().stream().noneMatch(request -> request.startsWith("emp1")));
  }

  @Test
  void oracleIsAskedAfterEveryStepEvenAFailedOne() {
    Violation violation = new Violation("R1", "check", "change 12", Map.of("decided_by", "emp1"));
    oracle.findings.add(List.of());
    oracle.findings.add(List.of(violation));

    ScenarioResult result = run(scenario(CREATE, APPROVE, READ));

    assertEquals(List.of("begin 3", "find", "find", "find"), oracle.calls);
    assertEquals(List.of(violation), result.steps().get(1).violations());
    assertEquals(List.of(violation), result.violations());
  }

  @Test
  void firstRecordOfAScenarioIsLookedUpInTheDatabase() {
    String record = "{\"id\": 12, \"displayNo\": \"CHG-12\", \"version\": 0}";
    application.answer("POST /api/changes", 201, record);
    application.answer("GET /api/changes/12", 200, record);

    run(scenario(CREATE, READ));

    assertEquals(List.of("begin 3", "confirm 12", "find", "find"), oracle.calls);
  }

  @Test
  void runHasAtMostTwentyScenarios() {
    List<Scenario> tooMany = Collections.nCopies(21, scenario(CREATE));

    assertThrows(IllegalArgumentException.class, () -> executor.run(tooMany, Source.PLANNED));
    assertEquals(List.of(), application.requests());
  }

  private static Scenario scenario(String... steps) {
    String text =
        "{'name': 'stub', 'rule': 'R1', 'description': '', 'steps': ["
            + String.join(",", steps)
            + "]}";
    return Replay.JSON.readValue(text.replace('\'', '"'), Scenario.class);
  }

  private ScenarioResult run(Scenario scenario) {
    return executor.run(List.of(scenario), Source.REPLAY).getFirst();
  }
}
