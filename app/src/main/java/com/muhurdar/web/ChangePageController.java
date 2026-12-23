package com.muhurdar.web;

import com.muhurdar.core.exception.ErrorCode;
import com.muhurdar.dto.ChangeAction;
import com.muhurdar.dto.ChangeDetail;
import com.muhurdar.dto.ChangeSummary;
import com.muhurdar.dto.PageResponse;
import com.muhurdar.dto.SystemChangeRequest;
import com.muhurdar.model.ChangeStatus;
import com.muhurdar.model.ChangeType;
import com.muhurdar.service.ChangeService;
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
          Map.of(
              "title", "changes.error.title",
              "description", "changes.error.description",
              "targetSystemId", "changes.error.system",
              "steps", "changes.error.steps",
              "backoutPlan", "changes.error.backout",
              "checklist", "changes.error.checklist",
              "plannedAt", "changes.error.planned",
              "riskLevel", "risk.error"),
          Map.of(
              ErrorCode.TARGET_SYSTEM_NOT_FOUND,
              new FieldText("targetSystemId", "changes.error.system"),
              ErrorCode.RISK_BELOW_FLOOR,
              new FieldText("riskLevel", "changes.error.risk_below_floor"),
              ErrorCode.PLANNED_AT_IN_PAST,
              new FieldText("plannedAt", "changes.error.planned_past")));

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
  private final TargetSystemService targetSystemService;
  private final FormHandler formHandler;

  public ChangePageController(
      ChangeService changeService,
      TargetSystemService targetSystemService,
      FormHandler formHandler) {
    this.changeService = changeService;
    this.targetSystemService = targetSystemService;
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
    ChangeDetail change = changeService.detail(id);
    model.addAttribute("change", change);
    model.addAttribute("status", ChangeLabel.of(change.status()));
    model.addAttribute("type", ChangeLabel.of(change.type()));
    model.addAttribute("canEdit", change.allowedActions().contains(ChangeAction.EDIT));
    return "changes/detail";
  }

  @GetMapping("/new")
  public String newSystemChange(Model model) {
    return formView(model, SystemChangeForm.empty());
  }

  @PostMapping("/new")
  public String create(
      @ModelAttribute(FORM) SystemChangeForm bound,
      @RequestParam MultiValueMap<String, String> parameters,
      Model model,
      HttpServletResponse response,
      RedirectAttributes redirect) {
    SystemChangeForm form = withChecklist(bound, parameters);
    SystemChangeRequest request = form.toRequest();
    return formHandler
        .submit(() -> changeService.createSystemChange(request), TEXTS, model, response, request)
        .map(change -> saved(change, redirect))
        .orElseGet(() -> formView(model, form));
  }

  @GetMapping("/{id}/edit")
  public String edit(@PathVariable Long id, Model model) {
    ChangeDetail change = changeService.detail(id);
    if (!change.allowedActions().contains(ChangeAction.EDIT)) {
      return REDIRECT + PATH + "/" + id;
    }
    model.addAttribute("change", change);
    return formView(model, SystemChangeForm.of(change));
  }

  @PostMapping("/{id}/edit")
  public String update(
      @PathVariable Long id,
      @ModelAttribute(FORM) SystemChangeForm bound,
      @RequestParam MultiValueMap<String, String> parameters,
      Model model,
      HttpServletResponse response,
      RedirectAttributes redirect) {
    SystemChangeForm form = withChecklist(bound, parameters);
    SystemChangeRequest request = form.toRequest();
    return formHandler
        .submit(
            () -> changeService.updateSystemChange(id, request), TEXTS, model, response, request)
        .map(change -> saved(change, redirect))
        .orElseGet(
            () -> {
              // The form keeps the version it was opened with, so a second try cannot overwrite
              // an edit made meanwhile.
              model.addAttribute("change", changeService.detail(id));
              return formView(model, form);
            });
  }

  private static SystemChangeForm withChecklist(
      SystemChangeForm form, MultiValueMap<String, String> parameters) {
    return form.withChecklist(parameters.get("checklist"), parameters.get("checklistItem"));
  }

  private static String saved(ChangeDetail change, RedirectAttributes redirect) {
    redirect.addFlashAttribute("savedChange", change.displayNo());
    return REDIRECT + PATH + "/" + change.id();
  }

  private String formView(Model model, SystemChangeForm form) {
    model.addAttribute(FORM, form);
    model.addAttribute("systems", targetSystemService.list());
    model.addAttribute("checklistSuggestions", CHECKLIST_SUGGESTIONS);
    return "changes/system-change-form";
  }
}
