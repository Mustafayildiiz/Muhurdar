package com.muhurdar.web;

import com.muhurdar.core.exception.BusinessException;
import com.muhurdar.core.exception.ErrorCode;
import com.muhurdar.dto.AccessRevocationRequest;
import com.muhurdar.dto.ApprovalStepResponse;
import com.muhurdar.dto.AuditFilter;
import com.muhurdar.dto.AuditLogResponse;
import com.muhurdar.dto.CancelRequest;
import com.muhurdar.dto.ChangeAction;
import com.muhurdar.dto.ChangeDetail;
import com.muhurdar.dto.ChangeRevisionResponse;
import com.muhurdar.dto.ChangeSummary;
import com.muhurdar.dto.DecisionRequest;
import com.muhurdar.dto.PageResponse;
import com.muhurdar.dto.ResultRequest;
import com.muhurdar.dto.RiskRaiseRequest;
import com.muhurdar.dto.SystemChangeRequest;
import com.muhurdar.dto.UserPermissionResponse;
import com.muhurdar.model.ChangeStatus;
import com.muhurdar.model.ChangeType;
import com.muhurdar.model.Decision;
import com.muhurdar.model.Outcome;
import com.muhurdar.model.RiskLevel;
import com.muhurdar.service.AccessRevocationService;
import com.muhurdar.service.AuditService;
import com.muhurdar.service.ChangeLifecycleService;
import com.muhurdar.service.ChangeRevisionService;
import com.muhurdar.service.ChangeService;
import com.muhurdar.service.ChangeSubmissionService;
import com.muhurdar.service.PlanReviewService;
import com.muhurdar.service.RiskRaiseService;
import com.muhurdar.service.TargetSystemService;
import com.muhurdar.web.FormTexts.FieldText;
import jakarta.servlet.http.HttpServletResponse;
import java.time.OffsetDateTime;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.Map;
import java.util.function.Supplier;
import java.util.stream.Collectors;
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
  static final String NOT_SUBMITTED = "notSubmitted";

  /** What the page of a record shows beside its timeline. */
  public enum RecordTab {
    INFO,
    REVISIONS,
    AUDIT
  }

  private static final int PAGE_SIZE = 20;
  private static final String FORM = "form";
  private static final String FILTER = "filter";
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

  /** The page of a record submits both kinds. */
  private static final FormTexts SUBMIT_TEXTS = TEXTS.and(AccessRequestPageController.TEXTS);

  static final FormTexts RAISE_TEXTS =
      new FormTexts(
          Map.of("riskLevel", "risk.error", "comment", "approvals.error.comment"),
          Map.of(
              ErrorCode.RISK_DOWNGRADE_FORBIDDEN,
              new FieldText("riskLevel", "error.risk_downgrade_forbidden")));

  static final FormTexts RESULT_TEXTS =
      new FormTexts(
          Map.of(
              "outcome", "changes.error.outcome",
              "outcome.NOT_NULL", "changes.error.outcome",
              "resultNote", "changes.error.result_note",
              "resultNote.NOT_BLANK", "changes.error.result_missing"),
          Map.of());

  static final FormTexts REVOKE_TEXTS =
      new FormTexts(Map.of("reason", "access.error.reason"), Map.of());

  /** For actions without any input. */
  private static final FormTexts NO_TEXTS = new FormTexts(Map.of(), Map.of());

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
  private final ChangeLifecycleService lifecycleService;
  private final ChangeRevisionService revisionService;
  private final AccessRevocationService revocationService;
  private final AuditService auditService;
  private final PlanReviewService planReviewService;
  private final FormHandler formHandler;

  public ChangePageController(
      ChangeService changeService,
      ChangeSubmissionService submissionService,
      TargetSystemService targetSystemService,
      DecisionHandler decisionHandler,
      RiskRaiseService riskRaiseService,
      ChangeLifecycleService lifecycleService,
      ChangeRevisionService revisionService,
      AccessRevocationService revocationService,
      AuditService auditService,
      PlanReviewService planReviewService,
      FormHandler formHandler) {
    this.changeService = changeService;
    this.submissionService = submissionService;
    this.targetSystemService = targetSystemService;
    this.decisionHandler = decisionHandler;
    this.riskRaiseService = riskRaiseService;
    this.lifecycleService = lifecycleService;
    this.revisionService = revisionService;
    this.revocationService = revocationService;
    this.auditService = auditService;
    this.planReviewService = planReviewService;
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

  /** The record with the history of its revisions, and what differs between two of them. */
  @GetMapping("/{id}/revisions")
  public String revisions(
      @PathVariable Long id,
      @RequestParam(required = false) Integer from,
      @RequestParam(required = false) Integer to,
      Model model) {
    if (from != null && to != null) {
      model.addAttribute("from", from);
      model.addAttribute("to", to);
      model.addAttribute(
          "differences",
          revisionService.diff(id, from, to).stream().map(DifferenceRow::of).toList());
    }
    return detailView(model, id, RecordTab.REVISIONS);
  }

  /** The record with its audit events; the service lets only SECURITY and AUDITOR read them. */
  @GetMapping("/{id}/audit")
  public String audit(
      @PathVariable Long id, @RequestParam(defaultValue = "0") int page, Model model) {
    // First the record: an invisible one is not found, whoever asks.
    ChangeType type = changeService.detail(id).type();
    PageResponse<AuditLogResponse> events =
        auditService.search(AuditFilter.ofChange(id), AuditPageController.pageOf(page));
    String url = PATH + "/" + id + "/audit";
    if (events.content().isEmpty() && events.totalElements() > 0) {
      return REDIRECT + PaginationView.urlOf(url, events.totalPages() - 1);
    }
    model.addAttribute(
        "auditRows",
        events.content().stream().map(event -> ChangeAuditRow.of(event, type)).toList());
    model.addAttribute("pagination", PaginationView.of(events, url));
    return detailView(model, id, RecordTab.AUDIT);
  }

  /** Reached by reloading or changing the language after a refused action. */
  @GetMapping({
    "/{id}/submit",
    "/{id}/approve",
    "/{id}/reject",
    "/{id}/raise-risk",
    "/{id}/cancel",
    "/{id}/start",
    "/{id}/result",
    "/{id}/close",
    "/{id}/revoke"
  })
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
        .submit(() -> submissionService.submit(id, version), SUBMIT_TEXTS, model, response)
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
              if (isAboutAField(model) && model.getAttribute(RISK_RAISE) != null) {
                model.addAttribute("refusedRaise", request);
              }
              return view;
            });
  }

  @PostMapping("/{id}/cancel")
  public String cancel(
      @PathVariable Long id,
      @RequestParam Long version,
      Model model,
      HttpServletResponse response) {
    // The design has no field for a reason; only the API takes one.
    return act(
        id, () -> lifecycleService.cancel(id, new CancelRequest(version, null)), model, response);
  }

  @PostMapping("/{id}/start")
  public String start(
      @PathVariable Long id,
      @RequestParam Long version,
      Model model,
      HttpServletResponse response,
      RedirectAttributes redirect) {
    return act(
        id,
        () -> {
          ChangeDetail started = lifecycleService.start(id, version);
          redirect.addFlashAttribute("startedChange", started.displayNo());
          return started;
        },
        model,
        response);
  }

  @PostMapping("/{id}/result")
  public String result(
      @PathVariable Long id,
      @RequestParam Long version,
      @RequestParam(required = false) Outcome outcome,
      @RequestParam(required = false) String resultNote,
      Model model,
      HttpServletResponse response,
      RedirectAttributes redirect) {
    ResultRequest request =
        new ResultRequest(version, outcome, DecisionHandler.withPlainLines(resultNote));
    return formHandler
        .submit(
            () -> lifecycleService.recordResult(id, request),
            RESULT_TEXTS,
            model,
            response,
            request)
        .map(
            change -> {
              redirect.addFlashAttribute("implementedChange", change.displayNo());
              return REDIRECT + PATH + "/" + id;
            })
        .orElseGet(
            () -> {
              if (isAboutAField(model)) {
                model.addAttribute("refusedResult", request);
              }
              return detailView(model, id);
            });
  }

  @PostMapping("/{id}/close")
  public String close(
      @PathVariable Long id,
      @RequestParam Long version,
      Model model,
      HttpServletResponse response) {
    return act(id, () -> lifecycleService.close(id, version), model, response);
  }

  /** Revokes the permission that the record has granted, and goes to the record of that. */
  @PostMapping("/{id}/revoke")
  public String revoke(
      @PathVariable Long id,
      @RequestParam(required = false) String reason,
      Model model,
      HttpServletResponse response) {
    Long permissionId =
        revocationService
            .permissionOf(id)
            .map(UserPermissionResponse::id)
            .orElseThrow(() -> new BusinessException(ErrorCode.NOT_FOUND));
    AccessRevocationRequest request =
        new AccessRevocationRequest(permissionId, DecisionHandler.withPlainLines(reason));
    return formHandler
        .submit(() -> revocationService.revoke(request), REVOKE_TEXTS, model, response, request)
        .map(revoked -> REDIRECT + PATH + "/" + revoked.id())
        .orElseGet(
            () -> {
              if (isAboutAField(model)) {
                model.addAttribute("refusedRevocation", request);
              }
              return detailView(model, id);
            });
  }

  /** Runs an action without input; a refusal is shown on the page of the record. */
  private String act(
      Long id, Supplier<ChangeDetail> action, Model model, HttpServletResponse response) {
    return formHandler
        .submit(action, NO_TEXTS, model, response)
        .map(change -> REDIRECT + PATH + "/" + id)
        .orElseGet(() -> detailView(model, id));
  }

  private static boolean isAboutAField(Model model) {
    return !((Map<?, ?>) model.getAttribute(FormHandler.FIELD_ERRORS)).isEmpty();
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
    if (change.type() != ChangeType.SYSTEM_CHANGE) {
      return REDIRECT + AccessRequestPageController.PATH + "/" + id + "/edit";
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

  /** Goes to the page of a saved record, which then tells what has happened. */
  static String done(ChangeDetail change, boolean submitted, RedirectAttributes redirect) {
    String message = submitted ? "submittedChange" : "savedChange";
    if (change.status() == ChangeStatus.APPROVED) {
      // An approved record that was saved without a change keeps its approvals.
      message = "unchangedChange";
    }
    redirect.addFlashAttribute(message, change.displayNo());
    return REDIRECT + PATH + "/" + change.id();
  }

  private String detailView(Model model, Long id) {
    return detailView(model, id, RecordTab.INFO);
  }

  private String detailView(Model model, Long id, RecordTab tab) {
    boolean history = tab == RecordTab.REVISIONS;
    ChangeDetail change = changeService.detail(id);
    boolean draft = change.status() == ChangeStatus.DRAFT;
    model.addAttribute("change", change);
    model.addAttribute("status", ChangeLabel.of(change.status()));
    model.addAttribute("type", ChangeLabel.of(change.type()));
    model.addAttribute(
        "outcome", change.outcome() == null ? null : ChangeLabel.of(change.outcome()));
    model.addAttribute("draft", draft);
    model.addAttribute("actions", change.allowedActions().stream().map(Enum::name).toList());
    model.addAttribute("decision", DecisionTarget.of(change));
    if (change.allowedActions().contains(ChangeAction.RAISE_RISK)) {
      model.addAttribute(RISK_RAISE, riskRaiseService.outlook(id));
    }
    addPermission(model, change);
    model.addAttribute("securityStepAdded", hasAddedStep(change));
    model.addAttribute(
        "stepsVoided", RevisionView.firstStep(change, change.revision(), Decision.VOID) != null);
    int previous = change.revision() - 1;
    ApprovalStepResponse rejectedStep =
        draft ? RevisionView.firstStep(change, previous, Decision.REJECTED) : null;
    model.addAttribute("rejectedStep", rejectedStep);
    // Without a rejection only a raised risk makes a draft of a record that waits for approval.
    model.addAttribute(
        "returnedStep",
        draft && rejectedStep == null
            ? RevisionView.firstStep(change, previous, Decision.VOID)
            : null);
    model.addAttribute("tab", tab.name());
    Map<Integer, OffsetDateTime> submitted = submissionsOf(id);
    model.addAttribute("revisions", RevisionView.of(change, submitted));
    model.addAttribute("timeline", timelineOf(change, submitted, history));
    return "changes/detail";
  }

  /** What has become of the permission that the record has granted or revoked. */
  private void addPermission(Model model, ChangeDetail change) {
    boolean revocation = change.type() == ChangeType.ACCESS_REVOKE;
    model.addAttribute("revocation", revocation);
    if (change.accessRequest() == null) {
      return;
    }
    UserPermissionResponse permission = revocationService.permissionOf(change.id()).orElse(null);
    model.addAttribute("permission", permission);
    if (revocation && permission != null && permission.grantedByChangeId() != null) {
      model.addAttribute(
          "relatedRequest", ChangeType.ACCESS_REQUEST.displayNo(permission.grantedByChangeId()));
    }
  }

  private Map<Integer, OffsetDateTime> submissionsOf(Long id) {
    return revisionService.list(id).stream()
        .collect(
            Collectors.toMap(
                ChangeRevisionResponse::revision, ChangeRevisionResponse::submittedAt));
  }

  /** The steps of the present revision; the history also has the ones before it. */
  private List<TimelineGroup> timelineOf(
      ChangeDetail change, Map<Integer, OffsetDateTime> submitted, boolean history) {
    int present = change.revision();
    List<TimelineGroup> groups = new ArrayList<>();
    for (int revision = history ? 1 : present; revision < present; revision++) {
      groups.add(
          new TimelineGroup(
              revision,
              false,
              false,
              submitted.get(revision),
              TimelineStep.of(change, revision, submitted.get(revision))));
    }
    boolean draft = change.status() == ChangeStatus.DRAFT;
    groups.add(
        new TimelineGroup(
            present,
            true,
            draft,
            submitted.get(present),
            draft
                ? TimelineStep.preview(submissionService.previewChain(change.id()))
                : TimelineStep.of(change, present, submitted.get(present))));
    return groups;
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
    // About the texts in the form: they may differ from the stored ones, or not be stored at all.
    model.addAttribute(
        "planWarnings", planReviewService.warnings(form.steps(), form.backoutPlan()));
    return "changes/system-change-form";
  }
}
