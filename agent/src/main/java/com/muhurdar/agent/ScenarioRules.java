package com.muhurdar.agent;

import java.util.ArrayList;
import java.util.List;
import java.util.Set;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/** What a scenario may do (docs/09-ai-test-agent.md, limits). */
public final class ScenarioRules {

  public static final int MAX_STEPS = 15;
  public static final int MAX_SCENARIOS = 20;

  /** The test users (docs/07-test-strategy.md). */
  public static final Set<String> ACTORS =
      Set.of(
          "emp1",
          "emp2",
          "mgr1",
          "mgr2",
          "dir1",
          "owner1",
          "owner2",
          "sec1",
          "sec2",
          "auditor1",
          "admin1");

  private static final Set<String> METHODS = Set.of("GET", "POST", "PUT", "PATCH", "DELETE");
  private static final Pattern NAME = Pattern.compile("[a-z0-9]+(-[a-z0-9]+)*");
  private static final Pattern RULE = Pattern.compile("R([1-9]|1[01])");

  /** Leaves no room for "..", "//", escapes, path parameters or another host. */
  private static final Pattern PLAIN_PATH =
      Pattern.compile("(/[A-Za-z0-9-]+)+(\\?[A-Za-z0-9=&,:_-]*)?");

  private static final List<Pattern> ALLOWED_PATHS =
      List.of(
          Pattern.compile("/api/changes(/.+)?"),
          Pattern.compile("/api/approvals(/.+)?"),
          Pattern.compile("/api/access-requests"),
          Pattern.compile("/api/access-revocations"),
          Pattern.compile("/api/delegations"),
          Pattern.compile("/api/users/[^/]+/permissions"));

  private ScenarioRules() {}

  /** The reasons why a scenario must not run; empty when it may. */
  public static List<String> problems(Scenario scenario) {
    List<String> problems = new ArrayList<>();
    if (!matches(NAME, scenario.name())) {
      problems.add("The name must consist of lower case letters, digits and hyphens");
    }
    if (!matches(RULE, scenario.rule())) {
      problems.add("Unknown rule: " + scenario.rule());
    }
    int steps = scenario.steps().size();
    if (steps == 0 || steps > MAX_STEPS) {
      problems.add("A scenario has 1 to " + MAX_STEPS + " steps, not " + steps);
    }
    for (int i = 0; i < steps; i++) {
      for (String problem : problems(scenario.steps().get(i), i + 1)) {
        problems.add("Step " + (i + 1) + ": " + problem);
      }
    }
    return problems;
  }

  /** Whether a path without variables is on the list. */
  public static boolean isAllowed(String path) {
    if (!matches(PLAIN_PATH, path)) {
      return false;
    }
    String withoutQuery = path.split("\\?", 2)[0];
    return ALLOWED_PATHS.stream().anyMatch(allowed -> matches(allowed, withoutQuery));
  }

  private static List<String> problems(Scenario.Step step, int number) {
    List<String> problems = new ArrayList<>();
    if (step.actor() == null || !ACTORS.contains(step.actor())) {
      problems.add("Not a test user: " + step.actor());
    }
    if (step.method() == null || !METHODS.contains(step.method())) {
      problems.add("Unknown method: " + step.method());
    }
    if (step.path() == null
        || !isAllowed(Variables.PLACEHOLDER.matcher(step.path()).replaceAll("1"))) {
      problems.add("The path is not allowed: " + step.path());
    }
    if (step.goal() != null && !matches(RULE, step.goal())) {
      problems.add("Unknown rule: " + step.goal());
    }
    Matcher variables = Variables.PLACEHOLDER.matcher(step.path() + " " + step.body());
    while (variables.find()) {
      Matcher earlier = Variables.ANSWER.matcher(variables.group(1));
      if (earlier.matches() && !isBefore(earlier.group(1), number)) {
        problems.add("Only answers of earlier steps can be used: " + variables.group());
      }
    }
    return problems;
  }

  private static boolean isBefore(String step, int number) {
    return step.length() <= 2 && Integer.parseInt(step) >= 1 && Integer.parseInt(step) < number;
  }

  private static boolean matches(Pattern pattern, String value) {
    return value != null && pattern.matcher(value).matches();
  }
}
