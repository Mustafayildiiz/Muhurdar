package com.muhurdar.agent;

import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Deque;
import java.util.List;
import java.util.Map;
import tools.jackson.databind.JsonNode;

/** Finds what the test tells it to, one entry per step, and then nothing. */
final class StubOracle implements Oracle {

  final Deque<List<Violation>> findings = new ArrayDeque<>();
  final List<String> calls = new ArrayList<>();
  final List<String> events = new ArrayList<>();

  @Override
  public void begin(Map<String, JsonNode> testData) {
    calls.add("begin " + testData.size());
  }

  @Override
  public void confirm(JsonNode record) {
    calls.add("confirm " + record.get("id").asString());
  }

  @Override
  public List<Violation> findNew() {
    calls.add("find");
    return findings.isEmpty() ? List.of() : findings.poll();
  }

  @Override
  public List<String> events() {
    return List.copyOf(events);
  }
}
