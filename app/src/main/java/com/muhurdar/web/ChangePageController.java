package com.muhurdar.web;

import com.muhurdar.core.exception.ErrorCode;
import com.muhurdar.dto.ApprovalStepResponse;
import com.muhurdar.dto.ChangeAction;
import com.muhurdar.dto.ChangeDetail;
import com.muhurdar.dto.ChangeSummary;
import com.muhurdar.dto.DecisionRequest;
import com.muhurdar.dto.PageResponse;
import com.muhurdar.dto.RiskRaiseRequest;
import com.muhurdar.dto.SystemChangeRequest;
import com.muhurdar.model.ChangeStatus;
import com.muhurdar.model.ChangeType;
import com.muhurdar.model.Decision;
import com.muhurdar.model.RiskLevel;
import com.muhurdar.service.ChangeService;
import com.muhurdar.service.ChangeSubmissionService;
import com.muhurdar.service.RiskRaiseService;
import com.muhurdar.service.TargetSystemService;
import com.muhurdar.web.FormTexts.FieldText;
import jakarta.servlet.http.HttpServletResponse;
import java.util.Arrays;
import java.util.List;
import java.util.Map;
import org.springframework.data.domain.PageRequest;
import org.springframework.stereotype.Controller;
import org.springframework.ui.Model;
import org.springframework.util.MultiValueMap;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.ModelAttribute;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.servlet.mvc.support.RedirectAttributes;

/** Record list, record detail and the form of a system change (docs/05, screens 03, 04 and 06). */
@Controller
@RequestMapping(ChangePageController.PATH)
public class ChangePageController {

  static final String PATH = "/changes";

  private static final int PAGE_SIZE = 20;
  private static final String FORM = "form";
  private static final String FILTER = "filter";
  private static final String NOT_SUBMITTED = "notSubmitted";
  private static final String RISK_RAISE = "riskRaise";
  private static final String REDIRECT = "redirect:";

  private static final List<StatusOption> STATUS_OPTIONS =
      Arrays.stream(ChangeStatus.values())
          .map(status -> new StatusOption(status, ChangeLabel.of(status)))
          .toList();
  private static final List<TypeOption> TYPE_OPTIONS =
      Arrays.stream(ChangeType.values())
          .map(type -> new TypeOption(type, ChangeLabel.of(type)))
          .toList();

  /** Message keys of the checklist items the form suggests (Figma, screen 04). */
  static final List<String> CHECKLIST_SUGGESTIONS =
      List.of(
          "changes.checklist.backup", "changes.checklist.announced", "changes.checklist.rollback");

  static final FormTexts TEXTS =
      new FormTexts(
          Map.ofEntries(
              Map.entry("title", "changes.error.title"),
              Map.entry("description", "changes.error.description"),
              Map.entry("targetSystemId", "changes.error.system"),
              Map.entry("steps", "changes.error.steps"),
              Map.entry("steps.NOT_BLANK", "changes.error.steps_missing"),
              Map.entry("backoutPlan", "changes.error.backout"),
              Map.entry("backoutPlan.NOT_BLANK", "changes.error.backout_missing"),
              Map.entry("checklist", "changes.error.checklist"),
              Map.entry("checklist.NOT_EMPTY", "changes.error.checklist_missing"),
              Map.entry("plannedAt", "changes.error.planned"),
              Map.entry("riskLevel", "risk.error")),
          Map.of(
              ErrorCode.TARGET_SYSTEM_NOT_FOUND,
              new FieldText("targetSystemId", "changes.error.system"),
              ErrorCode.RISK_BELOW_FLOOR,
              new FieldText("riskLevel", "changes.error.risk_below_floor"),
              ErrorCode.PLANNED_AT_IN_PAST,
              new FieldText("plannedAt", "changes.error.planned_past")));

  static final FormTexts RAISE_TEXTS =
      new FormTexts(
          Map.of("riskLevel", "risk.error", "comment", "approvals.error.comment"),
          Map.of(
              ErrorCode.RISK_DOWNGRADE_FORBIDDEN,
              new FieldText("riskLevel", "error.risk_downgrade_forbidden")));

  /** A status to filter by, with its value and how it is shown. */
  public record StatusOption(ChangeStatus value, ChangeLabel label) {}

  /** A record type to filter by, with its value and how it is shown. */
  public record TypeOption(ChangeType value, ChangeLabel label) {}

  /** A line of the list. */
  public record ChangeRow(ChangeSummary change, ChangeLabel status, ChangeLabel type) {

    static ChangeRow of(ChangeSummary change) {
      return new ChangeRow(change, ChangeLabel.of(change.status()), ChangeLabel.of(change.type()));
    }
  }

