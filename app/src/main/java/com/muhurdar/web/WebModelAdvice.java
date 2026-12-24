package com.muhurdar.web;

import com.muhurdar.core.exception.BusinessException;
import com.muhurdar.core.exception.ErrorCode;
import com.muhurdar.core.security.AuthenticatedUser;
import com.muhurdar.dto.UserProfileResponse;
import com.muhurdar.model.Theme;
import com.muhurdar.service.ChangeDecisionService;
import com.muhurdar.service.NotificationService;
import com.muhurdar.service.UserService;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import java.io.IOException;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import org.springframework.data.domain.PageRequest;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.security.web.authentication.logout.SecurityContextLogoutHandler;
import org.springframework.web.bind.annotation.ControllerAdvice;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.ModelAttribute;
import org.springframework.web.servlet.ModelAndView;

/** Gives every page its theme and the application shell, and maps business errors to pages. */
@ControllerAdvice(basePackageClasses = WebModelAdvice.class)
public class WebModelAdvice {

  static final String THEME_ATTRIBUTE = "theme";

  private final ThemeResolver themeResolver;
  private final UserService userService;
  private final ChangeDecisionService decisionService;
  private final NotificationService notificationService;

  public WebModelAdvice(
      ThemeResolver themeResolver,
      UserService userService,
      ChangeDecisionService decisionService,
      NotificationService notificationService) {
    this.themeResolver = themeResolver;
    this.userService = userService;
    this.decisionService = decisionService;
    this.notificationService = notificationService;
  }

  /** Lower case name of a theme as used by cookies, templates and scripts. */
  static String themeName(Theme theme) {
    return theme.name().toLowerCase(Locale.ROOT);
  }

  @ModelAttribute(THEME_ATTRIBUTE)
  public String theme(HttpServletRequest request) {
    return themeName(themeResolver.resolve(request));
  }

  /** The shell of the signed-in user, or null on pages opened anonymously. */
  @ModelAttribute("shell")
  public ShellView shell(@AuthenticationPrincipal AuthenticatedUser user, Locale locale) {
    if (user == null) {
      return null;
    }
    UserProfileResponse profile = userService.currentProfile();
    boolean approver = NavigationItem.APPROVALS.isVisibleTo(profile.roles());
    List<NotificationRow> latest =
        notificationService
            .items(PageRequest.of(0, NotificationBell.LATEST), locale)
            .content()
            .stream()
            .map(NotificationRow::of)
            .toList();
    return ShellView.of(
        profile,
        approver ? decisionService.pendingCount() : 0,
        new NotificationBell(notificationService.unreadCount(), latest));
  }

  /** Pages read the errors of their fields from here; a rejected form replaces it. */
  @ModelAttribute(FormHandler.FIELD_ERRORS)
  public Map<String, String> fieldErrors() {
    return Map.of();
  }

  /**
   * A session whose user was deactivated or no longer exists (nightly demo reset) ends at the login
   * page; every other business error shows the error page of its status.
   */
  @ExceptionHandler(BusinessException.class)
  public ModelAndView businessError(
      BusinessException exception, HttpServletRequest request, HttpServletResponse response)
      throws IOException {
    ErrorCode errorCode = exception.getErrorCode();
    if (errorCode == ErrorCode.USER_INACTIVE || errorCode == ErrorCode.UNAUTHENTICATED) {
      new SecurityContextLogoutHandler().logout(request, response, null);
      response.sendRedirect(
          request.getContextPath()
              + (errorCode == ErrorCode.USER_INACTIVE ? "/login?error=user_inactive" : "/login"));
    } else {
      response.sendError(errorCode.getHttpStatus().value());
    }
    return null;
  }
}
