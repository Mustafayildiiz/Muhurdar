package com.muhurdar.agent;

import com.muhurdar.llm.LlmClient;
import com.muhurdar.llm.LlmRequest;
import java.util.ArrayList;
import java.util.Collection;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.regex.Matcher;
import java.util.stream.Collectors;
import tools.jackson.core.JacksonException;
import tools.jackson.databind.JsonNode;

/**
 * Lets a language model invent new attacks. A plan runs only if all of it is valid; otherwise the
 * model is told why and asked again.
 */
final class Planner {

  /** The first request and two more. */
  static final int MAX_REQUESTS = 3;

  private static final int MAX_PROBLEMS = 20;

  private final LlmClient llm;
  private final Requirements requirements;

  Planner(LlmClient llm, Requirements requirements) {
    this.llm = llm;
    this.requirements = requirements;
  }

  /**
   * @param testData the names of the variables for the test data
   * @param recorded the attacks that already exist
   * @throws InvalidPlanException when no answer of the model is a valid plan
   * @throws com.muhurdar.llm.LlmException when the model does not answer
   */
  List<Scenario> plan(
      OpenApi api, Collection<String> testData, List<Scenario> recorded, int scenarios) {
    Set<String> taken = recorded.stream().map(Scenario::name).collect(Collectors.toSet());
    return ask(
        input(api, testData, recorded, scenarios),
        scenarios,
        api,
        testData,
        new Names(taken, null));
  }

  /**
   * Shows the model what happened to scenarios that stopped before their attack.
   *
   * @param stopped the results of these scenarios
   * @return a corrected version of each, with the same name
   * @throws InvalidPlanException when no answer of the model is a valid plan
   * @throws com.muhurdar.llm.LlmException when the model does not answer
   */
  List<Scenario> correct(
      OpenApi api,
      Collection<String> testData,
      List<Scenario> recorded,
      List<Scenario> plan,
      List<ScenarioResult> stopped) {
    Set<String> names = stopped.stream().map(ScenarioResult::name).collect(Collectors.toSet());
    List<Scenario> scenarios = plan.stream().filter(s -> names.contains(s.name())).toList();
    return ask(
        input(api, testData, recorded, scenarios.size())
            + section(
                "Your scenarios that stopped before their attack",
                Replay.JSON.writeValueAsString(scenarios))
            + section(
                "What happened to them; write a corrected version of each, with the same name",
                Replay.JSON.writeValueAsString(stopped)),
        scenarios.size(),
        api,
        testData,
        new Names(Set.of(), names));
  }

  /**
   * The names that the scenarios of a plan may have.
   *
   * @param taken those of other scenarios
   * @param wanted the only ones that are possible; null when the model chooses them
   */
  private record Names(Set<String> taken, Set<String> wanted) {}

  private List<Scenario> ask(
      String input, int scenarios, OpenApi api, Collection<String> testData, Names names) {
    PlanSchema schema = new PlanSchema(scenarios, api.requestBodies());
    String question = input;
    List<String> problems = List.of();
    for (int request = 1; request <= MAX_REQUESTS; request++) {
      String answer =
          llm.generate(
              new LlmRequest(Requirements.instructions("planner.md"), question, schema.json()));
      problems = new ArrayList<>();
      List<Scenario> plan = read(answer, schema, problems);
      if (problems.isEmpty()) {
        check(plan, api, testData, names, problems);
      }
      if (problems.isEmpty()) {
        return plan;
      }
      problems = problems.stream().limit(MAX_PROBLEMS).toList();
      question =
          input
              + section("Your last plan, which was refused", answer)
              + section("Why it was refused; write the whole plan again", lines(problems));
    }
    throw new InvalidPlanException(
        "No valid plan in " + MAX_REQUESTS + " answers, last problem: " + problems.getFirst());
  }

  private static List<Scenario> read(String answer, PlanSchema schema, List<String> problems) {
    try {
      JsonNode plan = Replay.JSON.readTree(answer);
      problems.addAll(schema.problems(plan));
      if (problems.isEmpty()) {
        return List.of(Replay.JSON.treeToValue(plan.get("scenarios"), Scenario[].class));
      }
    } catch (JacksonException e) {
      problems.add("Not a JSON document: " + e.getOriginalMessage());
    }
    return List.of();
  }

  private static void check(
      List<Scenario> plan,
      OpenApi api,
      Collection<String> testData,
      Names names,
      List<String> problems) {
    Set<String> taken = new HashSet<>(names.taken());
    for (Scenario scenario : plan) {
      List<String> found = new ArrayList<>(ScenarioRules.problems(scenario));
      if (!taken.add(scenario.name())) {
        found.add("The name is already taken");
      }
      if (names.wanted() != null && !names.wanted().contains(scenario.name())) {
        found.add("Not the name of a scenario to correct");
      }
      if (scenario.steps().stream().noneMatch(Scenario.Step::isAttack)) {
        found.add("No step has a goal");
      }
      for (String unknown : unknownVariables(scenario, testData)) {
        found.add("Unknown variable: ${" + unknown + "}");
      }
      for (int i = 0; found.isEmpty() && i < scenario.steps().size(); i++) {
        Scenario.Step step = scenario.steps().get(i);
        for (String problem : api.problems(step.method(), step.path(), step.body())) {
          found.add("Step " + (i + 1) + ": " + problem);
        }
      }
      found.forEach(problem -> problems.add(scenario.name() + ": " + problem));
    }
  }

  private static Set<String> unknownVariables(Scenario scenario, Collection<String> testData) {
    Set<String> unknown = new HashSet<>();
    for (Scenario.Step step : scenario.steps()) {
      Matcher variables = Variables.PLACEHOLDER.matcher(step.path() + " " + step.body());
      while (variables.find()) {
        String name = variables.group(1);
        if (!Variables.isComputed(name) && !testData.contains(name)) {
          unknown.add(name);
        }
      }
    }
    return unknown;
  }

  private String input(
      OpenApi api, Collection<String> testData, List<Scenario> recorded, int scenarios) {
    StringBuilder existing = new StringBuilder();
    recorded.forEach(
        scenario ->
            existing
                .append("- ")
                .append(scenario.name())
                .append(": ")
                .append(scenario.description())
                .append('\n'));
    return "Plan exactly "
        + scenarios
        + " scenarios.\n"
        + section("Requirements", requirements.rules())
        + section("Test data", requirements.testData())
        + section("OpenAPI definition", api.toString())
        + section("Variables of the test data", lines(testData.stream().sorted().toList()))
        + section("Existing attacks", existing.toString())
        + (recorded.isEmpty()
            ? ""
            : section(
                "Example (leave out `expect`)",
                Replay.JSON.writeValueAsString(recorded.getFirst())));
  }

  private static String section(String title, String text) {
    return "\n=== " + title + " ===\n" + text + "\n";
  }

  private static String lines(List<String> texts) {
    return texts.stream().map(text -> "- " + text).collect(Collectors.joining("\n"));
  }
}
