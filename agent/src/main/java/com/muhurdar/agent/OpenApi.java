package com.muhurdar.agent;

import java.util.ArrayList;
import java.util.Collection;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.node.JsonNodeFactory;
import tools.jackson.databind.node.MissingNode;
import tools.jackson.databind.node.ObjectNode;

/** The part of the OpenAPI definition that the agent may use. */
final class OpenApi {

  private static final Pattern REFERENCE = Pattern.compile("#/components/schemas/(\\w+)");

  /** A variable, or a time with its zone. */
  private static final Pattern TIME =
      Pattern.compile("\\$\\{(?!today).+}|\\d{4}-\\d\\d-\\d\\dT.+(Z|[+-]\\d\\d:\\d\\d)");

  private static final Pattern PARAMETER = Pattern.compile("\\{\\w+}");

  private final ObjectNode paths = JsonNodeFactory.instance.objectNode();
  private final ObjectNode schemas = JsonNodeFactory.instance.objectNode();
  private final Map<String, JsonNode> requestBodies = new LinkedHashMap<>();
  private final JsonNode definition;

  OpenApi(JsonNode definition) {
    this.definition = definition;
    for (var path : definition.path("paths").properties()) {
      if (ScenarioRules.isAllowed(path.getKey().replaceAll(PARAMETER.pattern(), "1"))) {
        paths.set(path.getKey(), path.getValue());
        addSchemas(path.getValue());
        path.getValue().forEach(operation -> requestBodies.putAll(bodiesOf(operation)));
      }
    }
    if (paths.isEmpty()) {
      throw new IllegalStateException("The OpenAPI definition has none of the allowed paths");
    }
  }

  /** The schemas of all bodies that a request may have, with the fields in their own order. */
  Collection<JsonNode> requestBodies() {
    return requestBodies.values();
  }

  /**
   * Why the application cannot understand a request; empty when it can. Such a request is refused
   * before any rule is checked, so it attacks nothing.
   *
   * @param path may have variables
   */
  List<String> problems(String method, String path, JsonNode body) {
    JsonNode operation = operation(method, path.split("\\?", 2)[0]);
    if (operation.isMissingNode()) {
      return List.of("There is no request " + method + " " + path);
    }
    List<String> problems = List.of();
    for (JsonNode schema : bodiesOf(operation).values()) {
      problems = problems(schema, body);
      if (problems.isEmpty()) {
        return problems;
      }
    }
    return problems;
  }

  private static List<String> problems(JsonNode schema, JsonNode body) {
    List<String> problems = new ArrayList<>();
    for (JsonNode field : schema.path("required")) {
      if (body == null || !body.has(field.asString())) {
        problems.add("The body needs the field " + field.asString());
      }
    }
    if (body != null) {
      for (String field : body.propertyNames()) {
        JsonNode property = schema.path("properties").path(field);
        if (property.isMissingNode()) {
          problems.add("The body cannot have the field " + field);
        } else if ("date-time".equals(property.path("format").asString(""))
            && !TIME.matcher(body.path(field).asString("")).matches()) {
          problems.add("The field " + field + " needs a time such as ${now+1}, not a date");
        }
      }
    }
    return problems;
  }

  private JsonNode operation(String method, String path) {
    String name = method.toLowerCase(Locale.ROOT);
    if (paths.path(path).has(name)) {
      return paths.path(path).path(name);
    }
    for (var candidate : paths.properties()) {
      String pattern = PARAMETER.matcher(candidate.getKey()).replaceAll("[^/]+");
      if (path.matches(pattern) && candidate.getValue().has(name)) {
        return candidate.getValue().path(name);
      }
    }
    return MissingNode.getInstance();
  }

  @Override
  public String toString() {
    ObjectNode allowed = JsonNodeFactory.instance.objectNode();
    allowed.set("paths", paths);
    allowed.putObject("components").set("schemas", schemas);
    return allowed.toString();
  }

  private void addSchemas(JsonNode node) {
    Matcher references = REFERENCE.matcher(node.toString());
    while (references.find()) {
      String name = references.group(1);
      if (!schemas.has(name)) {
        JsonNode schema = schema(name);
        schemas.set(name, schema);
        addSchemas(schema);
      }
    }
  }

  /** More than one when the body depends on the record. */
  private Map<String, JsonNode> bodiesOf(JsonNode operation) {
    Map<String, JsonNode> bodies = new LinkedHashMap<>();
    Matcher references = REFERENCE.matcher(operation.path("requestBody").toString());
    while (references.find()) {
      bodies.put(references.group(1), schema(references.group(1)));
    }
    return bodies;
  }

  private JsonNode schema(String name) {
    return definition.path("components").path("schemas").path(name);
  }
}
