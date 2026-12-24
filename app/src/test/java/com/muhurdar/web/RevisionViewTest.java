package com.muhurdar.web;

import static org.junit.jupiter.api.Assertions.assertAll;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import com.muhurdar.dto.ApprovalStepResponse;
import com.muhurdar.dto.ChangeDetail;
import com.muhurdar.dto.UserRef;
import com.muhurdar.model.ChangeStatus;
import com.muhurdar.model.Decision;
import java.time.OffsetDateTime;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.Test;

class RevisionViewTest {

  private static final OffsetDateTime TIME = OffsetDateTime.parse("2026-12-13T10:12:00+03:00");

  private final UserRef requester = mock(UserRef.class);
  private final UserRef approver = mock(UserRef.class);
  private final ChangeDetail change = mock(ChangeDetail.class);

  @Test
  void tellsWhatBecameOfEveryRevision() {
    when(change.revision()).thenReturn(4);
    when(change.status()).thenReturn(ChangeStatus.PENDING_APPROVAL);
    when(change.requester()).thenReturn(requester);
    ApprovalStepResponse rejection = step(1, Decision.REJECTED);
    when(rejection.decidedAt()).thenReturn(TIME);
    when(rejection.actedBy()).thenReturn(approver);
    when(rejection.comment()).thenReturn("Plan eksik");
    List<ApprovalStepResponse> steps =
        List.of(
            step(1, Decision.APPROVED),
            rejection,
            step(1, Decision.VOID),
            step(2, Decision.VOID),
            step(3, Decision.APPROVED),
            step(4, Decision.PENDING));
    when(change.approvalSteps()).thenReturn(steps);

    List<RevisionView> revisions =
        RevisionView.of(change, Map.of(1, TIME.minusHours(1), 2, TIME, 4, TIME.plusHours(1)));

    assertEquals(
        List.of(
            RevisionView.CURRENT,
            RevisionView.EDITED,
            RevisionView.RISK_RAISED,
            RevisionView.REJECTED),
        revisions.stream().map(RevisionView::messageKey).toList());
    assertEquals(List.of(4, 3, 2, 1), revisions.stream().map(RevisionView::number).toList());
    assertEquals(
        List.of(false, false, false, true),
        revisions.stream().map(RevisionView::comparable).toList(),
        "only two stored copies can be compared");
    assertAll(
        () -> assertEquals(TIME.plusHours(1), revisions.get(0).time()),
        () -> assertNull(revisions.get(1).time(), "without a copy the time is unknown"),
        () -> assertEquals(TIME, revisions.get(3).time()),
        () -> assertSame(approver, revisions.get(3).person()),
        () -> assertEquals("Plan eksik", revisions.get(3).comment()));
  }

  @Test
  void draftShowsWhenItWasSaved() {
    when(change.revision()).thenReturn(1);
    when(change.status()).thenReturn(ChangeStatus.DRAFT);
    when(change.requester()).thenReturn(requester);
    when(change.updatedAt()).thenReturn(TIME);

    assertEquals(
        List.of(new RevisionView(1, true, RevisionView.DRAFT, TIME, requester, null, false)),
        RevisionView.of(change, Map.of()));
  }

  private static ApprovalStepResponse step(int revision, Decision decision) {
    ApprovalStepResponse step = mock(ApprovalStepResponse.class);
    when(step.revision()).thenReturn(revision);
    when(step.decision()).thenReturn(decision);
    return step;
  }
}
