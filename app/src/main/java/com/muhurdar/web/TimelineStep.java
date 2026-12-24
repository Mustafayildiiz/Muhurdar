package com.muhurdar.web;

import com.muhurdar.dto.ApprovalStepResponse;
import com.muhurdar.dto.ChangeAction;
import com.muhurdar.dto.ChangeDetail;
import com.muhurdar.dto.UserRef;
import com.muhurdar.model.ChangeStatus;
import com.muhurdar.model.Decision;
import java.time.OffsetDateTime;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

/**
 * A step of the approval timeline.
 *
 * @param time when the step was decided or voided, or since when it has been waiting for its
 *     decision; null when that is unknown
 * @param delegate who decided in place of the approver; null when nobody did
 * @param addedByRiskRaise whether the step joined the chain only when the risk became HIGH
 * @param yours whether the step waits for the user who looks at it, as the approver or a delegate
 */
public record TimelineStep(
    int order,
    RoleView role,
    UserRef approver,
    State state,
    OffsetDateTime time,
    String delegate,
    String comment,
    boolean addedByRiskRaise,
    boolean yours) {

  /** How a step is shown: icon, colours and text (Figma, approval-step). */
  public enum State {
    APPROVED("check"),
    CURRENT("clock"),
    WAITING("circle"),
    REJECTED("x"),
    VOID("ban");

    private final String icon;

    State(String icon) {
      this.icon = icon;
    }

    public String getIcon() {
      return icon;
    }

    public String getStyle() {
      return "md-step-" + slug();
    }

    public String getMessageKey() {
      return "changes.step." + slug();
    }

    private String slug() {
      return name().toLowerCase(Locale.ROOT);
    }
  }

  /**
   * The steps of a revision; only one of the present revision can have its turn (R4).
   *
   * @param submittedAt since when the first step has been waiting; null when that is unknown
   */
  static List<TimelineStep> of(ChangeDetail change, int revision, OffsetDateTime submittedAt) {
    List<TimelineStep> steps = new ArrayList<>();
    boolean turnTaken =
        change.status() != ChangeStatus.PENDING_APPROVAL || revision != change.revision();
    OffsetDateTime previousDecision = submittedAt;
    for (ApprovalStepResponse step : change.approvalSteps()) {
      if (step.revision() != revision) {
        continue;
      }
      if (step.decision() == Decision.PENDING && !turnTaken) {
        boolean yours = change.allowedActions().contains(ChangeAction.APPROVE);
        steps.add(of(step, State.CURRENT, previousDecision, yours));
        turnTaken = true;
      } else {
        steps.add(of(step, stateOf(step.decision()), step.decidedAt(), false));
      }
      previousDecision = step.decidedAt();
    }
    return steps;
  }

  /** The steps a draft would get; none of them has started. */
  static List<TimelineStep> preview(List<ApprovalStepResponse> steps) {
    return steps.stream().map(step -> of(step, State.WAITING, null, false)).toList();
  }

  private static TimelineStep of(
      ApprovalStepResponse step, State state, OffsetDateTime time, boolean yours) {
    return new TimelineStep(
        step.stepOrder(),
        RoleView.of(step.requiredRole()),
        step.approver(),
        state,
        time,
        step.actedAsDelegate() ? step.actedBy().fullName() : null,
        step.comment(),
        step.addedByRiskRaise(),
        yours);
  }

  private static State stateOf(Decision decision) {
    return switch (decision) {
      case PENDING -> State.WAITING;
      case APPROVED -> State.APPROVED;
      case REJECTED -> State.REJECTED;
      case VOID -> State.VOID;
    };
  }
}
