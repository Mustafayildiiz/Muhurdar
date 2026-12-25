package com.muhurdar.agent;

import com.muhurdar.llm.LlmClient;
import com.muhurdar.llm.LlmException;
import com.muhurdar.llm.LlmRequest;

/** Lets a language model explain violations. The facts of the report do not depend on it. */
final class Reporter {

  /** Enough to start with; each explanation costs a request. */
  static final int MAX_EXPLANATIONS = 5;

  private static final int MAX_LENGTH = 4000;

  private final LlmClient llm;
  private final Requirements requirements;

  Reporter(LlmClient llm, Requirements requirements) {
    this.llm = llm;
    this.requirements = requirements;
  }

  /**
   * What the model wrote about a scenario.
   *
   * @param written false when the text only says why there is no explanation
   */
  record Explanation(String scenario, boolean written, String text) {}

  Explanation explain(ScenarioResult scenario) {
    try {
      String text =
          llm.generate(
              new LlmRequest(
                  Requirements.instructions("reporter.md"),
                  "=== Requirements ===\n"
                      + requirements.rules()
                      + "\n=== Scenario, violations and audit events ===\n"
                      + Replay.JSON.writeValueAsString(scenario),
                  null));
      return new Explanation(
          scenario.name(),
          true,
          text.length() > MAX_LENGTH ? text.substring(0, MAX_LENGTH) + "…" : text);
    } catch (LlmException e) {
      return new Explanation(scenario.name(), false, e.getMessage());
    }
  }
}
