package com.muhurdar.web;

import com.muhurdar.core.exception.ErrorCode;
import com.muhurdar.dto.PageResponse;
import com.muhurdar.dto.UserCreateRequest;
import com.muhurdar.dto.UserEditData;
import com.muhurdar.dto.UserRef;
import com.muhurdar.dto.UserResponse;
import com.muhurdar.dto.UserRolesRequest;
import com.muhurdar.dto.UserUpdateRequest;
import com.muhurdar.model.Role;
import com.muhurdar.service.UserAdminService;
import com.muhurdar.web.FormTexts.FieldText;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import java.util.Arrays;
import java.util.List;
import java.util.Map;
import org.springframework.data.domain.PageRequest;
import org.springframework.stereotype.Controller;
import org.springframework.ui.Model;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.ModelAttribute;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.servlet.mvc.support.RedirectAttributes;

/** User list for ADMIN, SECURITY and AUDITOR, and the user form for ADMIN. */
@Controller
@RequestMapping(UserAdminController.LIST_PATH)
public class UserAdminController {

  static final String LIST_PATH = "/admin/users";

  private static final int PAGE_SIZE = 20;
  private static final String LIST_VIEW = "admin/users";
  private static final String FORM_VIEW = "admin/user-form";
  private static final String FORM = "form";
  private static final String REDIRECT = "redirect:";

  private static final List<RoleOption> ROLE_OPTIONS =
      Arrays.stream(Role.values()).map(role -> new RoleOption(role, RoleView.of(role))).toList();

  static final FormTexts TEXTS =
      new FormTexts(
          Map.of(
              "fullName",
              "users.error.full_name",
              "username",
              "users.error.username",
              "password",
              "users.error.password",
              "managerId",
              "users.error.manager",
              "roles",
              "users.error.roles",
              "roles.LAST_ADMIN",
              "users.error.last_admin",
              "active",
              "users.error.last_admin",
              "locale",
              "users.error.locale"),
          Map.of(
              ErrorCode.MANAGER_CYCLE, new FieldText("managerId", "users.error.manager_cycle"),
              ErrorCode.USERNAME_TAKEN, new FieldText("username", "users.error.username_taken"),
              ErrorCode.WEAK_PASSWORD, new FieldText("password", "users.error.password_weak"),
              ErrorCode.ADMIN_SELF_APPROVER_ROLE,
                  new FieldText("roles", "users.error.self_approver")));

  /** A role to pick from, with its value and how it is shown. */
  public record RoleOption(Role value, RoleView view) {}

  private final UserAdminService userAdminService;
  private final FormHandler formHandler;

  public UserAdminController(UserAdminService userAdminService, FormHandler formHandler) {
    this.userAdminService = userAdminService;
    this.formHandler = formHandler;
  }

  @GetMapping
  public String list(
      @RequestParam(required = false) String q,
      @RequestParam(required = false) Role role,
      @RequestParam(required = false) Boolean active,
      @RequestParam(defaultValue = "0") int page,
      HttpServletRequest request,
      Model model) {
    UserListFilter filter = new UserListFilter(q, role, active);
    PageResponse<UserResponse> users =
        userAdminService.search(q, role, active, PageRequest.of(Math.max(page, 0), PAGE_SIZE));
    if (users.content().isEmpty() && users.totalElements() > 0) {
      return REDIRECT + PaginationView.urlOf(filter.listUrl(), users.totalPages() - 1);
    }
    model.addAttribute("filter", filter);
    model.addAttribute("filtered", filter.isSet());
    model.addAttribute("rows", users.content().stream().map(UserRow::of).toList());
    model.addAttribute("pagination", PaginationView.of(users, filter.listUrl()));
    model.addAttribute("roleOptions", ROLE_OPTIONS);
    model.addAttribute("canManage", request.isUserInRole(Role.ADMIN.name()));
    return LIST_VIEW;
  }

  @GetMapping("/new")
  public String newUser(Model model) {
    return newUserForm(model, UserForm.empty());
  }

  @PostMapping("/new")
  public String create(
      @ModelAttribute(FORM) UserForm form,
      Model model,
      HttpServletResponse response,
      RedirectAttributes redirect) {
    UserCreateRequest request = form.toCreateRequest();
    boolean active = !Boolean.FALSE.equals(form.active());
    return formHandler
        .submit(
            () -> userAdminService.create(request, active), TEXTS, model, response, form, request)
        .map(user -> saved(user, redirect))
        .orElseGet(() -> newUserForm(model, form));
  }

  @GetMapping("/{id}")
  public String edit(@PathVariable Long id, Model model) {
    UserEditData data = userAdminService.editData(id);
    return editForm(model, data, UserForm.of(data));
  }

  @PostMapping("/{id}")
  public String update(
      @PathVariable Long id,
      @ModelAttribute(FORM) UserForm form,
      Model model,
      HttpServletResponse response,
      RedirectAttributes redirect) {
    UserUpdateRequest request = form.toUpdateRequest();
    return formHandler
        .submit(
            () -> userAdminService.update(id, request, form.roles()),
            TEXTS,
            model,
            response,
            form,
            request,
            new UserRolesRequest(form.roles()))
        .map(user -> saved(user, redirect))
        .orElseGet(
            () -> {
              UserEditData data = userAdminService.editData(id);
              boolean demo = data.user().isDemo();
              return editForm(
                  model, data, demo ? UserForm.of(data) : form.withUnsentValuesOf(data));
            });
  }

  private static String saved(UserResponse user, RedirectAttributes redirect) {
    redirect.addFlashAttribute("savedName", user.fullName());
    return REDIRECT + LIST_PATH;
  }

  private String newUserForm(Model model, UserForm form) {
    return form(model, form, userAdminService.managerOptions(null));
  }

  private String editForm(Model model, UserEditData data, UserForm form) {
    model.addAttribute("user", data.user());
    return form(model, form, userAdminService.managerOptions(data.user().id()));
  }

  private static String form(Model model, UserForm form, List<UserRef> managers) {
    model.addAttribute(FORM, form.withManagerFrom(managers));
    model.addAttribute("managers", managers);
    model.addAttribute("roleOptions", ROLE_OPTIONS);
    return FORM_VIEW;
  }
}
