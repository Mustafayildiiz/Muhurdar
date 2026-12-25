package com.muhurdar.agent;

import java.util.List;
import tools.jackson.databind.JsonNode;

/**
 * What happened when a scenario ran. The outcome only compares the answers; whether a rule is
 * violated is decided by the {@link Oracle} alone.
 *
 * @param notes why the scenario was rejected or could not go on
 * @param events the audit events of the scenario if it broke a rule, otherwise empty
 */
public record ScenarioResult(
    Source source,
    String name,
    String rule,
    String description,
    Outcome outcome,
    List<String> notes,
    List<StepResult> steps,
    List<String> events) {

  public List<Violation> violations() {
    return steps.stream().flatMap(step -> step.violations().stream()).toList();
  }

  /** Where the scenario comes from. */
  public enum Source {
    /** Recorded in the repository. */
    REPLAY,
    /** Written by the language model for this run. */
    PLANNED
  }

  /** How the answers compare with the expected ones. */
  public enum Outcome {
    /** Every answer was the expected one. */
    AS_EXPECTED,
    /** An attack got another answer than expected. */
    UNEXPECTED,
    /** A preparing step failed, so the attack says nothing. */
    INCONCLUSIVE,
    /** The scenario breaks the limits of the agent; nothing was sent. */
    REJECTED
  }

  /**
   * A request that was sent, with its variables filled in.
   *
   * @param code the error code of the answer, or null
   * @param differences how the answer differs from the expected one; empty when it does not
   * @param violations the rules that are broken since this step
   */
  public record StepResult(
      int number,
      String actor,
      String method,
      String path,
      JsonNode body,
      String goal,
      int status,
      String code,
      JsonNode answer,
      List<String> differences,
      List<Violation> violations) {}
}
