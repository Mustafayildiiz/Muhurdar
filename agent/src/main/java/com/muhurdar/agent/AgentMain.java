package com.muhurdar.agent;

import com.muhurdar.agent.ScenarioResult.Outcome;
import com.muhurdar.agent.ScenarioResult.Source;
import com.muhurdar.llm.GeminiClient;
import com.muhurdar.llm.LlmClient;
import java.nio.file.Path;
import java.time.Clock;
import java.time.ZoneId;
import java.util.List;
import java.util.Set;

/**
 * Runs recorded and new attacks against the application, checks the rules in its database and
 * writes the report.
 */
public final class AgentMain {

  private static final Set<String> PROFILES = Set.of("test", "faultlab");
  private static final ZoneId ZONE = ZoneId.of("Europe/Istanbul");

  /** The password of the test data (docs/14-seed-data.md). */
  private static final String TEST_PASSWORD = "Muhurdar123";

  /** Name, user and password of the database in compose.yaml. */
  private static final String DATABASE = "muhurdar";

  private AgentMain() {}

  /**
   * @param args the folders of the scenarios, the report and the requirements
   */
  public static void main(String[] args) {
    RunReport report =
        run(
            System.getProperty("agent.profile", ""),
            System.getProperty("agent.base-url", "http://localhost:8080"),
            System.getProperty("agent.db-url", "jdbc:postgresql://localhost:5432/" + DATABASE),
            Path.of(args[0]),
            Path.of(args[1]),
            Path.of(args[2]));
    System.out.println(report.toMarkdown());
    if (isFailed(report)) {
      throw new IllegalStateException(
          "The rules are violated or a scenario went wrong, see " + args[1]);
    }
  }

  static RunReport run(
      String profile, String baseUrl, String databaseUrl, Path scenarios, Path reports, Path docs) {
    if (!PROFILES.contains(profile)) {
      throw new IllegalArgumentException(
          "-Dagent.profile must be test or faultlab, not '" + profile + "'");
    }
    ApiClient api = new ApiClient(baseUrl, TEST_PASSWORD);
    LlmClient llm = GeminiClient.from(System.getenv()).orElse(null);
    try (DatabaseOracle oracle = new DatabaseOracle(databaseUrl, DATABASE, DATABASE)) {
      return new AgentRun(api, oracle, llm, Clock.system(ZONE))
          .run(profile, scenarios, docs, reports);
    }
  }

  /**
   * With the faults of the fault lab, other answers and violations are the point of the run. The
   * language model may be wrong about how the application answers, so of its scenarios only
   * violations count.
   */
  static boolean isFailed(RunReport report) {
    List<ScenarioResult> recorded =
        report.scenarios().stream().filter(result -> result.source() == Source.REPLAY).toList();
    return recorded.isEmpty()
        || recorded.stream().anyMatch(result -> result.outcome() == Outcome.REJECTED)
        || ("test".equals(report.profile())
            && (report.violations() > 0
                || recorded.stream().anyMatch(result -> result.outcome() != Outcome.AS_EXPECTED)));
  }
}
