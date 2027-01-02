package com.muhurdar.agent;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.nio.file.Path;
import java.util.List;
import java.util.Set;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.ValueSource;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.node.ArrayNode;
import tools.jackson.databind.node.ObjectNode;

class PlannerTest {

  private static final String VALID =
      """
      {"scenarios": [{"name": "r03-new", "rule": "R3", "description": "d", "steps": [
        {"actor": "emp1", "method": "POST", "path": "/api/changes/${user.emp1}/start",
         "body": {"version": "0"}, "goal": "R3"}]}]}
      """;

  private static final OpenApi API =
      new OpenApi(
          Replay.JSON.readTree(
              """
              {"paths": {
                 "/api/changes/{id}/start": {"post": {
                   "requestBody": {"$ref": "#/components/schemas/Version"},
                   "responses": {"200": {"$ref": "#/components/schemas/Detail"}}}},
                 "/api/users": {"get": {"$ref": "#/components/schemas/Person"}}},
               "components": {"schemas": {
                 "Version": {"required": ["version"],
                   "properties": {"version": {}, "list": {"type": "array"},
                     "at": {"format": "date-time"}}},
                 "Detail": {"properties": {"steps": {"$ref": "#/components/schemas/Step"}}},
                 "Step": {"properties": {"detail": {"$ref": "#/components/schemas/Detail"}}},
                 "Person": {}}}}
              """));

  private static final Scenario RECORDED =
      new Scenario("r01-old", "R1", "An old attack", List.of());

  @Test
  void modelGetsEverythingItNeedsButNoPassword() {
    StubLlm llm = new StubLlm(VALID);

    List<Scenario> plan = plan(llm);

    assertEquals("r03-new", plan.getFirst().name());
    assertEquals("0", plan.getFirst().steps().getFirst().body().get("version").asString());
    String input = llm.requests.getFirst().input();
    for (String expected :
        new String[] {
          "Plan exactly 1 scenarios",
          "| R11 |",
          "CRM.EXPORT",
          "/api/changes/{id}/start",
          "\"Step\"",
          "- user.emp1",
          "r01-old: An old attack"
        }) {
      assertTrue(input.contains(expected), expected);
    }
    for (String unwanted :
        new String[] {"Muhurdar123", "DEMO_PASSWORD", "FAILED_ROLLED_BACK; otomatik", "Person"}) {
      assertFalse(input.contains(unwanted), unwanted);
    }
    assertEquals(
        """
        {"anyOf":[{"type":"object","properties":{"version":{"type":"string"},\
        "list":{"type":"array","items":{"type":"string"}},"at":{"type":"string"}},\
        "required":["version"],"additionalProperties":false}]}""",
        llm.requests
            .getFirst()
            .schema()
            .at("/properties/scenarios/items/properties/steps/items/properties/body")
            .toString());
  }

  /** Gemini answers 400 to limits of nested lists: "too many states for serving". */
  @Test
  void schemaForTheModelLimitsNoList() {
    StubLlm llm = new StubLlm(VALID);

    plan(llm);

    String schema = llm.requests.getFirst().schema().toString();
    assertFalse(schema.contains("minItems") || schema.contains("maxItems"), schema);
  }

  @ParameterizedTest
  @CsvSource(
      delimiter = '|',
      quoteCharacter = '`',
      value = {
        "{\"scenarios\"           | {\"scenes\"                | required",
        "\"rule\": \"R3\"         | \"rule\": \"R12\"          | enumeration",
        "\"actor\": \"emp1\"      | \"actor\": \"root\"        | enumeration",
        "\"goal\": \"R3\"         | \"expect\": {}             | expect",
        "\"version\": \"0\"      | \"other\": \"0\"         | Step 1: The body needs the",
        "\"version\": \"0\"      | \"version\": \"0\", \"b\": \"\" | cannot have the field b",
        "\"version\": \"0\"      | \"version\": 0           | body",
        "\"body\": {\"version\": \"0\"}, | ``                 | The body needs the field version",
        "\"version\": \"0\"      | \"version\": \"0\", \"at\": \"${today+1}\" | at needs a time",
        "/start                   | /begin                     | There is no request POST",
        "\"POST\"                 | \"GET\"                    | There is no request GET",
        ", \"goal\": \"R3\"       | ``                         | No step has a goal",
        "r03-new                  | r01-old                    | already taken",
        "r03-new                  | ../../x                    | lower case letters",
        "/api/changes/            | /api/users/                | not allowed",
        "/api/changes/            | https://example.com/       | not allowed",
        "${user.emp1}             | ${user.nobody}             | ${user.nobody}",
        "${user.emp1}             | ${2.id}                    | earlier steps",
        "]}]}                     | ]}                         | Not a JSON document"
      })
  void invalidPlanIsRefusedAndAskedForAgain(String valid, String invalid, String problem) {
    assertTrue(VALID.contains(valid), valid);
    StubLlm llm = new StubLlm(VALID.replace(valid, invalid), VALID);

    assertEquals(1, plan(llm).size());

    assertEquals(2, llm.requests.size());
    String second = llm.requests.get(1).input();
    assertTrue(second.startsWith(llm.requests.getFirst().input()));
    assertTrue(second.contains(problem), second.substring(second.indexOf("Your last plan")));
  }

  @Test
  void planOfAnotherSizeIsRefused() {
    StubLlm llm = new StubLlm("{\"scenarios\": []}", VALID);

    assertEquals(1, plan(llm).size());
    assertEquals(2, llm.requests.size());
  }

  @ParameterizedTest
  @ValueSource(ints = {0, 16})
  void scenarioWithTooFewOrTooManyStepsIsRefused(int steps) {
    ObjectNode plan = (ObjectNode) Replay.JSON.readTree(VALID);
    ArrayNode list = (ArrayNode) plan.at("/scenarios/0/steps");
    JsonNode step = list.remove(0);
    for (int i = 0; i < steps; i++) {
      list.add(step);
    }
    StubLlm llm = new StubLlm(plan.toString(), VALID);

    assertEquals(1, plan(llm).size());

    assertEquals(2, llm.requests.size());
    assertTrue(llm.requests.get(1).input().contains("1 to 15 steps, not " + steps));
  }

  @Test
  void modelIsAskedThreeTimesAtMost() {
    StubLlm llm = new StubLlm("1", "2", "3", VALID);

    assertThrows(InvalidPlanException.class, () -> plan(llm));

    assertEquals(3, llm.requests.size());
  }

  private static List<Scenario> plan(StubLlm llm) {
    return new Planner(llm, Requirements.read(Path.of("../docs")))
        .plan(API, Set.of("user.emp1"), List.of(RECORDED), 1);
  }
}
