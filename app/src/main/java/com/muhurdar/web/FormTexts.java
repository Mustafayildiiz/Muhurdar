package com.muhurdar.web;

import com.muhurdar.core.exception.ErrorCode;
import java.util.HashMap;
import java.util.Map;
import java.util.Set;
import java.util.stream.Collectors;
import java.util.stream.Stream;

/**
 * Message keys of the texts below the fields of a form.
 *
 * @param fields text by field name, or by field name and code ({@code name.DUPLICATE}) where one
 *     problem of a field needs a text of its own
 * @param rules business errors that belong to a field
 */
record FormTexts(Map<String, String> fields, Map<ErrorCode, FieldText> rules) {

  /** A field and the message key of its text. */
  record FieldText(String field, String messageKey) {}

  String of(String field, String code) {
    return fields.getOrDefault(field + "." + code, fields.get(field));
  }

  /** The texts of both forms, for a page that serves either. */
  FormTexts and(FormTexts other) {
    Map<String, String> allFields = new HashMap<>(fields);
    allFields.putAll(other.fields);
    Map<ErrorCode, FieldText> allRules = new HashMap<>(rules);
    allRules.putAll(other.rules);
    return new FormTexts(allFields, allRules);
  }

  Set<String> messageKeys() {
    return Stream.concat(
            fields.values().stream(), rules.values().stream().map(FieldText::messageKey))
        .collect(Collectors.toSet());
  }
}
