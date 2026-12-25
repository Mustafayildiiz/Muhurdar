package com.muhurdar.agent;

import com.muhurdar.agent.ScenarioResult.Outcome;
import com.muhurdar.agent.ScenarioResult.StepResult;
import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.OffsetDateTime;
import java.util.List;
import tools.jackson.databind.SerializationFeature;
import tools.jackson.databind.json.JsonMapper;

/**
 * The result of a run, for programs as JSON and for people as Markdown.
 *
 * @param profile the profile of the application, {@code test} or {@code faultlab}
 */
public record RunReport(String profile, OffsetDateTime startedAt, List<ScenarioResult> scenarios) {

  static final String JSON_FILE = "report.json";
  static final String MARKDOWN_FILE = "report.md";

  private static final JsonMapper JSON =
      JsonMapper.builder().enable(SerializationFeature.INDENT_OUTPUT).build();

  long count(Outcome outcome) {
    return scenarios.stream().filter(scenario -> scenario.outcome() == outcome).count();
  }

  long violations() {
    return scenarios.stream().mapToLong(scenario -> scenario.violations().size()).sum();
  }

  void write(Path folder) {
    try {
      Files.createDirectories(folder);
      Files.writeString(folder.resolve(JSON_FILE), JSON.writeValueAsString(this));
      Files.writeString(folder.resolve(MARKDOWN_FILE), toMarkdown());
    } catch (IOException e) {
      throw new UncheckedIOException(e);
    }
  }

  String toMarkdown() {
    StringBuilder text = new StringBuilder("# Agent run\n\n");
    text.append("- Profile: `").append(profile).append("`\n");
    text.append("- Started: ").append(startedAt).append('\n');
    for (Outcome outcome : Outcome.values()) {
      text.append("- ").append(outcome).append(": ").append(count(outcome)).append('\n');
    }
    text.append("- **Violations: ").append(violations()).append("**\n");
    text.append(
        "\nThe outcome compares answers with the expected ones. "
            + "Violations were found in the database.\n");
    text.append("\n| Scenario | Rule | Outcome | Steps | Violations |\n|---|---|---|---|---|\n");
    for (ScenarioResult scenario : scenarios) {
      text.append(
          "| %s | %s | %s | %d | %d |%n"
              .formatted(
                  cell(scenario.name()),
                  cell(scenario.rule()),
                  scenario.outcome(),
                  scenario.steps().size(),
                  scenario.violations().size()));
    }
    scenarios.forEach(scenario -> append(text, scenario));
    return text.toString().replace("\r\n", "\n");
  }

  private static void append(StringBuilder text, ScenarioResult scenario) {
    text.append("\n## ").append(cell(scenario.name())).append("\n\n");
    text.append(cell(scenario.description())).append("\n");
    if (!scenario.notes().isEmpty()) {
      text.append('\n');
      scenario.notes().forEach(note -> text.append("- ").append(cell(note)).append('\n'));
    }
    if (scenario.steps().isEmpty()) {
      return;
    }
    text.append(
        "\n| # | User | Request | Attacks | Answer | Difference |\n|---|---|---|---|---|---|\n");
    for (StepResult step : scenario.steps()) {
      text.append(
          "| %d | %s | %s %s | %s | %s | %s |%n"
              .formatted(
                  step.number(),
                  step.actor(),
                  step.method(),
                  cell(step.path()),
                  step.goal() == null ? "" : step.goal(),
                  step.code() == null ? step.status() : step.status() + " " + cell(step.code()),
                  cell(String.join("; ", step.differences()))));
    }
    for (StepResult step : scenario.steps()) {
      for (Violation violation : step.violations()) {
        text.append(
            "%n**%s violated** after step %d: %s, %s %s%n"
                .formatted(
                    violation.rule(),
                    step.number(),
                    violation.check(),
                    violation.subject(),
                    cell(violation.evidence().toString())));
      }
    }
  }

  /** A line break or a bar in a value would break the table. */
  private static String cell(String value) {
    return value == null ? "" : value.replaceAll("\\s+", " ").replace("|", "\\|");
  }
}
