package com.muhurdar.agent;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.muhurdar.agent.RuleTest.Level;
import com.muhurdar.agent.TestGaps.Missing;
import com.muhurdar.llm.LlmClient;
import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

class TestAnalystTest {

  private static final Missing R5_UNIT_NEGATIVE = new Missing("R5", Level.UNIT, true);

  @TempDir private Path root;

  @BeforeEach
  void createRepository() throws IOException {
    write("docs/12-error-codes.md", "| Kod | HTTP |\n|---|---|\n| `INCOMPLETE_PLAN` | 422 |\n");
    write("docs/02-functional-requirements.md", "R5: the plan is complete");
    write("docs/14-seed-data.md", "## Users\n");
    write(
        "agent/scenarios/r05.json",
        """
        {
         "name": "r05-no-plan",
         "rule": "R5",
         "description": "d",
         "steps": [
          {
           "actor": "mgr2",
           "method": "POST",
           "path": "/api/access-requests",
           "body": {
            "title": "Agent: access",
            "targetUserId": "${user.emp1}",
            "permissionId": "${permission.CRM.CUSTOMER_VIEW}",
            "validUntil": "${today+30}",
            "riskLevel": "LOW",
            "reason": "Needed by the test agent"
           }
          }
         ]
        }
        """);
    writeUnitTest("@Tag(\"R5\")");
    write(
        "app/src/test/java/PlanIT.java",
        """
        @Tag("R5")
        @Tag("R7")
        class PlanIT {
          @Test void planIsStored() {}
          @Nested class Refused {
            @ParameterizedTest @CsvSource({"a, INCOMPLETE_PLAN"}) @Tag("R9")
            void isRefused(String plan, String code) {}
          }
          void helper() { assertThrows(null, null); }
        }
        """);
  }

  @Test
  void removedTagShowsUpAsAGap() throws IOException {
    assertFalse(analyst(null).analyse().missing().contains(R5_UNIT_NEGATIVE));

    writeUnitTest("");

    TestGaps gaps = analyst(null).analyse();
    assertTrue(gaps.missing().contains(R5_UNIT_NEGATIVE));
    assertEquals(1, gaps.untagged());
    String report = analyst(null).run(root.resolve("out"));
    assertTrue(report.contains("- R5: no negative test at the level Unit\n"), report);
    assertTrue(report.contains("| R5 | 1 | **0** | 1 | 1 | 0 | 0 | 0 | 1 |"), report);
  }

  @Test
  void testsInheritTheRulesOfTheirClass() {
    List<RuleTest> tests = analyst(null).analyse().tests();

    assertTrue(tests.contains(new RuleTest("R7", Level.INTEGRATION, false, "PlanIT.planIsStored")));
    for (String rule : List.of("R5", "R7", "R9")) {
      assertTrue(
          tests.contains(new RuleTest(rule, Level.INTEGRATION, true, "Refused.isRefused")), rule);
    }
    assertTrue(tests.contains(new RuleTest("R5", Level.AGENT, true, "r05-no-plan")));
    assertFalse(tests.stream().anyMatch(test -> test.name().contains("helper")));
  }

  @Test
  void uncoveredBranchesBelongToTheirMethod() throws IOException {
    writeCoverage();

    List<CoverageGap> gaps = analyst(null).analyse().coverage();

    assertEquals(
        List.of(
            new CoverageGap("PlanService", "submit", 20, 3, 1),
            new CoverageGap("PlanService.Inner", "read", 5, 0, 2)),
        gaps);
  }

  @Test
  void reportIsWrittenWithoutModelAndWithoutCoverage() throws IOException {
    assertNull(analyst(null).analyse().coverage());

    analyst(null).run(root.resolve("out"));

    String report = Files.readString(root.resolve("out").resolve(TestAnalyst.REPORT_FILE));
    assertTrue(report.contains("**Unknown:** there is no report of JaCoCo."), report);
    assertTrue(report.contains("None: GEMINI_API_KEY is not set."), report);
    assertTrue(
        report.contains("- R1: no positive test at the level Unit, **and at no other level**"),
        report);
    String matrix = Files.readString(root.resolve("out").resolve(TestAnalyst.MATRIX_FILE));
    assertTrue(matrix.contains("- Unit − `PlanTest.incompletePlanIsRefused`"), matrix);
  }

