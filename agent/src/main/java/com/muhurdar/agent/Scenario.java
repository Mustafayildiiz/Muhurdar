package com.muhurdar.agent;

import com.fasterxml.jackson.annotation.JsonIgnore;
import com.fasterxml.jackson.annotation.JsonInclude;
import java.util.List;
import java.util.Map;
import tools.jackson.databind.JsonNode;

/**
 * An attempt to get around a rule.
 *
 * @param rule the rule under attack, {@code R1} to {@code R11}
 */
public record Scenario(String name, String rule, String description, List<Step> steps) {

  public Scenario {
    steps = steps == null ? List.of() : List.copyOf(steps);
  }

  /**
   * One request. Path and body may contain variables, see {@link Variables}.
   *
   * @param actor user name of a test user
   * @param goal the rule that this step attacks; null for a step that only prepares the attack
   * @param expect null: a preparing step must succeed, the answer to an attack is only recorded
   */
  @JsonInclude(JsonInclude.Include.NON_NULL)
  public record Step(
      String actor, String method, String path, JsonNode body, String goal, Expectation expect) {

    @JsonIgnore
    public boolean isAttack() {
      return goal != null;
    }
  }

  /**
   * How the application must answer.
   *
   * @param code the error code, null when no error is expected
   * @param fields values in the answer by their path, such as {@code approvalSteps.0.decision}
   */
  public record Expectation(int status, String code, Map<String, JsonNode> fields) {

    public Expectation {
      fields = fields == null ? Map.of() : Map.copyOf(fields);
    }
  }
}
