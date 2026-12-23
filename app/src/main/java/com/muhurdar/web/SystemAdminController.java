package com.muhurdar.web;

import com.muhurdar.core.exception.BusinessException;
import com.muhurdar.core.exception.ErrorCode;
import com.muhurdar.dto.PermissionCreateRequest;
import com.muhurdar.dto.PermissionRef;
import com.muhurdar.dto.SystemCreateRequest;
import com.muhurdar.dto.SystemResponse;
import com.muhurdar.service.TargetSystemService;
import jakarta.servlet.http.HttpServletResponse;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import org.springframework.stereotype.Controller;
import org.springframework.ui.Model;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.ModelAttribute;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.servlet.mvc.support.RedirectAttributes;

/** Target systems and the permissions of one of them (docs/05, screen 12). */
@Controller
@RequestMapping("/admin/systems")
public class SystemAdminController {

  private static final String FORM = "form";
  private static final String REDIRECT_TO_SYSTEM = "redirect:/admin/systems?system=";

  static final FormTexts SYSTEM_TEXTS =
      new FormTexts(
          Map.of(
              "name", "systems.error.name",
              "name.DUPLICATE", "systems.error.name_taken",
              "ownerId", "systems.error.owner",
              "riskLevel", "risk.error"),
          Map.of());

  static final FormTexts PERMISSION_TEXTS =
      new FormTexts(
          Map.of(
              "code", "permissions.error.code",
              "code.DUPLICATE", "permissions.error.code_taken",
              "riskLevel", "risk.error"),
          Map.of());

  private final TargetSystemService targetSystemService;
  private final FormHandler formHandler;

  public SystemAdminController(TargetSystemService targetSystemService, FormHandler formHandler) {
    this.targetSystemService = targetSystemService;
    this.formHandler = formHandler;
  }

  /** The list with the permissions of the chosen system, or of the first one. */
  @GetMapping
  public String list(@RequestParam(name = "system", required = false) Long id, Model model) {
    return listView(model, id, new PermissionCreateRequest(null, null));
  }

  @GetMapping("/new")
  public String newSystem(Model model) {
    return newSystemView(model, new SystemCreateRequest(null, null, null));
  }

  @PostMapping("/new")
  public String create(
      @ModelAttribute(FORM) SystemCreateRequest form,
      Model model,
      HttpServletResponse response,
      RedirectAttributes redirect) {
    Optional<SystemResponse> created =
        formHandler.submit(
            () -> targetSystemService.create(form), SYSTEM_TEXTS, model, response, form);
    if (created.isEmpty()) {
      return newSystemView(model, form);
    }
    redirect.addFlashAttribute("savedSystem", created.get().name());
    return REDIRECT_TO_SYSTEM + created.get().id();
  }

  @PostMapping("/{id}/permissions")
  public String definePermission(
      @PathVariable Long id,
      @ModelAttribute(FORM) PermissionCreateRequest form,
      Model model,
      HttpServletResponse response,
      RedirectAttributes redirect) {
    Optional<PermissionRef> defined =
        formHandler.submit(
            () -> targetSystemService.definePermission(id, form),
            PERMISSION_TEXTS,
            model,
            response,
            form);
    if (defined.isEmpty()) {
      return listView(model, id, form);
    }
    redirect.addFlashAttribute("savedPermission", defined.get().code());
    return REDIRECT_TO_SYSTEM + id + "#permissions";
  }

  private String newSystemView(Model model, SystemCreateRequest form) {
    model.addAttribute(FORM, form);
    model.addAttribute("owners", targetSystemService.ownerOptions());
    return "admin/system-form";
  }

  private String listView(Model model, Long selectedId, PermissionCreateRequest form) {
    List<SystemResponse> systems = targetSystemService.list();
    Optional<SystemResponse> selected =
        systems.stream()
            .filter(system -> selectedId == null || system.id().equals(selectedId))
            .findFirst();
    if (selectedId != null && selected.isEmpty()) {
      throw new BusinessException(ErrorCode.NOT_FOUND);
    }
    model.addAttribute("systems", systems);
    model.addAttribute("selected", selected.orElse(null));
    model.addAttribute(FORM, form);
    return "admin/systems";
  }
}
