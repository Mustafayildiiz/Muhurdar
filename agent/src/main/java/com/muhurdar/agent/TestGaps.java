package com.muhurdar.agent;

import com.muhurdar.agent.RuleTest.Level;
import java.util.ArrayList;
import java.util.List;
import java.util.stream.IntStream;

/**
 * What the tests cover and what they leave out.
 *
 * @param untagged how many tests name no rule
 * @param coverage null when there is no report of JaCoCo
 */
record TestGaps(List<RuleTest> tests, int untagged, List<CoverageGap> coverage) {

  static final List<String> RULES =
      IntStream.rangeClosed(1, 11).mapToObj(number -> "R" + number).toList();

  /** The levels at which every rule should have tests; the others are only shown. */
  static final List<Level> EXPECTED = List.of(Level.UNIT, Level.INTEGRATION);

  /** A rule without tests of a kind at a level. */
  record Missing(String rule, Level level, boolean refusal) {}

  List<RuleTest> of(String rule, Level level) {
    return tests.stream()
        .filter(test -> test.rule().equals(rule) && test.level() == level)
        .toList();
  }

  long count(String rule, Level level, boolean refusal) {
    return of(rule, level).stream().filter(test -> test.refusal() == refusal).count();
  }

  List<Missing> missing() {
    List<Missing> missing = new ArrayList<>();
    for (String rule : RULES) {
      for (Level level : EXPECTED) {
        for (boolean refusal : new boolean[] {false, true}) {
          if (count(rule, level, refusal) == 0) {
            missing.add(new Missing(rule, level, refusal));
          }
        }
      }
    }
    return missing;
  }

  /** Whether a rule has no test of a kind at any level where the application is tested. */
  boolean isMissingEverywhere(Missing gap) {
    return tests.stream()
        .noneMatch(
            test ->
                test.rule().equals(gap.rule())
                    && test.level() != Level.AGENT
                    && test.refusal() == gap.refusal());
  }

  boolean isEmpty() {
    return missing().isEmpty() && (coverage == null || coverage.isEmpty());
  }

  /** The number of positive and negative tests for each rule and level. */
  String matrix() {
    StringBuilder text = new StringBuilder("| Rule |");
    for (Level level : Level.values()) {
      text.append(' ').append(level.title).append(" + | ").append(level.title).append(" − |");
    }
    text.append("\n|---").append("|---".repeat(2 * Level.values().length)).append("|\n");
    for (String rule : RULES) {
      text.append("| ").append(rule).append(" |");
      for (Level level : Level.values()) {
        for (boolean refusal : new boolean[] {false, true}) {
          long count = count(rule, level, refusal);
          boolean gap = count == 0 && EXPECTED.contains(level);
          text.append(' ').append(gap ? "**0**" : String.valueOf(count)).append(" |");
        }
      }
      text.append('\n');
    }
    return text.toString();
  }

  /** What is missing, in the words of the report and of the question to the language model. */
  String list() {
    StringBuilder text = new StringBuilder();
    for (Missing gap : missing()) {
      text.append(
          "- %s: no %s test at the level %s%s\n"
              .formatted(
                  gap.rule(),
                  gap.refusal() ? "negative" : "positive",
                  gap.level().title,
                  isMissingEverywhere(gap) ? ", **and at no other level**" : ""));
    }
    return text.toString();
  }

  /** The methods of the services with uncovered branches or lines. */
  String coverageTable() {
    StringBuilder text =
        new StringBuilder(
            "| Method | From line | Missed branches | Missed lines |\n|---|---|---|---|\n");
    for (CoverageGap gap : coverage) {
      text.append(
          "| `%s.%s` | %d | %d | %d |\n"
              .formatted(gap.type(), gap.method(), gap.line(), gap.branches(), gap.lines()));
    }
    return text.toString();
  }
}
