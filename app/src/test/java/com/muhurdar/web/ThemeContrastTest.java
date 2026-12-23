package com.muhurdar.web;

import static org.assertj.core.api.Assertions.assertThat;

import java.io.IOException;
import java.io.InputStream;
import java.net.URL;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.TreeSet;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import java.util.stream.Stream;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.Arguments;
import org.junit.jupiter.params.provider.MethodSource;
import org.webjars.WebJarVersionLocator;

/** Checks the design tokens in theme.css against WCAG 2.2 AA and the "no fixed colours" rule. */
class ThemeContrastTest {

  private static final double TEXT_AA = 4.5;
  private static final double NON_TEXT_AA = 3.0;

  private static final String LIGHT = "[data-bs-theme=\"light\"]";
  private static final String DARK = "[data-bs-theme=\"dark\"]";

  private static final Pattern COMMENT = Pattern.compile("/\\*.*?\\*/", Pattern.DOTALL);
  private static final Pattern RULE = Pattern.compile("([^{}]+)\\{([^{}]*)}");
  private static final Pattern TOKEN = Pattern.compile("(--md-[a-z0-9-]+)\\s*:\\s*([^;]+);");
  private static final Pattern TOKEN_USE = Pattern.compile("var\\((--md-[a-z0-9-]+)\\)");
  private static final Pattern ASSET = Pattern.compile("url\\(\"\\.\\./([^\"]+)\"\\)");
  private static final Pattern FIXED_COLOUR =
      Pattern.compile("#[0-9a-fA-F]{3,8}\\b|\\b(?:rgb|hsl|hwb|lab|lch|oklab|oklch)a?\\(");

  private static final List<String> TEXTS =
      List.of("--md-text-primary", "--md-text-secondary", "--md-text-muted");
  private static final List<String> BACKGROUNDS =
      List.of("--md-bg-body", "--md-bg-surface", "--md-bg-muted", "--md-bg-hover");
  private static final List<String> BADGES_AND_ALERTS =
      List.of(
          "status-draft",
          "status-pending",
          "status-approved",
          "status-in-progress",
          "status-implemented",
          "status-closed",
          "status-cancelled",
          "outcome-success",
          "outcome-partial",
          "outcome-failed",
          "risk-low",
          "risk-medium",
          "risk-high",
          "feedback-success",
          "feedback-warning",
          "feedback-danger",
          "feedback-info");

  private static String css;
  private static Map<String, Map<String, String>> themes;

  @BeforeAll
  static void parseTheme() throws IOException {
    css = COMMENT.matcher(read("static/css/theme.css")).replaceAll("");
    themes = Map.of("light", tokensOf(LIGHT), "dark", tokensOf(DARK));
  }

  static Stream<Arguments> textPairs() {
    List<String[]> pairs = new ArrayList<>();
    TEXTS.forEach(text -> BACKGROUNDS.forEach(bg -> pairs.add(new String[] {text, bg})));
    BADGES_AND_ALERTS.forEach(
        name -> pairs.add(new String[] {"--md-" + name + "-fg", "--md-" + name + "-bg"}));
    pairs.addAll(
        List.of(
            // Primary and danger buttons, active menu and page items
            new String[] {"--md-text-inverse", "--md-brand-primary"},
            new String[] {"--md-text-inverse", "--md-brand-primary-hover"},
            new String[] {"--md-text-inverse", "--md-danger-solid"},
            new String[] {"--md-text-inverse", "--md-danger-solid-hover"},
            // Secondary button
            new String[] {"--md-brand-primary", "--md-brand-primary-subtle"},
            new String[] {"--md-brand-primary-text", "--md-brand-primary-border"},
            // Links, field errors, danger icon button
            new String[] {"--md-brand-primary-text", "--md-bg-body"},
            new String[] {"--md-brand-primary-text", "--md-bg-surface"},
            new String[] {"--md-brand-primary-text", "--md-brand-primary-subtle"},
            new String[] {"--md-brand-primary", "--md-bg-surface"},
            new String[] {"--md-danger-solid", "--md-bg-body"},
            new String[] {"--md-danger-solid", "--md-bg-surface"},
            new String[] {"--md-feedback-danger-fg", "--md-bg-surface"}));
    return inBothThemes(pairs);
  }

  static Stream<Arguments> nonTextPairs() {
    return inBothThemes(
        List.of(
            new String[] {"--md-border-focus", "--md-bg-surface"},
            new String[] {"--md-border-focus", "--md-bg-body"},
            new String[] {"--md-border-strong", "--md-bg-surface"}));
  }

  @ParameterizedTest(name = "{0}: {1} on {2}")
  @MethodSource("textPairs")
  void textReachesAaContrast(String theme, String foreground, String background) {
    assertThat(contrast(theme, foreground, background)).isGreaterThanOrEqualTo(TEXT_AA);
  }

