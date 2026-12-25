package com.muhurdar.agent;

import java.util.Set;
import java.util.TreeSet;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.node.JsonNodeFactory;
import tools.jackson.databind.node.ObjectNode;

/** The part of the OpenAPI definition that the agent may use. */
final class OpenApi {

  private static final Pattern REFERENCE = Pattern.compile("#/components/schemas/(\\w+)");

  private final ObjectNode paths = JsonNodeFactory.instance.objectNode();
  private final ObjectNode schemas = JsonNodeFactory.instance.objectNode();
  private final Set<String> requestFields = new TreeSet<>();
  private final JsonNode definition;

  OpenApi(JsonNode definition) {
    this.definition = definition;
    for (var path : definition.path("paths").properties()) {
      if (ScenarioRules.isAllowed(path.getKey().replaceAll("\\{\\w+}", "1"))) {
        paths.set(path.getKey(), path.getValue());
        addSchemas(path.getValue());
        path.getValue().forEach(this::addRequestFields);
      }
    }
    if (paths.isEmpty()) {
      throw new IllegalStateException("The OpenAPI definition has none of the allowed paths");
    }
  }

  /** The names of all fields that a request may have. */
  Set<String> requestFields() {
    return requestFields;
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

  private void addRequestFields(JsonNode operation) {
    Matcher references = REFERENCE.matcher(operation.path("requestBody").toString());
    while (references.find()) {
      requestFields.addAll(schema(references.group(1)).path("properties").propertyNames());
    }
  }

  private JsonNode schema(String name) {
    return definition.path("components").path("schemas").path(name);
  }
}
