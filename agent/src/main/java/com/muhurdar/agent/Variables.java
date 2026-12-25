package com.muhurdar.agent;

import java.time.Clock;
import java.time.LocalDate;
import java.time.OffsetDateTime;
import java.time.temporal.ChronoUnit;
import java.util.HashMap;
import java.util.Map;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.node.ArrayNode;
import tools.jackson.databind.node.JsonNodeFactory;
import tools.jackson.databind.node.ObjectNode;

/**
 * Fills in the variables of a step:
 *
 * <ul>
 *   <li>{@code ${1.id}}, {@code ${3.approvalSteps.0.id}}: a value in the answer to an earlier step
 *   <li>{@code ${user.emp1}}, {@code ${permission.CRM.EXPORT}}, {@code ${system.Veri Ambarı}}: ids
 *       of the test data
 *   <li>{@code ${today+30}}, {@code ${now-1}}: a date or a time, shifted by days
 * </ul>
 *
 * <p>A text that is nothing but a variable takes over the type of the value, so an id stays a
 * number.
 */
final class Variables {

  static final Pattern PLACEHOLDER = Pattern.compile("\\$\\{([^{}]+)}");
  static final Pattern ANSWER = Pattern.compile("(\\d+)\\.(.+)");

  private static final Pattern DATE = Pattern.compile("(today|now)([+-]\\d{1,4})?");

  private final Map<String, JsonNode> testData;
  private final Clock clock;
  private final Map<Integer, JsonNode> answers = new HashMap<>();

  /**
   * @param testData ids by names such as {@code user.emp1}
   */
  Variables(Map<String, JsonNode> testData, Clock clock) {
    this.testData = testData;
    this.clock = clock;
  }

  /** Whether the value comes from an answer or the clock and not from the test data. */
  static boolean isComputed(String name) {
    return DATE.matcher(name).matches() || ANSWER.matcher(name).matches();
  }

  void remember(int step, JsonNode answer) {
    answers.put(step, answer);
  }

  String fill(String text) {
    return PLACEHOLDER
        .matcher(text)
        .replaceAll(found -> Matcher.quoteReplacement(value(found.group(1)).asString()));
  }

  JsonNode fill(JsonNode node) {
    return switch (node) {
      case null -> null;
      case ObjectNode object -> {
        ObjectNode filled = JsonNodeFactory.instance.objectNode();
        object.properties().forEach(entry -> filled.set(entry.getKey(), fill(entry.getValue())));
        yield filled;
      }
      case ArrayNode array -> {
        ArrayNode filled = JsonNodeFactory.instance.arrayNode();
        array.forEach(element -> filled.add(fill(element)));
        yield filled;
      }
      case JsonNode value when value.isString() -> {
        Matcher whole = PLACEHOLDER.matcher(value.asString());
        yield whole.matches()
            ? value(whole.group(1))
            : JsonNodeFactory.instance.stringNode(fill(value.asString()));
      }
      default -> node;
    };
  }

  /** The value at a path such as {@code approvalSteps.0.decision}; null when there is none. */
  static JsonNode at(JsonNode node, String path) {
    JsonNode found = node;
    for (String name : path.split("\\.")) {
      if (found == null) {
        return null;
      }
      found =
          found.isArray() && name.matches("\\d{1,4}")
              ? found.get(Integer.parseInt(name))
              : found.get(name);
    }
    return found;
  }

  private JsonNode value(String name) {
    Matcher date = DATE.matcher(name);
    if (date.matches()) {
      long days = date.group(2) == null ? 0 : Long.parseLong(date.group(2));
      return JsonNodeFactory.instance.stringNode(
          "today".equals(date.group(1))
              ? LocalDate.now(clock).plusDays(days).toString()
              : OffsetDateTime.now(clock)
                  .truncatedTo(ChronoUnit.SECONDS)
                  .plusDays(days)
                  .toString());
    }
    Matcher answer = ANSWER.matcher(name);
    JsonNode value =
        answer.matches()
            ? at(answers.get(Integer.parseInt(answer.group(1))), answer.group(2))
            : testData.get(name);
    if (value == null || value.isNull()) {
      throw new UnknownVariableException(name);
    }
    return value;
  }

  /** A variable has no value, for example because an earlier step was refused. */
  static final class UnknownVariableException extends RuntimeException {

    private static final long serialVersionUID = 1L;

    UnknownVariableException(String name) {
      super("No value for ${" + name + "}");
    }
  }
}
