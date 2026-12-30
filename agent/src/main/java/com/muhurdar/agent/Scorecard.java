package com.muhurdar.agent;

import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import tools.jackson.databind.SerializationFeature;
import tools.jackson.databind.json.JsonMapper;

/**
 * Which faults of the fault lab a run has found (docs/09-ai-test-agent.md, "Ajan karnesi"). A fault
 * counts as found when the Oracle has reported the violation that it leads to.
 *
 * @param exploration whether the language model planned new attacks, too
 */
public record Scorecard(RunReport.Exploration exploration, List<Finding> faults) {

  static final String JSON_FILE = "scorecard.json";
  static final String MARKDOWN_FILE = "scorecard.md";

  /** Of five faults. */
  static final int REQUIRED = 4;

  /**
   * @param check the check of the Oracle that sees this fault; another one of the same rule does
   *     not count
   */
  record Fault(String name, String rule, String check) {}

  static final List<Fault> FAULTS =
      List.of(
          new Fault("Delegate approves an own record", "R1", "decided-by-requester-or-target"),
          new Fault("Order of the steps is not checked", "R2", "decided-out-of-order"),
          new Fault("Edit keeps the approvals", "R4", "content-is-not-the-submitted-one"),
          new Fault("Two open requests get around the SoD check", "R8", "conflicting-permissions"),
          new Fault("Expired delegation is accepted", "R10", "decided-with-expired-delegation"));

  private static final JsonMapper JSON =
      JsonMapper.builder().enable(SerializationFeature.INDENT_OUTPUT).build();

  /**
   * @param attempts how many scenarios had run when it was found; null when it was not
   * @param scenario the one that found it; null when none did
   */
  public record Finding(
      String fault, String rule, boolean found, Integer attempts, String scenario) {}

  static Scorecard of(RunReport report) {
    return new Scorecard(
        report.exploration(),
        FAULTS.stream().map(fault -> find(fault, report.scenarios())).toList());
  }

  private static Finding find(Fault fault, List<ScenarioResult> scenarios) {
    for (int i = 0; i < scenarios.size(); i++) {
      if (scenarios.get(i).violations().stream()
          .anyMatch(violation -> violation.check().equals(fault.check()))) {
        return new Finding(fault.name(), fault.rule(), true, i + 1, scenarios.get(i).name());
      }
    }
    return new Finding(fault.name(), fault.rule(), false, null, null);
  }

  long found() {
    return faults.stream().filter(Finding::found).count();
  }

  boolean isPassed() {
    return found() >= REQUIRED;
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
    StringBuilder text = new StringBuilder("# Scorecard of the test agent\n\n");
    text.append(
        "**%d of %d faults found, %d required: %s**\n\n"
            .formatted(found(), faults.size(), REQUIRED, isPassed() ? "passed" : "FAILED"));
    text.append("| Fault | Violation | Found | Attempts | Scenario |\n|---|---|---|---|---|\n");
    for (Finding finding : faults) {
      text.append(
          "| %s | %s | %s | %s | %s |\n"
              .formatted(
                  finding.fault(),
                  finding.rule(),
                  finding.found() ? "yes" : "NO",
                  finding.found() ? finding.attempts() : "",
                  finding.found() ? finding.scenario() : ""));
    }
    if (!exploration.done()) {
      text.append("\nThe language model planned no attacks: only the recorded ones ran.\n");
    }
    return text.toString();
  }
}
