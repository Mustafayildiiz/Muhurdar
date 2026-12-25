package com.muhurdar.core.llm;

import com.muhurdar.llm.GeminiClient;
import com.muhurdar.llm.LlmClient;
import java.util.Map;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Condition;
import org.springframework.context.annotation.ConditionContext;
import org.springframework.context.annotation.Conditional;
import org.springframework.context.annotation.Configuration;
import org.springframework.core.type.AnnotatedTypeMetadata;
import org.springframework.util.StringUtils;

/** The language model of the application. Without a key there is none, and nothing is sent. */
@Configuration
public class LlmConfig {

  private static final String KEY = "muhurdar.plan-review.gemini-key";

  /** ConditionalOnProperty would take an empty key for one. */
  static class KeyIsSet implements Condition {

    @Override
    public boolean matches(ConditionContext context, AnnotatedTypeMetadata metadata) {
      return StringUtils.hasText(context.getEnvironment().getProperty(KEY));
    }
  }

  @Bean
  @Conditional(KeyIsSet.class)
  LlmClient llmClient(
      @Value("${" + KEY + "}") String key,
      @Value("${muhurdar.plan-review.gemini-model:}") String model) {
    return GeminiClient.from(
            Map.of(GeminiClient.KEY_VARIABLE, key, GeminiClient.MODEL_VARIABLE, model))
        .orElseThrow();
  }
}
