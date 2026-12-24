package com.muhurdar.api;

import com.muhurdar.core.preference.PreferenceCookies;
import com.muhurdar.dto.LocaleUpdateRequest;
import com.muhurdar.dto.PageResponse;
import com.muhurdar.dto.ThemeUpdateRequest;
import com.muhurdar.dto.UserCreateRequest;
import com.muhurdar.dto.UserPermissionResponse;
import com.muhurdar.dto.UserProfileResponse;
import com.muhurdar.dto.UserRef;
import com.muhurdar.dto.UserResponse;
import com.muhurdar.dto.UserRolesRequest;
import com.muhurdar.dto.UserUpdateRequest;
import com.muhurdar.model.Role;
import com.muhurdar.model.Theme;
import com.muhurdar.service.UserAdminService;
import com.muhurdar.service.UserPermissionService;
import com.muhurdar.service.UserService;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import jakarta.validation.Valid;
import java.util.List;
import org.springframework.data.domain.Pageable;
import org.springframework.data.web.PageableDefault;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PatchMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

/** User REST endpoints. */
@RestController
@RequestMapping("/api/users")
public class UserController {

  private final UserService userService;
  private final UserAdminService userAdminService;
  private final UserPermissionService userPermissionService;

  public UserController(
      UserService userService,
      UserAdminService userAdminService,
      UserPermissionService userPermissionService) {
    this.userService = userService;
    this.userAdminService = userAdminService;
    this.userPermissionService = userPermissionService;
  }

  @GetMapping
  public PageResponse<UserResponse> list(
      @RequestParam(required = false) String q,
      @RequestParam(required = false) Role role,
      @RequestParam(required = false) Boolean active,
      @PageableDefault(size = 20, sort = "fullName") Pageable pageable) {
    return userAdminService.search(q, role, active, pageable);
  }

  /** Active users for the pickers of the forms, at most ten. */
  @GetMapping("/lookup")
  public List<UserRef> lookup(@RequestParam(required = false) String q) {
    return userAdminService.lookup(q);
  }

  @PostMapping
  public ResponseEntity<UserResponse> create(@Valid @RequestBody UserCreateRequest body) {
    return ResponseEntity.status(HttpStatus.CREATED).body(userAdminService.create(body, true));
  }

  @PatchMapping("/{id}")
  public UserResponse update(@PathVariable Long id, @Valid @RequestBody UserUpdateRequest body) {
    return userAdminService.update(id, body);
  }

  @PostMapping("/{id}/roles")
  public UserResponse changeRoles(
      @PathVariable Long id, @Valid @RequestBody UserRolesRequest body) {
    return userAdminService.changeRoles(id, body.roles());
  }

  @GetMapping("/{id}/permissions")
  public List<UserPermissionResponse> permissions(
      @PathVariable Long id, @RequestParam(defaultValue = "false") boolean active) {
    return userPermissionService.list(id, active);
  }

  @GetMapping("/me")
  public UserProfileResponse me() {
    return userService.currentProfile();
  }

  @PatchMapping("/me/locale")
  public ResponseEntity<Void> changeLocale(
      @Valid @RequestBody LocaleUpdateRequest body,
      HttpServletRequest request,
      HttpServletResponse response) {
    userService.changeLocale(body.locale());
    PreferenceCookies.writeLocale(request, response, body.locale());
    return ResponseEntity.noContent().build();
  }

  @PatchMapping("/me/theme")
  public ResponseEntity<Void> changeTheme(
      @Valid @RequestBody ThemeUpdateRequest body,
      HttpServletRequest request,
      HttpServletResponse response) {
    Theme theme = Theme.valueOf(body.theme());
    userService.changeTheme(theme);
    PreferenceCookies.writeTheme(request, response, theme);
    return ResponseEntity.noContent().build();
  }
}
