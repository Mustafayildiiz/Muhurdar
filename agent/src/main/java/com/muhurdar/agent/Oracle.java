package com.muhurdar.agent;

import java.util.List;
import java.util.Map;
import tools.jackson.databind.JsonNode;

/** Decides whether a rule is broken, whatever the application answers. */
interface Oracle {

  /**
   * Starts a scenario on fresh test data. What is conspicuous now belongs to the test data and is
   * not reported later.
   *
   * @param testData ids by names such as {@code user.emp1}
   */
  void begin(Map<String, JsonNode> testData);

  /**
   * Makes sure that a record which the application has just returned is in the database; otherwise
   * the Oracle would look at another database and never find anything.
   */
  void confirm(JsonNode record);

  /** The violations that were not there before. */
  List<Violation> findNew();

  /** The audit events since the start of the scenario, the oldest first. */
  List<String> events();
}
