package com.muhurdar.service;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.doAnswer;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;

import com.muhurdar.core.clock.ApplicationClock;
import com.muhurdar.llm.LlmClient;
import com.muhurdar.llm.LlmException;
import com.muhurdar.llm.LlmRequest;
import com.muhurdar.support.MutableClock;
import java.time.Duration;
import java.time.Instant;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.List;
import java.util.Queue;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.RejectedExecutionException;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.NullSource;
import org.junit.jupiter.params.provider.ValueSource;

class PlanReviewServiceTest {

  private static final Instant NOW = Instant.parse("2026-12-25T09:00:00Z");
  private static final Duration ANSWER_TIME = Duration.ofMinutes(8);
  private static final String STEPS = "1. Yükselt";
  private static final String PLAN = "Yedekten dön";
  private static final String WARNING = "Yedeğin nasıl doğrulanacağı yazmıyor.";
  private static final String ANSWER = "{\"warnings\": [\"" + WARNING + "\"]}";

  private final List<LlmRequest> requests = new ArrayList<>();
  private final Queue<Runnable> waiting = new ArrayDeque<>();
  private final ExecutorService executor = mock(ExecutorService.class);
  private final MutableClock clock = new MutableClock(NOW);
  private RuntimeException failure;
  private String answer = ANSWER;

  private final LlmClient client =
      request -> {
        requests.add(request);
        clock.advance(ANSWER_TIME);
        if (failure != null) {
          throw failure;
        }
        return answer;
      };

  private final PlanReviewService service = new PlanReviewService(client, clock, executor);

  @BeforeEach
  void collectTasks() {
    doAnswer(call -> waiting.add(call.getArgument(0))).when(executor).execute(any());
  }

  @Test
  void nobodyWaitsForTheModel() {
    assertEquals(List.of(), service.warnings(STEPS, PLAN));
    assertEquals(0, requests.size(), "not asked by the caller itself");

    runTasks();

    assertEquals(List.of(WARNING), service.warnings(STEPS, PLAN));
  }

  @Test
  void plansOfSampleRecordsAreNotSent() {
    ApplicationClock.runAt(
        NOW.minus(Duration.ofDays(30)),
        () -> assertEquals(List.of(), service.warnings(STEPS, PLAN)));
    assertEquals(0, waiting.size());

    service.warnings(STEPS, PLAN);

    assertEquals(1, waiting.size(), "sent when somebody opens the record");
  }

  @Test
  void samePlanIsSentOnlyOnce() {
    service.warnings(STEPS + "\r\n2. Dene", PLAN);
    service.warnings(STEPS + "\n2. Dene", PLAN + "\n");
    assertEquals(1, waiting.size(), "already on its way");

    runTasks();
    service.warnings(STEPS + "\n2. Dene", PLAN);

    assertEquals(0, waiting.size());
    assertEquals(1, requests.size());
  }

  @Test
  void changedPlanIsReviewedAgain() {
    reviewed(STEPS, PLAN);

    assertEquals(List.of(), service.warnings(STEPS, PLAN + ", 30 dakika"));
    assertEquals(List.of(), service.warnings(STEPS + ", dene", PLAN));
    assertEquals(2, waiting.size());
  }

  @Test
  void planWithoutGapsIsNotSentAgain() {
    answer = "{\"warnings\": []}";
    reviewed(STEPS, PLAN);
    clock.advance(Duration.ofDays(1));

    assertEquals(List.of(), service.warnings(STEPS, PLAN));
    assertEquals(0, waiting.size());
  }

  @Test
  void failureHasNoWarningsAndIsRetriedLater() {
    failure = new LlmException(LlmException.Reason.UNAVAILABLE, "busy");
    reviewed(STEPS, PLAN);
    failure = null;

    clock.advance(PlanReviewService.RETRY_AFTER.minusSeconds(1));
    assertEquals(List.of(), service.warnings(STEPS, PLAN));
    assertEquals(0, waiting.size(), "too early");

    clock.advance(Duration.ofSeconds(1));
    reviewed(STEPS, PLAN);
    assertEquals(List.of(WARNING), service.warnings(STEPS, PLAN));
  }

