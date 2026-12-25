package com.muhurdar.agent;

import java.util.List;
import tools.jackson.databind.JsonNode;

/**
 * What happened when a scenario ran. It does not say whether a rule is violated; only the Oracle
 * decides that.
 *
 * @param notes why the scenario was rejected or could not go on
 */
public record ScenarioResult(
    String name,
    String rule,
    String description,
    Outcome outcome,
    List<String> notes,
    List<StepResult> steps) {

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
      List<String> differences) {}
}
