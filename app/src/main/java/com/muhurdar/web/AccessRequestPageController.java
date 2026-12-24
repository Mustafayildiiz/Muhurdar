package com.muhurdar.web;

import com.muhurdar.core.exception.BusinessException;
import com.muhurdar.core.exception.ErrorCode;
import com.muhurdar.dto.AccessRequestPreview;
import com.muhurdar.dto.AccessRequestRequest;
import com.muhurdar.dto.AccessRequestResponse;
import com.muhurdar.dto.ChangeAction;
import com.muhurdar.dto.ChangeDetail;
import com.muhurdar.dto.PermissionRef;
import com.muhurdar.dto.SystemResponse;
import com.muhurdar.dto.UserRef;
import com.muhurdar.model.ChangeType;
import com.muhurdar.model.RiskLevel;
import com.muhurdar.service.AccessDurationPolicy;
import com.muhurdar.service.AccessRequestService;
import com.muhurdar.service.ChangeService;
import com.muhurdar.service.ChangeSubmissionService;
import com.muhurdar.service.TargetSystemService;
import com.muhurdar.web.FormTexts.FieldText;
import jakarta.servlet.http.HttpServletResponse;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import org.springframework.stereotype.Controller;
import org.springframework.ui.Model;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.ModelAttribute;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.servlet.mvc.support.RedirectAttributes;

/**
 * Form of an access request (docs/05, screen 05). Everything else about the record is on the pages
 * of {@link ChangePageController}.
 */
@Controller
@RequestMapping(AccessRequestPageController.PATH)
public class AccessRequestPageController {

  static final String PATH = "/access-requests";

  static final FormTexts TEXTS =
      new FormTexts(
          Map.ofEntries(
              Map.entry("targetUserId", "access.error.target"),
              Map.entry("permissionId", "access.error.permission"),
              Map.entry("validUntil", "access.error.duration"),
              Map.entry("validUntil.NOT_IN_FUTURE", "access.error.duration_over"),
              Map.entry("riskLevel", "risk.error"),
              Map.entry("reason", "access.error.reason")),
          Map.of(
              ErrorCode.PERMISSION_NOT_FOUND,
              new FieldText("permissionId", "access.error.permission"),
              ErrorCode.DURATION_LIMIT_EXCEEDED,
              new FieldText("validUntil", "access.error.duration_limit"),
              ErrorCode.RISK_BELOW_FLOOR,
              new FieldText("riskLevel", "changes.error.risk_below_floor")));

  /** Periods the form offers with one click (Figma, duration-picker). */
  private static final List<Integer> QUICK_DAYS =
      List.of(7, AccessDurationPolicy.MAX_DAYS_HIGH_RISK, AccessDurationPolicy.MAX_DAYS);

  private static final int TITLE_LENGTH = 150;
  private static final String FORM = "form";
  private static final String REDIRECT = "redirect:";

  private final AccessRequestService accessRequestService;
  private final ChangeService changeService;
  private final ChangeSubmissionService submissionService;
  private final TargetSystemService targetSystemService;
  private final AccessDurationPolicy durationPolicy;
  private final FormHandler formHandler;

  public AccessRequestPageController(
      AccessRequestService accessRequestService,
      ChangeService changeService,
      ChangeSubmissionService submissionService,
      TargetSystemService targetSystemService,
      AccessDurationPolicy durationPolicy,
      FormHandler formHandler) {
    this.accessRequestService = accessRequestService;
    this.changeService = changeService;
    this.submissionService = submissionService;
    this.targetSystemService = targetSystemService;
    this.durationPolicy = durationPolicy;
    this.formHandler = formHandler;
  }

  @GetMapping("/new")
  public String newAccessRequest(Model model) {
    return formView(model, AccessRequestForm.emptyFor(accessRequestService.self().id()));
  }

  @PostMapping("/new")
  public String create(
      @ModelAttribute(FORM) AccessRequestForm form,
      @RequestParam(defaultValue = "false") boolean andSubmit,
      Model model,
      HttpServletResponse response,
      RedirectAttributes redirect) {
    AccessRequestRequest request = toRequest(form, titleOf(form));
    return formHandler
        .submit(
            () ->
                andSubmit
                    ? submissionService.createAndSubmit(request)
                    : accessRequestService.create(request),
            TEXTS,
            model,
            response,
            request)
        .map(change -> ChangePageController.done(change, andSubmit, redirect))
        .orElseGet(
            () -> {
              model.addAttribute(ChangePageController.NOT_SUBMITTED, andSubmit);
              return formView(model, form);
            });
  }

