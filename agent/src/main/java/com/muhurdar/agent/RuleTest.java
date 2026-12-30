package com.muhurdar.agent;

/**
 * A test, or a recorded attack, that covers a rule.
 *
 * @param refusal whether it expects the application to refuse something; otherwise it shows that
 *     something works
 * @param name class and method, or the name of the scenario
 */
record RuleTest(String rule, Level level, boolean refusal, String name) {

  /** The levels of docs/07-test-strategy.md. */
  enum Level {
    UNIT("Unit"),
    INTEGRATION("IT"),
    END_TO_END("E2E"),
    AGENT("Agent");

    final String title;

    Level(String title) {
      this.title = title;
    }
  }
}
