package com.muhurdar.agent;

import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.stream.Stream;
import tools.jackson.core.JacksonException;
import tools.jackson.databind.DeserializationFeature;
import tools.jackson.databind.json.JsonMapper;

/** Reads and writes recorded scenarios. */
final class Replay {

  /** A misspelt field must not go unnoticed, it could be the expected answer. */
  static final JsonMapper JSON =
      JsonMapper.builder().enable(DeserializationFeature.FAIL_ON_UNKNOWN_PROPERTIES).build();

  private Replay() {}

  /** The scenarios of a folder in the order of their file names. */
  static List<Scenario> read(Path folder) {
    try (Stream<Path> files = Files.list(folder)) {
      return files
          .filter(file -> file.getFileName().toString().endsWith(".json"))
          .sorted()
          .map(Replay::readScenario)
          .toList();
    } catch (IOException e) {
      throw new UncheckedIOException(e);
    }
  }

  /** Replaces the scenarios of a folder. */
  static void write(Path folder, List<Scenario> scenarios) {
    try {
      Files.createDirectories(folder);
      try (Stream<Path> old = Files.list(folder)) {
        for (Path file : old.filter(file -> file.toString().endsWith(".json")).toList()) {
          Files.delete(file);
        }
      }
      for (Scenario scenario : scenarios) {
        Files.writeString(
            folder.resolve(scenario.name() + ".json"),
            JSON.writerWithDefaultPrettyPrinter().writeValueAsString(scenario));
      }
    } catch (IOException e) {
      throw new UncheckedIOException(e);
    }
  }

  private static Scenario readScenario(Path file) {
    try {
      return JSON.readValue(file, Scenario.class);
    } catch (JacksonException e) {
      throw new IllegalArgumentException("Not a scenario: " + file, e);
    }
  }
}
