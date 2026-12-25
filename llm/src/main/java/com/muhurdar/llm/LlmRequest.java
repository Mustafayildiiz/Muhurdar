package com.muhurdar.llm;

import tools.jackson.databind.JsonNode;

/**
 * A question to a language model.
 *
 * @param instructions what the model is to do
 * @param input what it is to work on
 * @param schema the JSON schema of the answer; null for an answer in plain text
 */
public record LlmRequest(String instructions, String input, JsonNode schema) {}
