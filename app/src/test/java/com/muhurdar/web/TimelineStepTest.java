package com.muhurdar.web;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import com.muhurdar.dto.ApprovalStepResponse;
import com.muhurdar.dto.ChangeDetail;
import com.muhurdar.dto.UserRef;
import com.muhurdar.model.ChangeStatus;
import com.muhurdar.model.Decision;
import com.muhurdar.model.Role;
import com.muhurdar.web.TimelineStep.State;
import java.time.OffsetDateTime;
import java.util.List;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;

class TimelineStepTest {

  private static final OffsetDateTime DECIDED = OffsetDateTime.parse("2026-12-13T10:12:00+03:00");

  @Test
  void onlyTheFirstPendingStepIsCurrent() {
    List<TimelineStep> steps =
        TimelineStep.of(
            change(
                ChangeStatus.PENDING_APPROVAL,
                step(1, 1, Decision.APPROVED),
                step(1, 2, Decision.PENDING),
                step(1, 3, Decision.PENDING)));

    assertEquals(List.of(State.APPROVED, State.CURRENT, State.WAITING), states(steps));
    assertEquals(DECIDED, steps.get(1).time(), "waiting since the previous decision");
  }

  @Test
  void startOfTheFirstStepIsUnknown() {
    TimelineStep first =
        TimelineStep.of(change(ChangeStatus.PENDING_APPROVAL, step(1, 1, Decision.PENDING)))
            .getFirst();

    assertEquals(State.CURRENT, first.state());
    assertNull(first.time());
  }

  @Test
  @Tag("R4")
  void stepsOfOlderRevisionsAreLeftOut() {
    ChangeDetail change =
        change(
            ChangeStatus.PENDING_APPROVAL,
            step(1, 1, Decision.APPROVED),
            step(1, 2, Decision.REJECTED),
            step(2, 1, Decision.PENDING));
    when(change.revision()).thenReturn(2);

    assertEquals(List.of(State.CURRENT), states(TimelineStep.of(change)));
  }

  @Test
  void noStepIsCurrentOutsideTheApproval() {
    assertEquals(
        List.of(State.WAITING),
        states(TimelineStep.of(change(ChangeStatus.CANCELLED, step(1, 1, Decision.PENDING)))));
    assertEquals(
        List.of(State.WAITING),
        states(TimelineStep.preview(List.of(step(1, 1, Decision.PENDING)))));
  }

  private static List<State> states(List<TimelineStep> steps) {
    return steps.stream().map(TimelineStep::state).toList();
  }

  private static ChangeDetail change(ChangeStatus status, ApprovalStepResponse... steps) {
    ChangeDetail change = mock(ChangeDetail.class);
    when(change.status()).thenReturn(status);
    when(change.revision()).thenReturn(1);
    when(change.approvalSteps()).thenReturn(List.of(steps));
    return change;
  }

  private static ApprovalStepResponse step(int revision, int order, Decision decision) {
    return new ApprovalStepResponse(
        null,
        revision,
        order,
        Role.MANAGER,
        new UserRef(2L, "mgr1", "Burak Demir"),
        null,
        false,
        decision,
        null,
        decision == Decision.PENDING ? null : DECIDED,
        false);
  }
}
