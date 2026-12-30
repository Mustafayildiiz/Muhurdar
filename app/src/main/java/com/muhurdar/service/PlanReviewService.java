package com.muhurdar.service;

import com.muhurdar.core.clock.ApplicationClock;
import com.muhurdar.llm.LlmClient;
import com.muhurdar.llm.LlmException;
import com.muhurdar.llm.LlmRequest;
import java.io.IOException;
import java.io.InputStream;
import java.io.UncheckedIOException;
import java.nio.charset.StandardCharsets;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.ArrayBlockingQueue;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.RejectedExecutionException;
import java.util.concurrent.ThreadPoolExecutor;
import java.util.concurrent.TimeUnit;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.DisposableBean;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Service;
import org.springframework.util.StringUtils;
import tools.jackson.core.JacksonException;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;

/**
 * Lets a language model look for gaps in backout plans (docs/09). Its warnings are advice: nobody
 * waits for them, and nothing depends on them. The answer may take minutes, so it is asked for in
 * the background and shown from the next time on that somebody opens the plan.
 */
@Service
public class PlanReviewService implements DisposableBean {

  static final int MAX_WARNINGS = 3;
  static final int MAX_WARNING_LENGTH = 300;
  static final int MAX_REVIEWS = 200;
  static final int MAX_WAITING = 20;

  /** Keeps a model that does not answer from being asked for every page. */
  static final Duration RETRY_AFTER = Duration.ofMinutes(10);

  private static final Logger LOGGER = LoggerFactory.getLogger(PlanReviewService.class);
  private static final JsonMapper JSON = JsonMapper.builder().build();
  private static final String WARNINGS = "warnings";
  private static final JsonNode SCHEMA =
      JSON.readTree(
          """
          {"type": "object", "required": ["warnings"], "additionalProperties": false,
           "properties": {"warnings": {"type": "array", "maxItems": %d,
             "items": {"type": "string"}}}}
          """
              .formatted(MAX_WARNINGS));

  /** What the warnings are about. A changed plan is another one, so it is reviewed again. */
  private record Plan(String steps, String backoutPlan) {}

  /**
   * The result of a review.
   *
   * @param retryAt when a failed one may be tried again; null for an answer, which stays valid
   */
  private record Review(List<String> warnings, Instant retryAt) {}

  private final LlmClient client;
  private final Clock clock;
  private final ExecutorService executor;
  private final String instructions = instructions();
  private final Set<Plan> running = new HashSet<>();

  /** The plan that nobody has opened for the longest time makes room for a new one. */
  private final Map<Plan, Review> reviews =
      new LinkedHashMap<>(16, 0.75f, true) {
        private static final long serialVersionUID = 1L;

        @Override
        protected boolean removeEldestEntry(Map.Entry<Plan, Review> eldest) {
          return size() > MAX_REVIEWS;
        }
      };

  @Autowired
  public PlanReviewService(ObjectProvider<LlmClient> client, Clock clock) {
    this(client.getIfAvailable(), clock, oneThread());
  }

  /**
   * For tests.
   *
   * @param client null when there is no model
   */
  PlanReviewService(LlmClient client, Clock clock, ExecutorService executor) {
    this.client = client;
    this.clock = clock;
    this.executor = executor;
    if (client == null) {
      LOGGER.info("Backout plans are not reviewed, because no key for the model is set");
    }
  }

  /**
   * The warnings about a plan, as far as they are known. Never waits for the model: a plan that it
   * has not seen yet is sent to it and has no warnings until then.
   */
  public List<String> warnings(String steps, String backoutPlan) {
    if (client == null || !StringUtils.hasText(backoutPlan)) {
      return List.of();
    }
    if (ApplicationClock.moment().isPresent()) {
      // The sample records of the demo: nobody reads this page, so the plan is not sent anywhere.
      return List.of();
    }
    Plan plan = new Plan(normalized(steps), normalized(backoutPlan));
    synchronized (this) {
      Review review = reviews.get(plan);
      if (review != null
          && (review.retryAt() == null || clock.instant().isBefore(review.retryAt()))) {
        return review.warnings();
      }
      if (!running.add(plan)) {
        return List.of();
      }
    }
    try {
      executor.execute(() -> review(plan));
    } catch (RejectedExecutionException e) {
      LOGGER.warn("A backout plan is not reviewed now, because too many are waiting");
      synchronized (this) {
        running.remove(plan);
      }
    }
    return List.of();
  }

  private void review(Plan plan) {
    Review review = null;
    try {
      review = new Review(warningsOf(client.generate(request(plan))), null);
    } catch (LlmException e) {
      LOGGER.warn("A backout plan was not reviewed: {}: {}", e.reason(), e.getMessage());
    } catch (RuntimeException e) {
      // The message may quote the answer and with it the plan, so it stays out of the log.
      LOGGER.warn("A backout plan was not reviewed: {}", e.getClass().getSimpleName());
    } finally {
      if (review == null) {
        // Counted from now on: a call that fails may have taken minutes itself.
        review = new Review(List.of(), clock.instant().plus(RETRY_AFTER));
      }
      synchronized (this) {
        reviews.put(plan, review);
        running.remove(plan);
      }
    }
  }

  private LlmRequest request(Plan plan) {
    String input =
        JSON.writeValueAsString(Map.of("steps", plan.steps(), "backoutPlan", plan.backoutPlan()));
    return new LlmRequest(instructions, input, SCHEMA);
  }

  /** The model was given the schema, but that does not mean that it keeps to it. */
  private static List<String> warningsOf(String answer) {
    JsonNode warnings = parsed(answer).path(WARNINGS);
    if (!warnings.isArray() || warnings.size() > MAX_WARNINGS) {
      throw invalid("not a list of at most " + MAX_WARNINGS + " warnings");
    }
    List<String> texts = new ArrayList<>();
    for (JsonNode warning : warnings) {
      String text = warning.isString() ? warning.asString().strip() : "";
      if (text.isEmpty() || text.length() > MAX_WARNING_LENGTH) {
        throw invalid("a warning is empty, too long or not a text");
      }
      texts.add(text);
    }
    return List.copyOf(texts);
  }

  private static JsonNode parsed(String answer) {
    try {
      return JSON.readTree(answer);
    } catch (JacksonException e) {
      throw invalid("not JSON");
    }
  }

  private static LlmException invalid(String problem) {
    return new LlmException(LlmException.Reason.NO_ANSWER, "Invalid answer: " + problem);
  }

  /** Browsers send another line break than the one that is stored. */
  private static String normalized(String text) {
    return text == null ? "" : text.replace("\r\n", "\n").strip();
  }

  private static ExecutorService oneThread() {
    ThreadPoolExecutor executor =
        new ThreadPoolExecutor(
            1,
            1,
            1,
            TimeUnit.MINUTES,
            new ArrayBlockingQueue<>(MAX_WAITING),
            Thread.ofPlatform().name("plan-review").daemon().factory());
    executor.allowCoreThreadTimeOut(true);
    return executor;
  }

  private static String instructions() {
    try (InputStream file =
        PlanReviewService.class.getResourceAsStream("/prompts/plan-review.md")) {
      return new String(file.readAllBytes(), StandardCharsets.UTF_8);
    } catch (IOException e) {
      throw new UncheckedIOException(e);
    }
  }

  /** The application does not wait for a review when it stops. */
  @Override
  public void destroy() {
    executor.shutdownNow();
  }
}
