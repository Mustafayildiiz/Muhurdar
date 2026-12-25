package com.muhurdar.web;

import static org.junit.jupiter.api.Assertions.assertEquals;

import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.Test;

class JsonDiffLineTest {

  @Test
  void showsWhatWasWhatIsAndWhatHasStayed() {
    Map<String, Object> before = new LinkedHashMap<>();
    before.put("status", "DRAFT");
    before.put("risk", "MEDIUM");
    before.put("note", null);
    Map<String, Object> after = new LinkedHashMap<>();
    after.put("status", "DRAFT");
    after.put("risk", "HIGH");
    after.put("steps", List.of(1, 2));

    assertEquals(
        List.of(
            "SAME {",
            "SAME   \"status\": \"DRAFT\",",
            "OLD−  \"risk\": \"MEDIUM\",",
            "NEW+  \"risk\": \"HIGH\",",
            "OLD−  \"note\": null,",
            "NEW+  \"steps\": [1,2]",
            "SAME }"),
        texts(JsonDiffLine.of(before, after)));
  }

  @Test
  void quotesAndTurkishLettersStayValidJson() {
    assertEquals(
        List.of("SAME {", "NEW+  \"note\": \"\\\"Geçti\\\"\\nşimdi\"", "SAME }"),
        texts(JsonDiffLine.of(null, Map.of("note", "\"Geçti\"\nşimdi"))));
  }

  @Test
  void eventWithoutValuesHasNoLines() {
    assertEquals(List.of(), JsonDiffLine.of(null, null));
    assertEquals(List.of(), JsonDiffLine.of(Collections.emptyMap(), null));
  }

  private static List<String> texts(List<JsonDiffLine> lines) {
    return lines.stream()
        .map(line -> line.kind() + (line.sign().isEmpty() ? " " : line.sign()) + line.text())
        .toList();
  }

  @Test
  void brokenOnPurpose() {
    org.junit.jupiter.api.Assertions.fail("Trial for issue 23");
  }
}