  @GetMapping("/{id}/edit")
  public String edit(@PathVariable Long id, Model model) {
    ChangeDetail change = changeService.detail(id);
    if (change.type() != ChangeType.ACCESS_REQUEST
        || !change.allowedActions().contains(ChangeAction.EDIT)) {
      return REDIRECT + ChangePageController.PATH + "/" + id;
    }
    addEdited(model, change);
    return formView(
        model,
        AccessRequestForm.of(
            change, durationPolicy.daysUntil(change.accessRequest().validUntil())));
  }

  @PostMapping("/{id}/edit")
  public String update(
      @PathVariable Long id,
      @ModelAttribute(FORM) AccessRequestForm form,
      @RequestParam(defaultValue = "false") boolean andSubmit,
      Model model,
      HttpServletResponse response,
      RedirectAttributes redirect) {
    ChangeDetail stored = changeService.detail(id);
    if (stored.type() != ChangeType.ACCESS_REQUEST) {
      throw new BusinessException(ErrorCode.NOT_FOUND);
    }
    AccessRequestRequest request = toRequest(form, titleOf(form, stored));
    return formHandler
        .submit(
            () ->
                andSubmit
                    ? submissionService.updateAndSubmit(id, request)
                    : accessRequestService.update(id, request),
            TEXTS,
            model,
            response,
            request)
        .map(change -> ChangePageController.done(change, andSubmit, redirect))
        .orElseGet(
            () -> {
              // The form keeps the version it was opened with, so a second try cannot overwrite
              // an edit made meanwhile.
              addEdited(model, changeService.detail(id));
              model.addAttribute(ChangePageController.NOT_SUBMITTED, andSubmit);
              return formView(model, form);
            });
  }

  /** The parts of the form that depend on its input; the page fetches them after every choice. */
  @GetMapping("/preview")
  public String preview(
      @RequestParam(required = false) Long targetUserId,
      @RequestParam(required = false) Long permissionId,
      @RequestParam(required = false) RiskLevel riskLevel,
      Model model) {
    addPreview(model, targetUserId, permissionId, riskLevel);
    return "access-requests/preview :: parts";
  }

  private void addEdited(Model model, ChangeDetail change) {
    model.addAttribute("change", change);
    model.addAttribute("raisedFloor", changeService.raisedRiskFloor(change.id()).orElse(null));
  }

  private void addPreview(Model model, Long targetUserId, Long permissionId, RiskLevel riskLevel) {
    AccessRequestPreview preview =
        targetUserId == null || permissionId == null
            ? null
            : accessRequestService.preview(targetUserId, permissionId, riskLevel).orElse(null);
    model.addAttribute("preview", preview);
    if (preview != null) {
      model.addAttribute(
          "chain", new TimelineGroup(1, true, true, null, TimelineStep.preview(preview.chain())));
    }
  }

  private AccessRequestRequest toRequest(AccessRequestForm form, String title) {
    return form.toRequest(
        title, form.durationDays() == null ? null : durationPolicy.lastDayOf(form.durationDays()));
  }

  /** The screen has no field for a title, so the record is named after what it asks for. */
  private String titleOf(AccessRequestForm form) {
    String permission =
        targetSystemService.list().stream()
            .map(SystemResponse::permissions)
            .flatMap(List::stream)
            .filter(option -> option.id().equals(form.permissionId()))
            .map(PermissionRef::code)
            .findFirst()
            .orElse("?");
    String target =
        accessRequestService.targetOptions().stream()
            .filter(option -> option.id().equals(form.targetUserId()))
            .map(UserRef::fullName)
            .findFirst()
            .orElse("?");
    return titleOf(permission, target);
  }

  /** An edit keeps a title that somebody has written, which only the API allows. */
  private String titleOf(AccessRequestForm form, ChangeDetail stored) {
    AccessRequestResponse content = stored.accessRequest();
    String generated = titleOf(content.permission().code(), content.targetUser().fullName());
    return Objects.equals(stored.title(), generated) ? titleOf(form) : stored.title();
  }

  private static String titleOf(String permission, String target) {
    String title = permission + " · " + target;
    return title.length() > TITLE_LENGTH ? title.substring(0, TITLE_LENGTH).strip() : title;
  }

  private String formView(Model model, AccessRequestForm form) {
    model.addAttribute(FORM, form);
    model.addAttribute("targets", accessRequestService.targetOptions());
    model.addAttribute("systems", targetSystemService.list());
    model.addAttribute("quickDays", QUICK_DAYS);
    model.addAttribute("maxDays", AccessDurationPolicy.MAX_DAYS);
    model.addAttribute("maxDaysHighRisk", AccessDurationPolicy.MAX_DAYS_HIGH_RISK);
    addPreview(model, form.targetUserId(), form.permissionId(), form.riskLevel());
    return "access-requests/form";
  }
}