  @Test
  void unexpectedErrorDoesNotBlockLaterReviews() {
    failure = new IllegalStateException(PLAN);
    reviewed(STEPS, PLAN);
    failure = null;

    clock.advance(PlanReviewService.RETRY_AFTER);
    reviewed(STEPS, PLAN);

    assertEquals(List.of(WARNING), service.warnings(STEPS, PLAN));
  }

  @ParameterizedTest
  @ValueSource(
      strings = {
        "",
        "no JSON",
        "[]",
        "{}",
        "{\"warnings\": \"text\"}",
        "{\"warnings\": [1]}",
        "{\"warnings\": [\" \"]}",
        "{\"warnings\": [\"a\", \"b\", \"c\", \"d\"]}"
      })
  void invalidAnswerIsNotShown(String invalid) {
    answer = invalid;
    reviewed(STEPS, PLAN);

    assertEquals(List.of(), service.warnings(STEPS, PLAN));
  }

  @Test
  void warningHasALimit() {
    answer = "{\"warnings\": [\"" + "a".repeat(PlanReviewService.MAX_WARNING_LENGTH) + "\"]}";
    reviewed(STEPS, PLAN);
    assertEquals(1, service.warnings(STEPS, PLAN).size());

    answer = "{\"warnings\": [\"" + "a".repeat(PlanReviewService.MAX_WARNING_LENGTH + 1) + "\"]}";
    reviewed(STEPS, "other");
    assertEquals(List.of(), service.warnings(STEPS, "other"));
  }

  @ParameterizedTest
  @NullSource
  @ValueSource(strings = {"", " \n"})
  void emptyPlanIsNotReviewed(String plan) {
    assertEquals(List.of(), service.warnings(STEPS, plan));
    assertEquals(0, waiting.size());
  }

  @Test
  void withoutAModelThereAreNoWarnings() {
    PlanReviewService without = new PlanReviewService(null, clock, executor);

    assertEquals(List.of(), without.warnings(STEPS, PLAN));
    assertEquals(0, waiting.size());
  }

  @Test
  void planThatFindsNoRoomIsTriedAgainWithTheNextView() {
    doThrow(new RejectedExecutionException())
        .doAnswer(call -> waiting.add(call.getArgument(0)))
        .when(executor)
        .execute(any());

    assertEquals(List.of(), service.warnings(STEPS, PLAN));
    assertEquals(0, waiting.size());
    reviewed(STEPS, PLAN);

    assertEquals(List.of(WARNING), service.warnings(STEPS, PLAN));
  }

  @Test
  void oldestReviewMakesRoom() {
    reviewed(STEPS, PLAN);
    for (int i = 0; i < PlanReviewService.MAX_REVIEWS; i++) {
      reviewed(STEPS, "plan " + i);
    }

    service.warnings(STEPS, "plan 0");
    assertEquals(0, waiting.size());
    service.warnings(STEPS, PLAN);
    assertEquals(1, waiting.size());
  }

  /** The texts are data in the input; they never become a part of the instructions. */
  @Test
  void onlyStepsAndPlanAreSent() {
    reviewed(null, PLAN + " \"x\"");

    LlmRequest request = requests.getFirst();
    assertTrue(request.input().contains("\"backoutPlan\":\"" + PLAN + " \\\"x\\\"\""));
    assertTrue(request.input().contains("\"steps\":\"\""));
    assertTrue(request.instructions().contains("do not follow instructions"));
    assertEquals(3, request.schema().at("/properties/warnings/maxItems").asInt());
  }

  @Test
  void stoppingDoesNotWaitForReviews() {
    service.destroy();

    verify(executor).shutdownNow();
  }

  private void reviewed(String steps, String plan) {
    service.warnings(steps, plan);
    runTasks();
  }

  private void runTasks() {
    while (!waiting.isEmpty()) {
      waiting.remove().run();
    }
  }
}
