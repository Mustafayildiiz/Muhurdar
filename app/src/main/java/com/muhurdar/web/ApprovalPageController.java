package com.muhurdar.web;

import com.muhurdar.dto.ChangeSummary;
import com.muhurdar.dto.DecisionRequest;
import com.muhurdar.dto.PageResponse;
import com.muhurdar.dto.PendingApproval;
import com.muhurdar.service.ChangeDecisionService;
import jakarta.servlet.http.HttpServletResponse;
import java.time.OffsetDateTime;
import java.util.List;
import org.springframework.data.domain.PageRequest;
import org.springframework.stereotype.Controller;
import org.springframework.ui.Model;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.servlet.mvc.support.RedirectAttributes;

/** Approval inbox with decisions right from its rows (docs/05, screen 07). */
@Controller
@RequestMapping(ApprovalPageController.PATH)
public class ApprovalPageController {

  static final String PATH = "/approvals";

  private static final int PAGE_SIZE = 20;
  private static final String REDIRECT = "redirect:";

  /**
   * A line of the inbox.
   *
   * @param waitingSince since when it has been the turn of this step
   * @param delegator whom the user stands in for; null for the user's own steps
   */
  public record ApprovalRow(
      ChangeSummary change,
      ChangeLabel type,
      DecisionTarget target,
      OffsetDateTime waitingSince,
      String delegator) {

    static ApprovalRow of(PendingApproval pending) {
      return new ApprovalRow(
          pending.change(),
          ChangeLabel.of(pending.change().type()),
          DecisionTarget.of(pending),
          pending.waitingSince(),
          pending.asDelegateFor() == null ? null : pending.asDelegateFor().fullName());
    }
  }

  private final ChangeDecisionService decisionService;
  private final DecisionHandler decisionHandler;

  public ApprovalPageController(
      ChangeDecisionService decisionService, DecisionHandler decisionHandler) {
    this.decisionService = decisionService;
    this.decisionHandler = decisionHandler;
  }

  @GetMapping
  public String list(@RequestParam(defaultValue = "0") int page, Model model) {
    return listView(model, page);
  }

  /** Reached by reloading or changing the language after a refused decision. */
  @GetMapping({"/{id}/approve", "/{id}/reject"})
  public String decided(@PathVariable Long id) {
    return REDIRECT + PATH;
  }

  @PostMapping("/{id}/approve")
  public String approve(
      @PathVariable Long id,
      @RequestParam Long version,
      @RequestParam(required = false) String comment,
      Model model,
      HttpServletResponse response,
      RedirectAttributes redirect) {
    return decisionHandler
        .approve(id, new DecisionRequest(version, comment), model, response, redirect)
        .map(change -> REDIRECT + PATH)
        .orElseGet(() -> listView(model, 0));
  }

  @PostMapping("/{id}/reject")
  public String reject(
      @PathVariable Long id,
      @RequestParam Long version,
      @RequestParam(required = false) String comment,
      Model model,
      HttpServletResponse response,
      RedirectAttributes redirect) {
    return decisionHandler
        .reject(id, new DecisionRequest(version, comment), model, response, redirect)
        .map(change -> REDIRECT + PATH)
        .orElseGet(() -> listView(model, 0));
  }

  private String listView(Model model, int page) {
    PageResponse<PendingApproval> pending =
        decisionService.pending(PageRequest.of(Math.max(page, 0), PAGE_SIZE));
    if (pending.content().isEmpty() && pending.totalElements() > 0) {
      return REDIRECT + PaginationView.urlOf(PATH, pending.totalPages() - 1);
    }
    List<ApprovalRow> rows = pending.content().stream().map(ApprovalRow::of).toList();
    List<ApprovalRow> delegated = rows.stream().filter(row -> row.delegator() != null).toList();
    List<String> delegators = delegated.stream().map(ApprovalRow::delegator).distinct().toList();
    model.addAttribute("ownRows", rows.stream().filter(row -> row.delegator() == null).toList());
    model.addAttribute("delegatedRows", delegated);
    model.addAttribute("onlyDelegator", delegators.size() == 1 ? delegators.getFirst() : null);
    // Several pages: the lines of this one say nothing about how many there are.
    model.addAttribute("complete", pending.totalPages() <= 1);
    model.addAttribute("pagination", PaginationView.of(pending, PATH));
    return "approvals/list";
  }
}