  @Test
  void suggestionsAreQuoted() throws IOException {
    writeCoverage();
    StubLlm llm = new StubLlm("# Idea\n**Name:** x");

    String report = analyst(llm).run(root.resolve("out"));

    assertTrue(report.contains("> # Idea\n> **Name:** x\n"), report);
    String question = llm.requests.getFirst().input();
    assertTrue(question.contains("R5: the plan is complete"), question);
    assertTrue(question.contains("| `PlanService.submit` | 20 | 3 | 1 |"), question);
    assertTrue(question.contains("PlanTest.completePlanPasses"), question);
  }

  @Test
  void unreachableModelLeavesTheRestOfTheReport() {
    String report = analyst(new StubLlm()).run(root.resolve("out"));

    assertTrue(report.contains("None: Gemini answered 503"), report);
    assertTrue(report.contains("| R5 | 1 | 1 | 1 | 1 |"), report);
  }

  @Test
  void wrongFolderIsNoReportFullOfGaps() throws IOException {
    write("empty/docs/12-error-codes.md", "| `INCOMPLETE_PLAN` | 422 |\n");
    TestAnalyst analyst = new TestAnalyst(root.resolve("empty"), null);

    assertThrows(IllegalStateException.class, analyst::analyse);
  }

  @Test
  void gapsAreWrittenBeforeTheModelIsAsked() throws IOException {
    Path report = root.resolve("out").resolve(TestAnalyst.REPORT_FILE);
    List<String> found = new ArrayList<>();

    analyst(
            request -> {
              found.add(read(report));
              return "An idea";
            })
        .run(root.resolve("out"));

    assertTrue(found.getFirst().contains("- R1: no positive test"), found.getFirst());
    assertTrue(found.getFirst().contains("has not answered"), found.getFirst());
    assertTrue(read(report).endsWith("> An idea\n"));
    assertFalse(read(report).contains("has not answered"));
  }

  private static String read(Path file) {
    try {
      return Files.readString(file);
    } catch (IOException e) {
      throw new UncheckedIOException(e);
    }
  }

  private TestAnalyst analyst(LlmClient llm) {
    return new TestAnalyst(root, llm);
  }

  private void writeUnitTest(String tag) throws IOException {
    write(
        "app/src/test/java/PlanTest.java",
        """
        class PlanTest {
          @Test @Tag("R5") void completePlanPasses() {}
          @Test %s void incompletePlanIsRefused() { assertCode(ErrorCode.INCOMPLETE_PLAN); }
        }
        """
            .formatted(tag));
  }

  /** With the DTD that JaCoCo names and does not deliver. */
  private void writeCoverage() throws IOException {
    write(
        "app/target/site/jacoco-merged/jacoco.xml",
        """
        <?xml version="1.0" encoding="UTF-8"?>\
        <!DOCTYPE report PUBLIC "-//JACOCO//DTD Report 1.1//EN" "report.dtd">
        <report name="app">
          <package name="com/muhurdar/web">
            <class name="com/muhurdar/web/Page"><method name="show" line="1">
              <counter type="LINE" missed="9" covered="0"/></method></class>
          </package>
          <package name="com/muhurdar/service">
            <class name="com/muhurdar/service/PlanService$Inner"><method name="read" line="5">
              <counter type="LINE" missed="2" covered="0"/></method></class>
            <class name="com/muhurdar/service/PlanService">
              <method name="lambda$submit$0" line="24">
                <counter type="BRANCH" missed="1" covered="1"/></method>
              <method name="submit" line="20">
                <counter type="BRANCH" missed="2" covered="1"/>
                <counter type="LINE" missed="1" covered="4"/></method>
              <method name="covered" line="40">
                <counter type="LINE" missed="0" covered="4"/></method>
            </class>
            <class name="com/muhurdar/service/FaultLab$Faulty"><method name="turnOf" line="1">
              <counter type="BRANCH" missed="4" covered="0"/></method></class>
          </package>
        </report>
        """);
  }

  private void write(String file, String text) throws IOException {
    Path path = root.resolve(file);
    Files.createDirectories(path.getParent());
    Files.writeString(path, text);
  }
}
