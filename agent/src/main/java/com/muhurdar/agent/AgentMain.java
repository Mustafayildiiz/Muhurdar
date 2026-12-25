package com.muhurdar.agent;

import com.muhurdar.agent.ScenarioResult.Outcome;
import java.nio.file.Path;
import java.time.Clock;
import java.time.OffsetDateTime;
import java.time.ZoneId;
import java.util.List;
import java.util.Set;

/**
 * Replays the recorded scenarios against the application, checks the rules in its database and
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
   * @param args the folder of the scenarios and the folder of the report
   */
  public static void main(String[] args) {
    RunReport report =
        run(
            System.getProperty("agent.profile", ""),
            System.getProperty("agent.base-url", "http://localhost:8080"),
            System.getProperty("agent.db-url", "jdbc:postgresql://localhost:5432/" + DATABASE),
            Path.of(args[0]),
            Path.of(args[1]));
    System.out.println(report.toMarkdown());
    if (isFailed(report)) {
      throw new IllegalStateException(
          "The rules are violated or a scenario went wrong, see " + args[1]);
    }
  }

  static RunReport run(
      String profile, String baseUrl, String databaseUrl, Path scenarios, Path reports) {
    if (!PROFILES.contains(profile)) {
      throw new IllegalArgumentException(
          "-Dagent.profile must be test or faultlab, not '" + profile + "'");
    }
    ApiClient api = new ApiClient(baseUrl, TEST_PASSWORD);
    try (DatabaseOracle oracle = new DatabaseOracle(databaseUrl, DATABASE, DATABASE)) {
      return run(profile, api, oracle, scenarios, reports);
    }
  }

  static RunReport run(String profile, ApiClient api, Oracle oracle, Path scenarios, Path reports) {
    Clock clock = Clock.system(ZONE);
    List<Scenario> recorded = Replay.read(scenarios);
    OffsetDateTime startedAt = OffsetDateTime.now(clock);
    RunReport report =
        new RunReport(profile, startedAt, new Executor(api, oracle, clock).run(recorded));
    report.write(reports);
    return report;
  }

  /** With the faults of the fault lab, other answers and violations are the point of the run. */
  static boolean isFailed(RunReport report) {
    return report.count(Outcome.REJECTED) > 0
        || report.scenarios().isEmpty()
        || ("test".equals(report.profile())
            && (report.violations() > 0
                || report.count(Outcome.AS_EXPECTED) < report.scenarios().size()));
  }
}
