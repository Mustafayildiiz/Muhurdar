package com.muhurdar.agent;

import com.networknt.schema.InputFormat;
import com.networknt.schema.Schema;
import com.networknt.schema.SchemaRegistry;
import com.networknt.schema.SpecificationVersion;
import java.util.Collection;
import java.util.List;
import java.util.stream.IntStream;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.node.ArrayNode;
import tools.jackson.databind.node.JsonNodeFactory;
import tools.jackson.databind.node.ObjectNode;

/** The JSON schema of a plan: what the model is told to write and what is accepted from it. */
final class PlanSchema {

  private final ObjectNode json;
  private final Schema schema;

  /**
   * @param requestFields the fields that a body may have; without them the model leaves it empty
   */
  PlanSchema(int scenarios, Collection<String> requestFields) {
    ObjectNode body = object();
    for (String field : requestFields) {
      if ("checklist".equals(field)) {
        array(body, field, text());
      } else {
        properties(body).set(field, text());
      }
    }
    ObjectNode step = object("actor", "method", "path");
    properties(step).set("actor", oneOf(ScenarioRules.ACTORS));
    properties(step).set("method", oneOf(ScenarioRules.METHODS));
    properties(step).set("path", text());
    properties(step).set("body", body);
    properties(step).set("goal", oneOf(rules()));
    ObjectNode scenario = object("name", "rule", "description", "steps");
    properties(scenario).set("name", text());
    properties(scenario).set("rule", oneOf(rules()));
    properties(scenario).set("description", text());
    array(scenario, "steps", step);
    json = object("scenarios");
    array(json, "scenarios", scenario);
    // Gemini refuses a schema that limits the length of nested lists. The instructions name the
    // limits instead, and only the answer is held against them; for steps by ScenarioRules.
    ObjectNode limited = json.deepCopy();
    ((ObjectNode) properties(limited).get("scenarios"))
        .put("minItems", scenarios)
        .put("maxItems", scenarios);
    schema =
        SchemaRegistry.withDefaultDialect(SpecificationVersion.DRAFT_2020_12)
            .getSchema(limited.toString(), InputFormat.JSON);
  }

  /** For the model: without the number of scenarios and steps. */
  JsonNode json() {
    return json;
  }

  /** How a plan differs from the schema; empty when it does not. */
  List<String> problems(JsonNode plan) {
    return schema.validate(plan).stream()
        .map(error -> error.getInstanceLocation() + ": " + error.getMessage())
        .toList();
  }

  private static List<String> rules() {
    return IntStream.rangeClosed(1, 11).mapToObj(number -> "R" + number).toList();
  }

  private static ObjectNode object(String... required) {
    ObjectNode object = JsonNodeFactory.instance.objectNode().put("type", "object");
    object.putObject("properties");
    ArrayNode names = object.putArray("required");
    for (String name : required) {
      names.add(name);
    }
    return object.put("additionalProperties", false);
  }

  private static ObjectNode properties(ObjectNode object) {
    return (ObjectNode) object.get("properties");
  }

  private static ObjectNode array(ObjectNode object, String name, ObjectNode items) {
    ObjectNode array = properties(object).putObject(name).put("type", "array");
    array.set("items", items);
    return array;
  }

  private static ObjectNode text() {
    return JsonNodeFactory.instance.objectNode().put("type", "string");
  }

  private static ObjectNode oneOf(Collection<String> values) {
    ObjectNode text = text();
    ArrayNode names = text.putArray("enum");
    values.stream().sorted().forEach(names::add);
    return text;
  }
}
