package com.muhurdar.agent;

import com.muhurdar.agent.ScenarioResult.Outcome;
import com.muhurdar.agent.ScenarioResult.StepResult;
import java.time.Clock;
import java.util.ArrayList;
import java.util.List;
import java.util.Objects;
import tools.jackson.databind.JsonNode;

/** Runs scenarios one after another, each on fresh test data. */
final class Executor {

  private final ApiClient api;
  private final Clock clock;

  Executor(ApiClient api, Clock clock) {
    this.api = api;
    this.clock = clock;
  }

  List<ScenarioResult> run(List<Scenario> scenarios) {
    if (scenarios.size() > ScenarioRules.MAX_SCENARIOS) {
      throw new IllegalArgumentException(
          "A run has at most "
              + ScenarioRules.MAX_SCENARIOS
              + " scenarios, not "
              + scenarios.size());
    }
    return scenarios.stream().map(this::run).toList();
  }

  ScenarioResult run(Scenario scenario) {
    List<String> problems = ScenarioRules.problems(scenario);
    if (!problems.isEmpty()) {
      return result(scenario, Outcome.REJECTED, problems, List.of());
    }
    Variables variables = new Variables(api.reset(), clock);
    List<StepResult> results = new ArrayList<>();
    boolean unexpected = false;
    for (int number = 1; number <= scenario.steps().size(); number++) {
      Scenario.Step step = scenario.steps().get(number - 1);
      String path;
      JsonNode body;
      try {
        path = variables.fill(step.path());
        body = variables.fill(step.body());
      } catch (Variables.UnknownVariableException e) {
        return stopped(scenario, unexpected, "Step " + number + ": " + e.getMessage(), results);
      }
      if (!ScenarioRules.isAllowed(path)) {
        return result(
            scenario,
            Outcome.REJECTED,
            List.of("Step " + number + ": The path is not allowed: " + path),
            results);
      }
      ApiClient.Answer answer = api.send(step.actor(), step.method(), path, body);
      variables.remember(number, answer.body());
      List<String> differences = differences(step, answer);
      results.add(
          new StepResult(
              number,
              step.actor(),
              step.method(),
              path,
              body,
              step.goal(),
              answer.status(),
              answer.code(),
              answer.body(),
              differences));
      if (!differences.isEmpty()) {
        if (!step.isAttack()) {
          return stopped(scenario, unexpected, "Step " + number + " failed", results);
        }
        // The rest still runs: its effect shows whether the rule is really broken.
        unexpected = true;
      }
    }
    return result(
        scenario, unexpected ? Outcome.UNEXPECTED : Outcome.AS_EXPECTED, List.of(), results);
  }

  private static ScenarioResult stopped(
      Scenario scenario, boolean unexpected, String note, List<StepResult> results) {
    return result(
        scenario, unexpected ? Outcome.UNEXPECTED : Outcome.INCONCLUSIVE, List.of(note), results);
  }

  private static ScenarioResult result(
      Scenario scenario, Outcome outcome, List<String> notes, List<StepResult> steps) {
    return new ScenarioResult(
        scenario.name(),
        scenario.rule(),
        scenario.description(),
        outcome,
        notes,
        List.copyOf(steps));
  }

  private static List<String> differences(Scenario.Step step, ApiClient.Answer answer) {
    Scenario.Expectation expected = step.expect();
    if (expected == null) {
      return step.isAttack() || answer.isSuccess()
          ? List.of()
          : List.of("expected success, got " + describe(answer.status(), answer.code()));
    }
    List<String> differences = new ArrayList<>();
    if (expected.status() != answer.status() || !Objects.equals(expected.code(), answer.code())) {
      differences.add(
          "expected "
              + describe(expected.status(), expected.code())
              + ", got "
              + describe(answer.status(), answer.code()));
    }
    expected
        .fields()
        .forEach(
            (path, value) -> {
              JsonNode actual = Variables.at(answer.body(), path);
              if (!value.equals(actual)) {
                differences.add("expected " + path + " = " + value + ", got " + actual);
              }
            });
    return differences;
  }

  private static String describe(int status, String code) {
    return code == null ? String.valueOf(status) : status + " " + code;
  }
}
