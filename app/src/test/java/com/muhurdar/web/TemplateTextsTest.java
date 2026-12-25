package com.muhurdar.web;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.muhurdar.model.AuditAction;
import com.muhurdar.model.ChangeStatus;
import com.muhurdar.model.ChangeType;
import com.muhurdar.model.NotificationType;
import com.muhurdar.model.Outcome;
import com.muhurdar.model.Role;
import com.muhurdar.model.Theme;
import java.io.IOException;
import java.io.InputStreamReader;
import java.io.Reader;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Properties;
import java.util.Set;
import java.util.TreeMap;
import java.util.TreeSet;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import java.util.stream.Stream;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;

/** No page contains hard-coded text, and every message a page uses exists in both languages. */
class TemplateTextsTest {

  private static final Path TEMPLATES = Path.of("src/main/resources/templates");

  private static final Pattern COMMENT = Pattern.compile("<!--.*?-->", Pattern.DOTALL);
  private static final Pattern TEXT_NODE = Pattern.compile(">([^<]*\\p{L}[^<]*)<");
  private static final Pattern TEXT_ATTRIBUTE =
      Pattern.compile("\\s(?:title|placeholder|aria-label|alt)=\"[^\"]*\\p{L}[^\"]*\"");
  private static final Pattern INLINE_CODE = Pattern.compile("\\s(?:style|on[a-z]+)=\"");
  private static final Pattern MESSAGE_KEY = Pattern.compile("#\\{([a-z0-9_.]+)");

  private static Map<String, String> templates;
  private static Properties turkish;
  private static Properties english;

  @BeforeAll
  static void load() throws IOException {
    templates = new TreeMap<>();
    try (Stream<Path> files = Files.walk(TEMPLATES)) {
      for (Path file : files.filter(path -> path.toString().endsWith(".html")).toList()) {
        templates.put(
            TEMPLATES.relativize(file).toString(),
            COMMENT.matcher(Files.readString(file)).replaceAll(""));
      }
    }
    turkish = messages("/messages_tr.properties");
    english = messages("/messages_en.properties");
  }

  @Test
  void templatesContainNoHardCodedTextAndNoInlineCode() {
    assertFalse(templates.isEmpty());
    List<String> found = new ArrayList<>();
    templates.forEach(
        (name, html) -> {
          for (Pattern pattern : List.of(TEXT_NODE, TEXT_ATTRIBUTE, INLINE_CODE)) {
            pattern.matcher(html).results().forEach(hit -> found.add(name + ": " + hit.group()));
          }
        });
    assertEquals(List.of(), found);
  }

  @Test
  void bothLanguagesHaveTheSameKeysAndNoEmptyText() {
    assertEquals(turkish.stringPropertyNames(), english.stringPropertyNames());
    for (Properties messages : List.of(turkish, english)) {
      messages.forEach((key, text) -> assertFalse(text.toString().isBlank(), key.toString()));
    }
  }

  @Test
  void everyUsedMessageExists() {
    Set<String> keys = new TreeSet<>();
    for (String html : templates.values()) {
      Matcher matcher = MESSAGE_KEY.matcher(html);
      while (matcher.find()) {
        keys.add(matcher.group(1));
      }
    }
    assertTrue(keys.contains("login.title"));
    // Keys the templates build at runtime.
    for (NavigationItem item : NavigationItem.values()) {
      keys.add(item.getMessageKey());
    }
    for (Role role : Role.values()) {
      keys.add(RoleView.of(role).messageKey());
    }
    for (Theme theme : Theme.values()) {
      keys.add("theme." + WebModelAdvice.themeName(theme));
    }
    for (FormTexts texts :
        List.of(
            UserAdminController.TEXTS,
            SystemAdminController.SYSTEM_TEXTS,
            SystemAdminController.PERMISSION_TEXTS,
            SodRuleAdminController.TEXTS,
            AccessRequestPageController.TEXTS,
            ChangePageController.TEXTS,
            ChangePageController.RAISE_TEXTS,
            ChangePageController.RESULT_TEXTS,
            ChangePageController.REVOKE_TEXTS,
            DecisionHandler.TEXTS,
            DelegationPageController.TEXTS)) {
      keys.addAll(texts.messageKeys());
    }
    for (NotificationType type : NotificationType.values()) {
      keys.add(type.messageKey());
    }
    for (AuditAction action : AuditAction.values()) {
      keys.add(AuditRow.messageKeyOf(action));
    }
    keys.addAll(
        List.of(
            ChangeAuditRow.NOTHING,
            ChangeAuditRow.STEP_PENDING,
            ChangeAuditRow.STEP_APPROVED,
            ChangeAuditRow.STEP_REJECTED,
            ChangeAuditRow.STEP_VOID));
    for (TimelineStep.State state : TimelineStep.State.values()) {
      keys.add(state.getMessageKey());
    }
    for (ChangeStatus status : ChangeStatus.values()) {
      keys.add(ChangeLabel.of(status).messageKey());
    }
    for (ChangeType type : ChangeType.values()) {
      keys.add(ChangeLabel.of(type).messageKey());
    }
    for (Outcome outcome : Outcome.values()) {
      keys.add(ChangeLabel.of(outcome).messageKey());
    }
    keys.addAll(
        List.of(
            RevisionView.CURRENT,
            RevisionView.DRAFT,
            RevisionView.REJECTED,
            RevisionView.RISK_RAISED,
            RevisionView.EDITED));
    keys.addAll(ChangePageController.CHECKLIST_SUGGESTIONS);
    keys.addAll(List.of("format.date", "format.date_time"));
    keys.addAll(List.of("changes.form.raised_hint.medium", "changes.form.raised_hint.high"));
    for (RoleMatrixRow row : RoleMatrixRow.ALL) {
      keys.add(row.messageKey());
    }
    for (int note = 1; note <= RoleMatrixRow.FOOTNOTES; note++) {
      keys.add("roles.note." + note);
    }
    for (String page : List.of("403", "404", "429", "500", "other")) {
      keys.add("error_page." + page + ".title");
      keys.add("error_page." + page + ".text");
    }

    keys.removeAll(turkish.stringPropertyNames());
    assertEquals(Set.of(), keys);
  }

  private static Properties messages(String resource) throws IOException {
    Properties properties = new Properties();
    try (Reader reader =
        new InputStreamReader(
            TemplateTextsTest.class.getResourceAsStream(resource), StandardCharsets.UTF_8)) {
      properties.load(reader);
    }
    return properties;
  }
}