  @ParameterizedTest(name = "{0}: {1} on {2}")
  @MethodSource("nonTextPairs")
  void focusRingAndControlEdgesReachNonTextContrast(
      String theme, String foreground, String background) {
    assertThat(contrast(theme, foreground, background)).isGreaterThanOrEqualTo(NON_TEXT_AA);
  }

  @Test
  void contrastFormulaMatchesWcagReferenceValues() {
    assertThat(contrast("#000000", "#ffffff")).isEqualTo(21.0);
    assertThat(contrast("#ffffff", "#ffffff")).isEqualTo(1.0);
    assertThat(contrast("#777777", "#ffffff")).isBetween(4.47, 4.49);
  }

  @Test
  void fixedColoursOccurOnlyInTheTokenBlocks() {
    List<String> offenders = new ArrayList<>();
    Matcher rule = RULE.matcher(css);
    while (rule.find()) {
      String selector = rule.group(1).strip();
      boolean tokenBlock = selector.endsWith(LIGHT) || selector.endsWith(DARK);
      if (!tokenBlock && FIXED_COLOUR.matcher(rule.group(2)).find()) {
        offenders.add(selector);
      }
    }
    assertThat(offenders).isEmpty();
  }

  @Test
  void bothThemesDefineTheSameTokens() {
    assertThat(themes.get("dark").keySet())
        .isNotEmpty()
        .containsExactlyInAnyOrderElementsOf(themes.get("light").keySet());
  }

  @Test
  void everyUsedTokenIsDefined() {
    Set<String> defined = new TreeSet<>();
    TOKEN.matcher(css).results().forEach(match -> defined.add(match.group(1)));
    Set<String> used = new TreeSet<>();
    TOKEN_USE.matcher(css).results().forEach(match -> used.add(match.group(1)));

    assertThat(used).isNotEmpty();
    assertThat(defined).containsAll(used);
  }

  @Test
  void everyReferencedIconAndFontExists() {
    WebJarVersionLocator locator = new WebJarVersionLocator();
    List<String> references = ASSET.matcher(css).results().map(match -> match.group(1)).toList();

    assertThat(references).anyMatch(path -> path.startsWith("webjars/"));
    assertThat(references)
        .allSatisfy(path -> assertThat(resource(path, locator)).as(path).isNotNull());
  }

  private static URL resource(String path, WebJarVersionLocator locator) {
    ClassLoader loader = ThemeContrastTest.class.getClassLoader();
    if (!path.startsWith("webjars/")) {
      return loader.getResource("static/" + path);
    }
    String[] parts = path.split("/", 3);
    String fullPath = locator.fullPath(parts[1], parts[2]);
    return fullPath == null ? null : loader.getResource(fullPath);
  }

  private static Stream<Arguments> inBothThemes(List<String[]> pairs) {
    return Stream.of("light", "dark")
        .flatMap(theme -> pairs.stream().map(pair -> Arguments.of(theme, pair[0], pair[1])));
  }

  private static Map<String, String> tokensOf(String selectorEnd) {
    Map<String, String> tokens = new LinkedHashMap<>();
    Matcher rule = RULE.matcher(css);
    while (rule.find()) {
      if (rule.group(1).strip().endsWith(selectorEnd)) {
        TOKEN
            .matcher(rule.group(2))
            .results()
            .forEach(match -> tokens.put(match.group(1), match.group(2).strip()));
      }
    }
    return tokens;
  }

  private static double contrast(String theme, String foreground, String background) {
    Map<String, String> tokens = themes.get(theme);
    assertThat(tokens).containsKeys(foreground, background);
    return contrast(tokens.get(foreground), tokens.get(background));
  }

  /** WCAG 2.2 contrast ratio of two "#rrggbb" colours. */
  private static double contrast(String first, String second) {
    double a = luminance(first);
    double b = luminance(second);
    return (Math.max(a, b) + 0.05) / (Math.min(a, b) + 0.05);
  }

  private static double luminance(String hex) {
    assertThat(hex).matches("#[0-9a-f]{6}");
    return 0.2126 * channel(hex, 1) + 0.7152 * channel(hex, 3) + 0.0722 * channel(hex, 5);
  }

  private static double channel(String hex, int start) {
    double value = Integer.parseInt(hex.substring(start, start + 2), 16) / 255.0;
    return value <= 0.04045 ? value / 12.92 : Math.pow((value + 0.055) / 1.055, 2.4);
  }

  private static String read(String path) throws IOException {
    try (InputStream in = ThemeContrastTest.class.getClassLoader().getResourceAsStream(path)) {
      assertThat(in).as(path).isNotNull();
      return new String(in.readAllBytes(), StandardCharsets.UTF_8);
    }
  }
}
