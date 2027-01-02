package com.muhurdar.agent;

import com.muhurdar.agent.RuleTest.Level;
import com.muhurdar.llm.GeminiClient;
import com.muhurdar.llm.LlmClient;
import com.muhurdar.llm.LlmException;
import com.muhurdar.llm.LlmRequest;
import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.regex.Pattern;

/**
 * Reports which rules and which branches of the services have no tests (docs/09-ai-test-agent.md,
 * "Test Analyst"). Java finds the gaps; the language model only suggests tests for them.
 */
public final class TestAnalyst {

  static final String REPORT_FILE = "test-gap-report.md";
  static final String MATRIX_FILE = "traceability-matrix.md";

  private static final int MAX_LENGTH = 12_000;

  /** The codes are the first column of the tables in the catalog. */
  private static final Pattern ERROR_CODE =
      Pattern.compile("^\\| `([A-Z_]+)` \\|", Pattern.MULTILINE);

  private final Path root;
  private final LlmClient llm;

  /**
   * @param root the folder of the repository
   * @param llm null when there is no key for it
   */
  TestAnalyst(Path root, LlmClient llm) {
    this.root = root;
    this.llm = llm;
  }

  /**
   * @param args the folders of the repository and of the report
   */
  public static void main(String[] args) {
    System.out.println(
        new TestAnalyst(Path.of(args[0]), GeminiClient.from(System.getenv()).orElse(null))
            .run(Path.of(args[1])));
  }

  /** Writes the report and the matrix and returns the report. */
  String run(Path reports) {
    TestGaps gaps = analyse();
    String facts = facts(gaps);
    try {
      Files.createDirectories(reports);
      Files.writeString(reports.resolve(MATRIX_FILE), matrix(gaps));
      // Before the question: whoever stops a model that takes too long still gets the gaps.
      Files.writeString(
          reports.resolve(REPORT_FILE), facts + "None: the language model has not answered.\n");
      String report = facts + suggestions(gaps);
      Files.writeString(reports.resolve(REPORT_FILE), report);
      return report;
    } catch (IOException e) {
      throw new UncheckedIOException(e);
    }
  }

  TestGaps analyse() {
    List<String> errorCodes =
        ERROR_CODE
            .matcher(read(root.resolve("docs/12-error-codes.md")))
            .results()
            .map(code -> code.group(1))
            .toList();
    if (errorCodes.isEmpty()) {
      throw new IllegalStateException("No error codes in docs/12-error-codes.md");
    }
    // The tests of the agent are about the agent and say nothing about the application.
    TestSources sources =
        new TestSources(
            errorCodes, List.of(root.resolve("app/src/test/java"), root.resolve("e2e/src")));
    if (sources.tests().isEmpty()) {
      throw new IllegalStateException("No tests with a rule below " + root.toAbsolutePath());
    }
    List<RuleTest> tests = new ArrayList<>(sources.tests());
    for (Scenario scenario : Replay.read(root.resolve("agent/scenarios"))) {
      tests.add(new RuleTest(scenario.rule(), Level.AGENT, true, scenario.name()));
    }
    Path coverage = root.resolve("app/target/site/jacoco-merged/jacoco.xml");
    return new TestGaps(
        tests, sources.untagged(), Files.exists(coverage) ? CoverageGap.read(coverage) : null);
  }

  /** Everything but the suggestions, which come last. */
  private static String facts(TestGaps gaps) {
    StringBuilder text = new StringBuilder("# Test gap report\n\n");
    text.append("This report never fails the build.\n\n## Traceability\n\n");
    text.append(gaps.matrix());
    text.append(
        """

        `+` counts tests that show that something works, `−` tests that expect a refusal: they \
        name an error code of docs/12 or expect an exception. The tags of the tests do not say \
        this, so it is derived; a test that does both counts as `−`. The Agent columns count the \
        recorded attacks. %d tests name no rule.

        ## Rules without a test

        """
            .formatted(gaps.untagged()));
    text.append(
        gaps.missing().isEmpty()
            ? "Every rule has a positive and a negative unit and integration test.\n"
            : gaps.list());
    text.append("\n## Uncovered code of the services\n\n");
    if (gaps.coverage() == null) {
      text.append("**Unknown:** there is no report of JaCoCo.\n");
    } else if (gaps.coverage().isEmpty()) {
      text.append("Every line and branch is covered.\n");
    } else {
      text.append("Unit and integration tests together, without the fault lab.\n\n");
      text.append(gaps.coverageTable());
    }
    text.append("\n## Suggested tests\n\n");
    return text.toString();
  }

  private String suggestions(TestGaps gaps) {
    if (gaps.isEmpty()) {
      return "None: there are no known gaps.\n";
    }
    if (llm == null) {
      return "None: " + GeminiClient.KEY_VARIABLE + " is not set.\n";
    }
    try {
      String answer =
          llm.generate(
              new LlmRequest(
                  Requirements.instructions("analyst.md"),
                  "=== Requirements ===\n"
                      + Requirements.read(root.resolve("docs")).rules()
                      + "\n=== Rules without a test ===\n"
                      + (gaps.missing().isEmpty() ? "None\n" : gaps.list())
                      + "\n=== Uncovered code of the services ===\n"
                      + (gaps.coverage() == null ? "Unknown\n" : gaps.coverageTable())
                      + "\n=== Existing tests ===\n"
                      + names(gaps),
                  null));
      StringBuilder text =
          new StringBuilder("Written by ")
              .append(llm.model())
              .append(", a language model that has not seen the code: ideas.\n\n");
      // As a quotation, so that nothing in it can look like a part of the report.
      (answer.length() > MAX_LENGTH ? answer.substring(0, MAX_LENGTH) + "…" : answer)
          .lines()
          .forEach(line -> text.append("> ").append(line).append('\n'));
      return text.toString();
    } catch (LlmException e) {
      return "None: " + e.getMessage() + "\n";
    }
  }

  private static String matrix(TestGaps gaps) {
    return "# Traceability matrix\n\n" + gaps.matrix() + "\n## Tests\n" + names(gaps);
  }

  private static String names(TestGaps gaps) {
    StringBuilder text = new StringBuilder();
    for (String rule : TestGaps.RULES) {
      text.append("\n### ").append(rule).append("\n\n");
      for (Level level : Level.values()) {
        for (RuleTest test : gaps.of(rule, level)) {
          text.append("- ")
              .append(level.title)
              .append(test.refusal() ? " − `" : " + `")
              .append(test.name())
              .append("`\n");
        }
      }
    }
    return text.toString();
  }

  private static String read(Path file) {
    try {
      return Files.readString(file);
    } catch (IOException e) {
      throw new UncheckedIOException(e);
    }
  }
}
