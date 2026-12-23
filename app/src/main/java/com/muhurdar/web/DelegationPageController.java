package com.muhurdar.web;

import com.muhurdar.core.clock.ClockConfig;
import com.muhurdar.core.exception.ErrorCode;
import com.muhurdar.dto.DelegationRequest;
import com.muhurdar.dto.DelegationResponse;
import com.muhurdar.dto.DelegationStatus;
import com.muhurdar.dto.UserRef;
import com.muhurdar.model.Role;
import com.muhurdar.service.DelegationService;
import com.muhurdar.web.FormTexts.FieldText;
import jakarta.servlet.http.HttpServletResponse;
import java.time.Clock;
import java.time.LocalDateTime;
import java.time.temporal.ChronoUnit;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.stream.Collectors;
import org.springframework.stereotype.Controller;
import org.springframework.ui.Model;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.ModelAttribute;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.servlet.mvc.support.RedirectAttributes;

/** Delegations the user gave or received, and the dialog for a new one (docs/05, screen 08). */
@Controller
@RequestMapping(DelegationPageController.PATH)
public class DelegationPageController {

  static final String PATH = "/delegations";

  private static final String REDIRECT_TO_LIST = "redirect:" + PATH;
  private static final String TO_USER_ID = "toUserId";
  private static final String STARTS_AT = "startsAt";
  private static final String ENDS_AT = "endsAt";

  static final FormTexts TEXTS =
      new FormTexts(
          Map.of(
              TO_USER_ID,
              "delegations.error.delegate",
              "role",
              "delegations.error.role",
              STARTS_AT,
              "delegations.error.start",
              ENDS_AT,
              "delegations.error.end",
              ENDS_AT + ".NOT_AFTER_START",
              "delegations.error.end_before_start",
              ENDS_AT + ".IN_PAST",
              "delegations.error.end_past"),
          Map.of(
              ErrorCode.DELEGATION_SELF,
              new FieldText(TO_USER_ID, "error.delegation_self"),
              ErrorCode.DELEGATION_INVALID_ROLE,
              new FieldText(TO_USER_ID, "error.delegation_invalid_role"),
              ErrorCode.DELEGATION_TOO_LONG,
              new FieldText(ENDS_AT, "error.delegation_too_long"),
              ErrorCode.DELEGATION_OVERLAP,
              new FieldText(STARTS_AT, "error.delegation_overlap")));

  /** An approver role of the user and who else holds it. */
  public record RoleOption(Role value, RoleView view, List<UserRef> delegates) {}

  /** A line of the tables. */
  public record DelegationRow(DelegationResponse delegation, RoleView role) {

    static DelegationRow of(DelegationResponse delegation) {
      return new DelegationRow(delegation, RoleView.of(delegation.role()));
    }
  }

  private final DelegationService delegationService;
  private final FormHandler formHandler;
  private final Clock clock;

  public DelegationPageController(
      DelegationService delegationService, FormHandler formHandler, Clock clock) {
    this.delegationService = delegationService;
    this.formHandler = formHandler;
    this.clock = clock;
  }

  @GetMapping
  public String list(Model model) {
    return listView(model, emptyForm());
  }

  @PostMapping
  public String create(
      @ModelAttribute("form") DelegationForm form,
      Model model,
      HttpServletResponse response,
      RedirectAttributes redirect) {
    DelegationRequest request = form.toRequest();
    Optional<DelegationResponse> created =
        formHandler.submit(
            () -> delegationService.create(request), TEXTS, model, response, request);
    if (created.isEmpty()) {
      model.addAttribute("refused", true);
      return listView(model, form);
    }
    redirect.addFlashAttribute("createdFor", created.get().toUser().fullName());
    return REDIRECT_TO_LIST;
  }

  /** Reached by reloading or changing the language after a refused end. */
  @GetMapping("/{id}/end")
  public String ended(@PathVariable Long id) {
    return REDIRECT_TO_LIST;
  }

  @PostMapping("/{id}/end")
  public String end(
      @PathVariable Long id,
      Model model,
      HttpServletResponse response,
      RedirectAttributes redirect) {
    Optional<DelegationResponse> ended =
        formHandler.submit(() -> delegationService.end(id), TEXTS, model, response);
    if (ended.isEmpty()) {
      return listView(model, emptyForm());
    }
    redirect.addFlashAttribute("endedFor", ended.get().toUser().fullName());
    return REDIRECT_TO_LIST;
  }

  private DelegationForm emptyForm() {
    return DelegationForm.startingAt(
        LocalDateTime.now(clock.withZone(ClockConfig.ISTANBUL_ZONE))
            .truncatedTo(ChronoUnit.MINUTES));
  }

  private String listView(Model model, DelegationForm form) {
    Map<DelegationStatus, List<DelegationRow>> rows =
        delegationService.list(null, null).stream()
            .map(DelegationRow::of)
            .collect(Collectors.groupingBy(row -> row.delegation().status()));
    model.addAttribute("active", rows.getOrDefault(DelegationStatus.ACTIVE, List.of()));
    model.addAttribute("upcoming", rows.getOrDefault(DelegationStatus.UPCOMING, List.of()));
    model.addAttribute("expired", rows.getOrDefault(DelegationStatus.EXPIRED, List.of()));
    model.addAttribute(
        "roleOptions",
        delegationService.candidates().entrySet().stream()
            .map(
                entry ->
                    new RoleOption(entry.getKey(), RoleView.of(entry.getKey()), entry.getValue()))
            .toList());
    model.addAttribute("form", form);
    return "delegations/list";
  }
}
