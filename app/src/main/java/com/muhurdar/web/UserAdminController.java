package com.muhurdar.web;

import com.muhurdar.core.exception.BusinessException;
import com.muhurdar.core.exception.ErrorCode;
import com.muhurdar.core.exception.InvalidFieldException;
import com.muhurdar.core.exception.WebErrorMessageHelper;
import com.muhurdar.dto.PageResponse;
import com.muhurdar.dto.UserEditData;
import com.muhurdar.dto.UserRef;
import com.muhurdar.dto.UserResponse;
import com.muhurdar.model.Role;
import com.muhurdar.service.UserAdminService;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import jakarta.validation.ConstraintViolation;
import jakarta.validation.Validator;
import java.util.Arrays;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.function.Function;
import java.util.function.Supplier;
import java.util.stream.Stream;
import org.springframework.context.i18n.LocaleContextHolder;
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
  private static final String FIELD_ERRORS = "fieldErrors";
  private static final String REDIRECT = "redirect:";

  private static final List<RoleOption> ROLE_OPTIONS =
      Arrays.stream(Role.values()).map(role -> new RoleOption(role, RoleView.of(role))).toList();

  /** Message below a field for each field of the request that can be invalid. */
  static final Map<String, String> INVALID_FIELD_MESSAGES =
      Map.of(
          "fullName", "users.error.full_name",
          "username", "users.error.username",
          "password", "users.error.password",
          "managerId", "users.error.manager",
          "roles", "users.error.roles",
          "locale", "users.error.locale");

  /** A role to pick from, with its value and how it is shown. */
  public record RoleOption(Role value, RoleView view) {}

  private final UserAdminService userAdminService;
  private final WebErrorMessageHelper messageHelper;
  private final Validator validator;

  public UserAdminController(
      UserAdminService userAdminService, WebErrorMessageHelper messageHelper, Validator validator) {
    this.userAdminService = userAdminService;
    this.messageHelper = messageHelper;
    this.validator = validator;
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
    boolean active = !Boolean.FALSE.equals(form.active());
    return save(
        form,
        form.toCreateRequest(),
        request -> userAdminService.create(request, active),
        () -> newUserForm(model, form),
        model,
        response,
        redirect);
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
    return save(
        form,
        form.toUpdateRequest(),
        request -> userAdminService.update(id, request),
        () -> {
          UserEditData data = userAdminService.editData(id);
          boolean demo = data.user().isDemo();
          return editForm(model, data, demo ? UserForm.of(data) : form.withUnsentValuesOf(data));
        },
        model,
        response,
        redirect);
  }

  /** Saves the input, or shows the form again with the error and what the user typed. */
  private <T> String save(
      UserForm form,
      T request,
      Function<T, UserResponse> action,
      Supplier<String> formAgain,
      Model model,
      HttpServletResponse response,
      RedirectAttributes redirect) {
    Map<String, String> fieldErrors = new HashMap<>();
    ErrorCode errorCode;
    List<String> invalidFields =
        Stream.concat(validator.validate(form).stream(), validator.validate(request).stream())
            .map(UserAdminController::fieldOf)
            .toList();
    if (invalidFields.isEmpty()) {
      try {
        redirect.addFlashAttribute("savedName", action.apply(request).fullName());
        return REDIRECT + LIST_PATH;
      } catch (BusinessException exception) {
        errorCode = exception.getErrorCode();
        addFieldError(fieldErrors, exception);
      }
    } else {
      errorCode = ErrorCode.VALIDATION_FAILED;
      invalidFields.forEach(field -> addInvalidField(fieldErrors, field));
    }
    model.addAttribute(FIELD_ERRORS, fieldErrors);
    model.addAttribute(
        "apiError",
        new ApiErrorView(
            messageHelper.resolve(errorCode, LocaleContextHolder.getLocale()), errorCode.name()));
    response.setStatus(errorCode.getHttpStatus().value());
    return formAgain.get();
  }

  /** Marks the field an error belongs to; errors that do not concern the form are passed on. */
  private static void addFieldError(Map<String, String> fieldErrors, BusinessException exception) {
    switch (exception.getErrorCode()) {
      case MANAGER_CYCLE -> fieldErrors.put("managerId", "users.error.manager_cycle");
      case USERNAME_TAKEN -> fieldErrors.put("username", "users.error.username_taken");
      case WEAK_PASSWORD -> fieldErrors.put("password", "users.error.password_weak");
      case DEMO_ACCOUNT_LOCKED -> {
        // The form explains it in the notice about the locked account.
      }
      case VALIDATION_FAILED -> {
        if (exception instanceof InvalidFieldException invalid) {
          addInvalidField(fieldErrors, invalid.getFieldError().field());
        }
      }
      default -> throw exception;
    }
  }

  private static void addInvalidField(Map<String, String> fieldErrors, String field) {
    fieldErrors.put(field, INVALID_FIELD_MESSAGES.get(field));
  }

  private static String fieldOf(ConstraintViolation<?> violation) {
    return violation.getPropertyPath().iterator().next().getName();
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
    if (!model.containsAttribute(FIELD_ERRORS)) {
      model.addAttribute(FIELD_ERRORS, Map.of());
    }
    model.addAttribute("roleOptions", ROLE_OPTIONS);
    return FORM_VIEW;
  }
}
