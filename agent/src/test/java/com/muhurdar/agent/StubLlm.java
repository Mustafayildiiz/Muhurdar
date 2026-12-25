package com.muhurdar.agent;

import com.muhurdar.llm.LlmClient;
import com.muhurdar.llm.LlmException;
import com.muhurdar.llm.LlmRequest;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Deque;
import java.util.List;

/** Gives the answers of the test in their order, and then none. */
final class StubLlm implements LlmClient {

  final List<LlmRequest> requests = new ArrayList<>();
  private final Deque<String> answers = new ArrayDeque<>();

  StubLlm(String... answers) {
    this.answers.addAll(List.of(answers));
  }

  @Override
  public String generate(LlmRequest request) {
    requests.add(request);
    if (answers.isEmpty()) {
      throw new LlmException(LlmException.Reason.UNAVAILABLE, "Gemini answered 503");
    }
    return answers.remove();
  }
}
