package com.muhurdar.agent;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;

import java.time.Clock;
import java.time.Instant;
import java.time.ZoneId;
import java.util.Map;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import tools.jackson.databind.JsonNode;

class VariablesTest {

  private Variables variables;

  @BeforeEach
  void setUp() {
    // 22:30 UTC is already the next day in Istanbul.
    Clock clock = Clock.fixed(Instant.parse("2026-12-25T22:30:00Z"), ZoneId.of("Europe/Istanbul"));
    variables = new Variables(Map.of("permission.CRM.VIEW", json("9")), clock);
    variables.remember(1, json("{'id': 12, 'version': 3, 'steps': [{'name': 'a $1'}]}"));
  }

  @Test
  void valueKeepsItsTypeWhenItIsTheWholeText() {
    assertEquals(
        json("{'version': 3, 'ids': [9, 12], 'text': 'Record 12', 'flag': true}"),
        variables.fill(
            json(
                "{'version': '${1.version}', 'ids': ['${permission.CRM.VIEW}', '${1.id}'],"
                    + " 'text': 'Record ${1.id}', 'flag': true}")));
  }

  @Test
  void pathTakesValuesFromAnswers() {
    assertEquals("/api/changes/12/submit", variables.fill("/api/changes/${1.id}/submit"));
    assertEquals("a $1", variables.fill("${1.steps.0.name}"));
  }

  @Test
  void datesFollowTheTimeZoneOfTheClock() {
    assertEquals("2026-12-26", variables.fill("${today}"));
    assertEquals("2027-03-27", variables.fill("${today+91}"));
    assertEquals("2026-12-25T01:30+03:00", variables.fill("${now-1}"));
  }

  @Test
  void missingValueIsAnError() {
    for (String name : new String[] {"1.nothing", "2.id", "1.steps.5.name", "user.nobody"}) {
      assertThrows(
          Variables.UnknownVariableException.class, () -> variables.fill("${" + name + "}"));
    }
  }

  @Test
  void stepWithoutBodyStaysWithoutBody() {
    assertNull(variables.fill((JsonNode) null));
  }

  private static JsonNode json(String text) {
    return Replay.JSON.readTree(text.replace('\'', '"'));
  }
}
