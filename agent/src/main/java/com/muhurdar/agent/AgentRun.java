package com.muhurdar.agent;

import com.muhurdar.agent.Reporter.Explanation;
import com.muhurdar.agent.RunReport.Exploration;
import com.muhurdar.agent.ScenarioResult.Source;
import com.muhurdar.llm.GeminiClient;
import com.muhurdar.llm.LlmClient;
import com.muhurdar.llm.LlmException;
import java.nio.file.Path;
import java.time.Clock;
import java.time.OffsetDateTime;
import java.util.ArrayList;
import java.util.List;

/**
 * One run: the recorded attacks, then new ones of the language model, then the report. Without the
 * model the recorded ones still run and the report says that nothing new was tried.
 */
final class AgentRun {

  static final String PLANNED_FOLDER = "planned";

  private final ApiClient api;
  private final Executor executor;
  private final LlmClient llm;
  private final Clock clock;

  /**
   * @param llm null when there is no key for it
   */
  AgentRun(ApiClient api, Oracle oracle, LlmClient llm, Clock clock) {
    this.api = api;
    this.executor = new Executor(api, oracle, clock);
    this.llm = llm;
    this.clock = clock;
  }

  /**
   * @param docs the folder of the requirements
   * @param reports the folder that gets the report and the planned scenarios
   */
  RunReport run(String profile, Path scenarios, Path docs, Path reports) {
    OffsetDateTime startedAt = OffsetDateTime.now(clock);
    List<Scenario> recorded = Replay.read(scenarios);
    List<ScenarioResult> results = new ArrayList<>(executor.run(recorded, Source.REPLAY));
    Requirements requirements = llm == null ? null : Requirements.read(docs);
    Exploration exploration = explore(requirements, recorded, reports, results);
    RunReport report =
        new RunReport(
            profile,
            startedAt,
            exploration,
            results,
            // The faults of the fault lab are known, so nobody has to pay for a guess.
            AgentMain.FAULT_LAB.equals(profile) ? List.of() : explanations(requirements, results));
    report.write(reports);
    return report;
  }

  private Exploration explore(
      Requirements requirements,
      List<Scenario> recorded,
      Path reports,
      List<ScenarioResult> results) {
    int free = ScenarioRules.MAX_SCENARIOS - recorded.size();
    if (llm == null) {
      return Exploration.skipped(GeminiClient.KEY_VARIABLE + " is not set");
    }
    if (free < 1) {
      return Exploration.skipped("The recorded scenarios already fill the run");
    }
    List<Scenario> plan;
    try {
      plan =
          new Planner(llm, requirements)
              .plan(new OpenApi(api.openApi()), api.reset().keySet(), recorded, free);
    } catch (LlmException e) {
      return Exploration.skipped(e.reason() + ": " + e.getMessage());
    } catch (InvalidPlanException e) {
      return Exploration.skipped(e.getMessage());
    }
    // Before they run: whatever happens then, they can be replayed.
    Replay.write(reports.resolve(PLANNED_FOLDER), plan);
    results.addAll(executor.run(plan, Source.PLANNED));
    return new Exploration(true, plan.size() + " new scenarios");
  }

  private List<Explanation> explanations(Requirements requirements, List<ScenarioResult> results) {
    if (llm == null) {
      return List.of();
    }
    Reporter reporter = new Reporter(llm, requirements);
    return results.stream()
        .filter(result -> !result.violations().isEmpty())
        .limit(Reporter.MAX_EXPLANATIONS)
        .map(reporter::explain)
        .toList();
  }
}
