package com.muhurdar.web;

import com.muhurdar.core.security.AuthenticatedUser;
import com.muhurdar.dto.AccessRevocationRequest;
import com.muhurdar.dto.AuditLogResponse;
import com.muhurdar.dto.ChangeSummary;
import com.muhurdar.dto.DashboardResponse;
import com.muhurdar.dto.UserPermissionResponse;
import com.muhurdar.model.ChangeStatus;
import com.muhurdar.model.Outcome;
import com.muhurdar.model.Role;
import com.muhurdar.service.AccessRevocationService;
import com.muhurdar.service.ChangeService;
import com.muhurdar.service.DashboardService;
import jakarta.servlet.http.HttpServletResponse;
import java.util.Collections;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.stereotype.Controller;
import org.springframework.ui.Model;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.servlet.mvc.support.RedirectAttributes;

/** Start page after login: the work and the numbers that the roles of the user are about. */
@Controller
public class DashboardController {

  private static final String REDIRECT_HOME = "redirect:/";

  /** An unfinished record of the user. */
  public record OpenRecord(ChangeSummary change, ChangeLabel status) {}

  /** Number of records with a status. */
  public record StatusCount(String slug, ChangeLabel label, long records) {}

  /**
   * Number of records with an outcome.
   *
   * @param percent length of the bar; the largest number has the full length
   */
  public record OutcomeBar(String slug, ChangeLabel label, long records, long percent) {}

  private final DashboardService dashboardService;
  private final ChangeService changeService;
  private final AccessRevocationService revocationService;
  private final FormHandler formHandler;

  public DashboardController(
      DashboardService dashboardService,
      ChangeService changeService,
      AccessRevocationService revocationService,
      FormHandler formHandler) {
    this.dashboardService = dashboardService;
    this.changeService = changeService;
    this.revocationService = revocationService;
    this.formHandler = formHandler;
  }

  @GetMapping("/")
  public String dashboard(@AuthenticationPrincipal AuthenticatedUser user, Model model) {
    return view(user, model);
  }

  /** Reached by reloading or changing the language after a refused revocation. */
  @GetMapping("/permissions/{id}/revoke")
  public String revoked(@PathVariable Long id) {
    return REDIRECT_HOME;
  }

  /** Revokes a permission of the list. Unlike its record, the permission always has an id. */
  @PostMapping("/permissions/{id}/revoke")
  public String revoke(
      @PathVariable Long id,
      @RequestParam(required = false) String reason,
      @AuthenticationPrincipal AuthenticatedUser user,
      Model model,
      HttpServletResponse response,
      RedirectAttributes redirect) {
    AccessRevocationRequest request =
        new AccessRevocationRequest(id, DecisionHandler.withPlainLines(reason));
    return formHandler
        .submit(
            () -> revocationService.revoke(request),
            ChangePageController.REVOKE_TEXTS,
            model,
            response,
            request)
        .map(
            revoked -> {
              // Not to the record: an administrator may not open it.
              redirect.addFlashAttribute(
                  "revokedPermission", revoked.accessRequest().permission().code());
              redirect.addFlashAttribute("revocationRecord", revoked.displayNo());
              return REDIRECT_HOME;
            })
        .orElseGet(
            () -> {
              if (model.getAttribute(FormHandler.FIELD_ERRORS) instanceof Map<?, ?> errors
                  && errors.containsKey("reason")) {
                model.addAttribute("refusedRevocation", request);
              }
              return view(user, model);
            });
  }

  private String view(AuthenticatedUser user, Model model) {
    DashboardResponse dashboard = dashboardService.overview();
    model.addAttribute("dashboard", dashboard);
    if (dashboard.pendingApprovals() != null) {
      model.addAttribute(
          "pendingRows",
          dashboard.pendingApprovals().content().stream()
              .map(ApprovalPageController.ApprovalRow::of)
              .toList());
      model.addAttribute(
          "proxyRows",
          dashboard.proxies().stream().map(DelegationPageController.DelegationRow::of).toList());
    }
    if (dashboard.openRecords() != null) {
      model.addAttribute(
          "openRows",
          dashboard.openRecords().content().stream()
              .map(change -> new OpenRecord(change, ChangeLabel.of(change.status())))
              .toList());
    }
    if (dashboard.expiringPermissions() != null) {
      addRevocation(dashboard.expiringPermissions(), model);
    }
    if (dashboard.byStatus() != null) {
      model.addAttribute("statusCounts", statusCounts(dashboard.byStatus()));
      model.addAttribute(
          "allRecords", !Collections.disjoint(user.roles(), List.of(Role.SECURITY, Role.AUDITOR)));
    }
    if (dashboard.recentAudit() != null) {
      model.addAttribute("outcomeBars", outcomeBars(dashboard.outcomeCounts()));
      model.addAttribute("auditRows", auditRows(dashboard.recentAudit()));
    }
    return "dashboard";
  }

  /** The dialog starts with the refused permission, or with any; the buttons fill it. */
  private static void addRevocation(List<UserPermissionResponse> permissions, Model model) {
    AccessRevocationRequest refused =
        (AccessRevocationRequest) model.getAttribute("refusedRevocation");
    UserPermissionResponse inDialog =
        permissions.stream()
            .filter(
                permission -> refused == null || permission.id().equals(refused.userPermissionId()))
            .findFirst()
            .orElse(null);
    model.addAttribute("dialogPermission", inDialog);
  }

  private static List<StatusCount> statusCounts(Map<ChangeStatus, Long> byStatus) {
    return byStatus.entrySet().stream()
        .map(
            count -> {
              ChangeLabel label = ChangeLabel.of(count.getKey());
              return new StatusCount(slugOf(label, "badge-status-"), label, count.getValue());
            })
        .toList();
  }

  static List<OutcomeBar> outcomeBars(Map<Outcome, Long> counts) {
    long largest = Math.max(1, Collections.max(counts.values()));
    return List.of(Outcome.SUCCESS, Outcome.PARTIAL, Outcome.FAILED_ROLLED_BACK).stream()
        .map(
            outcome -> {
              ChangeLabel label = ChangeLabel.of(outcome);
              long records = counts.get(outcome);
              return new OutcomeBar(
                  slugOf(label, "badge-outcome-"),
                  label,
                  records,
                  Math.round(100.0 * records / largest));
            })
        .toList();
  }

  private static String slugOf(ChangeLabel label, String prefix) {
    return label.style().substring(prefix.length());
  }

  private List<AuditRow> auditRows(List<AuditLogResponse> events) {
    Map<Long, String> numbers =
        changeService.displayNumbers(
            events.stream().map(AuditRow::changeIdOf).filter(Objects::nonNull).toList());
    return events.stream().map(event -> AuditRow.of(event, numbers)).toList();
  }
}
