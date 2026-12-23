package com.muhurdar.web;

import com.muhurdar.dto.SodRuleCreateRequest;
import com.muhurdar.dto.SodRuleResponse;
import com.muhurdar.service.SodRuleService;
import com.muhurdar.service.TargetSystemService;
import jakarta.servlet.http.HttpServletResponse;
import java.util.Map;
import java.util.Optional;
import org.springframework.stereotype.Controller;
import org.springframework.ui.Model;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.ModelAttribute;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.servlet.mvc.support.RedirectAttributes;

/** Segregation of duties rules (docs/05, screen 12). */
@Controller
@RequestMapping("/admin/sod-rules")
public class SodRuleAdminController {

  private static final String REDIRECT_TO_LIST = "redirect:/admin/sod-rules";

  static final FormTexts TEXTS =
      new FormTexts(
          Map.of(
              "permissionAId", "sod.error.permission",
              "permissionBId", "sod.error.permission",
              "permissionBId.DUPLICATE", "sod.error.duplicate",
              "permissionBId.SAME_PERMISSION", "sod.error.same",
              "description", "sod.error.description"),
          Map.of());

  private final SodRuleService sodRuleService;
  private final TargetSystemService targetSystemService;
  private final FormHandler formHandler;

  public SodRuleAdminController(
      SodRuleService sodRuleService,
      TargetSystemService targetSystemService,
      FormHandler formHandler) {
    this.sodRuleService = sodRuleService;
    this.targetSystemService = targetSystemService;
    this.formHandler = formHandler;
  }

  @GetMapping
  public String list(Model model) {
    return listView(model, new SodRuleCreateRequest(null, null, null));
  }

  @PostMapping
  public String create(
      @ModelAttribute("form") SodRuleCreateRequest form,
      Model model,
      HttpServletResponse response,
      RedirectAttributes redirect) {
    Optional<SodRuleResponse> created =
        formHandler.submit(() -> sodRuleService.create(form), TEXTS, model, response, form);
    if (created.isEmpty()) {
      return listView(model, form);
    }
    redirect.addFlashAttribute("savedRule", created.get());
    return REDIRECT_TO_LIST;
  }

  @PostMapping("/{id}/delete")
  public String delete(@PathVariable Long id, RedirectAttributes redirect) {
    redirect.addFlashAttribute("deletedRule", sodRuleService.delete(id));
    return REDIRECT_TO_LIST;
  }

  private String listView(Model model, SodRuleCreateRequest form) {
    model.addAttribute("rules", sodRuleService.list());
    model.addAttribute("systems", targetSystemService.list());
    model.addAttribute("form", form);
    return "admin/sod-rules";
  }
}
