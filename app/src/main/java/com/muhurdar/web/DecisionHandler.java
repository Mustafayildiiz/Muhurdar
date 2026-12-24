package com.muhurdar.web;

import com.muhurdar.core.exception.ErrorCode;
import com.muhurdar.dto.ChangeDetail;
import com.muhurdar.dto.DecisionRequest;
import com.muhurdar.service.ChangeDecisionService;
import com.muhurdar.web.FormTexts.FieldText;
import jakarta.servlet.http.HttpServletResponse;
import java.util.Map;
import java.util.Optional;
import org.springframework.stereotype.Component;
import org.springframework.ui.Model;
import org.springframework.web.servlet.mvc.support.RedirectAttributes;

/**
 * Takes the decisions from the dialogs that the inbox and the record share (fragments/decision).
 * The methods return the decided record, or empty when the page has to be shown again.
 */
@Component
public class DecisionHandler {

  private static final String COMMENT = "comment";

  static final FormTexts TEXTS =
      new FormTexts(
          Map.of(COMMENT, "approvals.error.comment"),
          Map.of(
              ErrorCode.REJECT_COMMENT_REQUIRED,
              new FieldText(COMMENT, "approvals.error.reason_missing")));

  /** A refused rejection, whose dialog opens again with its input. */
  public record Rejection(Long id, Long version, String comment) {}

  private final ChangeDecisionService decisionService;
  private final FormHandler formHandler;

  public DecisionHandler(ChangeDecisionService decisionService, FormHandler formHandler) {
    this.decisionService = decisionService;
    this.formHandler = formHandler;
  }

  Optional<ChangeDetail> approve(
      Long id,
      DecisionRequest input,
      Model model,
      HttpServletResponse response,
      RedirectAttributes redirect) {
    DecisionRequest request = withPlainLines(input);
    Optional<ChangeDetail> decided =
        formHandler.submit(
            () -> decisionService.approve(id, request), TEXTS, model, response, request);
    decided.ifPresent(change -> redirect.addFlashAttribute("approvedChange", change.displayNo()));
    return decided;
  }

  Optional<ChangeDetail> reject(
      Long id,
      DecisionRequest input,
      Model model,
      HttpServletResponse response,
      RedirectAttributes redirect) {
    DecisionRequest request = withPlainLines(input);
    Optional<ChangeDetail> decided =
        formHandler.submit(
            () -> decisionService.reject(id, request), TEXTS, model, response, request);
    decided.ifPresent(change -> redirect.addFlashAttribute("rejectedChange", change.displayNo()));
    if (model.getAttribute(FormHandler.FIELD_ERRORS) instanceof Map<?, ?> errors
        && errors.containsKey(COMMENT)) {
      model.addAttribute("rejection", new Rejection(id, request.version(), request.comment()));
    }
    return decided;
  }

  /** Browsers send two characters for a line break that the field has counted as one. */
  private static DecisionRequest withPlainLines(DecisionRequest input) {
    return new DecisionRequest(input.version(), withPlainLines(input.comment()));
  }

  static String withPlainLines(String comment) {
    return comment == null ? null : comment.replace("\r\n", "\n");
  }
}