  private final ChangeService changeService;
  private final ChangeSubmissionService submissionService;
  private final TargetSystemService targetSystemService;
  private final DecisionHandler decisionHandler;
  private final RiskRaiseService riskRaiseService;
  private final FormHandler formHandler;

  public ChangePageController(
      ChangeService changeService,
      ChangeSubmissionService submissionService,
      TargetSystemService targetSystemService,
      DecisionHandler decisionHandler,
      RiskRaiseService riskRaiseService,
      FormHandler formHandler) {
    this.changeService = changeService;
    this.submissionService = submissionService;
    this.targetSystemService = targetSystemService;
    this.decisionHandler = decisionHandler;
    this.riskRaiseService = riskRaiseService;
    this.formHandler = formHandler;
  }

  @GetMapping
  public String list(
      @ModelAttribute(FILTER) ChangeListFilter filter,
      @RequestParam(defaultValue = "0") int page,
      Model model) {
    PageResponse<ChangeSummary> changes =
        changeService.search(filter.toFilter(), PageRequest.of(Math.max(page, 0), PAGE_SIZE));
    if (changes.content().isEmpty() && changes.totalElements() > 0) {
      return REDIRECT + PaginationView.urlOf(filter.listUrl(), changes.totalPages() - 1);
    }
    model.addAttribute("filtered", filter.isSet());
    model.addAttribute("recordQuery", filter.q());
    model.addAttribute("rows", changes.content().stream().map(ChangeRow::of).toList());
    model.addAttribute("pagination", PaginationView.of(changes, filter.listUrl()));
    model.addAttribute("statusOptions", STATUS_OPTIONS);
    model.addAttribute("typeOptions", TYPE_OPTIONS);
    return "changes/list";
  }

  @GetMapping("/{id}")
  public String detail(@PathVariable Long id, Model model) {
    return detailView(model, id);
  }

  /** Reached by reloading or changing the language after a refused action. */
  @GetMapping({"/{id}/submit", "/{id}/approve", "/{id}/reject", "/{id}/raise-risk"})
  public String acted(@PathVariable Long id) {
    return REDIRECT + PATH + "/" + id;
  }

  @PostMapping("/{id}/submit")
  public String submit(
      @PathVariable Long id,
      @RequestParam Long version,
      Model model,
      HttpServletResponse response,
      RedirectAttributes redirect) {
    return formHandler
        .submit(() -> submissionService.submit(id, version), TEXTS, model, response)
        .map(change -> done(change, true, redirect))
        .orElseGet(
            () -> {
              model.addAttribute(NOT_SUBMITTED, true);
              return detailView(model, id);
            });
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
        .map(change -> REDIRECT + PATH + "/" + id)
        .orElseGet(() -> detailView(model, id));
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
        .map(change -> REDIRECT + PATH + "/" + id)
        .orElseGet(() -> detailView(model, id));
  }

  @PostMapping("/{id}/raise-risk")
  public String raiseRisk(
      @PathVariable Long id,
      @RequestParam Long version,
      @RequestParam(required = false) RiskLevel riskLevel,
      @RequestParam(required = false) String comment,
      Model model,
      HttpServletResponse response,
      RedirectAttributes redirect) {
    RiskRaiseRequest request =
        new RiskRaiseRequest(version, riskLevel, DecisionHandler.withPlainLines(comment));
    return formHandler
        .submit(() -> riskRaiseService.raise(id, request), RAISE_TEXTS, model, response, request)
        .map(
            change -> {
              redirect.addFlashAttribute("raisedChange", change.displayNo());
              return REDIRECT + PATH + "/" + id;
            })
        .orElseGet(
            () -> {
              String view = detailView(model, id);
              boolean aboutAField =
                  !((Map<?, ?>) model.getAttribute(FormHandler.FIELD_ERRORS)).isEmpty();
              if (aboutAField && model.getAttribute(RISK_RAISE) != null) {
                model.addAttribute("refusedRaise", request);
              }
              return view;
            });
  }

  @GetMapping("/new")
  public String newSystemChange(Model model) {
    return formView(model, SystemChangeForm.empty());
  }

  @PostMapping("/new")
  public String create(
      @ModelAttribute(FORM) SystemChangeForm bound,
      @RequestParam(defaultValue = "false") boolean andSubmit,
      @RequestParam MultiValueMap<String, String> parameters,
      Model model,
      HttpServletResponse response,
      RedirectAttributes redirect) {
    SystemChangeForm form = withChecklist(bound, parameters);
    SystemChangeRequest request = form.toRequest();
    return formHandler
        .submit(
            () ->
                andSubmit
                    ? submissionService.createAndSubmit(request)
                    : changeService.createSystemChange(request),
            TEXTS,
            model,
            response,
            request)
        .map(change -> done(change, andSubmit, redirect))
        .orElseGet(
            () -> {
              model.addAttribute(NOT_SUBMITTED, andSubmit);
              return formView(model, form);
            });
  }

