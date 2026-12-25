package com.muhurdar.core.llm;

import static org.junit.jupiter.api.Assertions.assertEquals;

import com.muhurdar.llm.LlmClient;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.boot.test.context.ConfigDataApplicationContextInitializer;
import org.springframework.boot.test.context.runner.ApplicationContextRunner;

/** Reads the real configuration files, but never calls the model. */
class LlmConfigTest {

  private static final String KEY = "GEMINI_API_KEY=not-a-key";

  private final ApplicationContextRunner runner =
      new ApplicationContextRunner()
          .withInitializer(new ConfigDataApplicationContextInitializer())
          .withUserConfiguration(LlmConfig.class);

  @Test
  void keyTurnsTheModelOn() {
    assertClients(1, KEY);
    assertClients(1, KEY, "GEMINI_MODEL=gemini-other");
  }

  @ParameterizedTest
  @ValueSource(strings = {"", " "})
  void withoutAKeyThereIsNoModel(String key) {
    assertClients(0, "GEMINI_API_KEY=" + key);
  }

  @ParameterizedTest
  @ValueSource(strings = {"test", "faultlab"})
  void testProfilesNeverHaveAModel(String profile) {
    assertClients(0, KEY, "spring.profiles.active=" + profile);
  }

  private void assertClients(int expected, String... properties) {
    runner
        .withPropertyValues(properties)
        .run(
            context -> assertEquals(expected, context.getBeanNamesForType(LlmClient.class).length));
  }
}
