package com.muhurdar.api;

import com.muhurdar.core.preference.PreferenceCookies;
import com.muhurdar.dto.LocaleUpdateRequest;
import com.muhurdar.dto.ThemeUpdateRequest;
import com.muhurdar.dto.UserProfileResponse;
import com.muhurdar.model.Theme;
import com.muhurdar.service.UserService;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import jakarta.validation.Valid;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PatchMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

/** User REST endpoints. */
@RestController
@RequestMapping("/api/users")
public class UserController {

  private final UserService userService;

  public UserController(UserService userService) {
    this.userService = userService;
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