  @GetMapping("/{id}/edit")
  public String edit(@PathVariable Long id, Model model) {
    ChangeDetail change = changeService.detail(id);
    if (!change.allowedActions().contains(ChangeAction.EDIT)) {
      return REDIRECT + PATH + "/" + id;
    }
    addEdited(model, change);
    return formView(model, SystemChangeForm.of(change));
  }

  @PostMapping("/{id}/edit")
  public String update(
      @PathVariable Long id,
      @ModelAttribute(FORM) SystemChangeForm bound,
      @RequestParam(defaultValue = "false") boolean andSubmit,
      @RequestParam MultiValueMap<String, String> parameters,
      Model model,
      HttpServletResponse response,
      RedirectAttributes redirect) {
    SystemChangeForm form = withChecklist(bound, parameters);
    SystemChangeRequest request = form.toRequest();
    return formHandler
        .submit(
            () ->
                andSubmit
                    ? submissionService.updateAndSubmit(id, request)
                    : changeService.updateSystemChange(id, request),
            TEXTS,
            model,
            response,
            request)
        .map(change -> done(change, andSubmit, redirect))
        .orElseGet(
            () -> {
              // The form keeps the version it was opened with, so a second try cannot overwrite
              // an edit made meanwhile.
              addEdited(model, changeService.detail(id));
              model.addAttribute(NOT_SUBMITTED, andSubmit);
              return formView(model, form);
            });
  }

  private void addEdited(Model model, ChangeDetail change) {
    model.addAttribute("change", change);
    model.addAttribute("raisedFloor", changeService.raisedRiskFloor(change.id()).orElse(null));
  }

  private static SystemChangeForm withChecklist(
      SystemChangeForm form, MultiValueMap<String, String> parameters) {
    return form.withChecklist(parameters.get("checklist"), parameters.get("checklistItem"));
  }

  private static String done(ChangeDetail change, boolean submitted, RedirectAttributes redirect) {
    redirect.addFlashAttribute(submitted ? "submittedChange" : "savedChange", change.displayNo());
    return REDIRECT + PATH + "/" + change.id();
  }

  private String detailView(Model model, Long id) {
    ChangeDetail change = changeService.detail(id);
    boolean draft = change.status() == ChangeStatus.DRAFT;
    model.addAttribute("change", change);
    model.addAttribute("status", ChangeLabel.of(change.status()));
    model.addAttribute("type", ChangeLabel.of(change.type()));
    model.addAttribute("draft", draft);
    model.addAttribute("canEdit", change.allowedActions().contains(ChangeAction.EDIT));
    model.addAttribute("canSubmit", change.allowedActions().contains(ChangeAction.SUBMIT));
    model.addAttribute("decision", DecisionTarget.of(change));
    if (change.allowedActions().contains(ChangeAction.RAISE_RISK)) {
      model.addAttribute(RISK_RAISE, riskRaiseService.outlook(id));
    }
    model.addAttribute("securityStepAdded", hasAddedStep(change));
    ApprovalStepResponse rejectedStep = draft ? firstStepBefore(change, Decision.REJECTED) : null;
    model.addAttribute("rejectedStep", rejectedStep);
    // Without a rejection only a raised risk makes a draft of a record that waits for approval.
    model.addAttribute(
        "returnedStep",
        draft && rejectedStep == null ? firstStepBefore(change, Decision.VOID) : null);
    model.addAttribute(
        "steps",
        draft ? TimelineStep.preview(submissionService.previewChain(id)) : TimelineStep.of(change));
    return "changes/detail";
  }

  /** The first step of the revision before this one with the decision; null when there is none. */
  private static ApprovalStepResponse firstStepBefore(ChangeDetail change, Decision decision) {
    return change.approvalSteps().stream()
        .filter(step -> step.revision() == change.revision() - 1)
        .filter(step -> step.decision() == decision)
        .findFirst()
        .orElse(null);
  }

  /** Whether the present chain has got a security step because the risk was raised. */
  private static boolean hasAddedStep(ChangeDetail change) {
    return change.status() == ChangeStatus.PENDING_APPROVAL
        && change.approvalSteps().stream()
            .anyMatch(step -> step.revision() == change.revision() && step.addedByRiskRaise());
  }

  private String formView(Model model, SystemChangeForm form) {
    model.addAttribute(FORM, form);
    model.addAttribute("systems", targetSystemService.list());
    model.addAttribute("checklistSuggestions", CHECKLIST_SUGGESTIONS);
    return "changes/system-change-form";
  }
}
