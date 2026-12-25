package com.muhurdar.agent;

import java.io.IOException;
import java.io.InputStream;
import java.io.UncheckedIOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;

/**
 * What the language model reads about the application.
 *
 * @param rules docs/02-functional-requirements.md
 * @param testData the part of docs/14-seed-data.md that is true for the profile test
 */
record Requirements(String rules, String testData) {

  static Requirements read(Path docs) {
    try {
      String seed = Files.readString(docs.resolve("14-seed-data.md"));
      return new Requirements(
          Files.readString(docs.resolve("02-functional-requirements.md")),
          seed.replaceAll("(?ms)^## (Parolalar|Örnek kayıtlar).*?(?=^## |\\z)", ""));
    } catch (IOException e) {
      throw new UncheckedIOException(e);
    }
  }

  /** The instructions for the model, a file in the resources. */
  static String instructions(String name) {
    try (InputStream file = Requirements.class.getResourceAsStream("/" + name)) {
      return new String(file.readAllBytes(), StandardCharsets.UTF_8);
    } catch (IOException e) {
      throw new UncheckedIOException(e);
    }
  }
}
