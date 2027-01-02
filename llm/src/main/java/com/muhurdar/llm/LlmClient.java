package com.muhurdar.llm;

/** A language model. What it writes is a suggestion and must be checked before use. */
@FunctionalInterface
public interface LlmClient {

  /**
   * Returns the answer of the model as it is; even when a schema was given it may not follow it.
   *
   * @throws LlmException when there is no answer
   */
  String generate(LlmRequest request);

  /** The name of the model that gave the last answer. */
  default String model() {
    return "unknown";
  }
}
