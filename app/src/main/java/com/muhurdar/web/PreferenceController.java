package com.muhurdar.web;

import com.muhurdar.core.exception.BusinessException;
import com.muhurdar.core.preference.PreferenceCookies;
import com.muhurdar.core.preference.PreferenceLoginSuccessHandler;
import com.muhurdar.dto.LocaleUpdateRequest;
import com.muhurdar.dto.ThemeUpdateRequest;
import com.muhurdar.model.Theme;
import com.muhurdar.service.UserService;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import jakarta.validation.constraints.Pattern;
import java.io.IOException;
import java.net.URI;
import java.net.URISyntaxException;
import java.util.Locale;
import java.util.Objects;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.stereotype.Controller;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;

/**
 * Language and theme switches of the login page and the top bar. A signed-in user changes the
 * profile; the choice of an anonymous visitor is remembered in the session until the login.
 */
@Controller
@RequestMapping("/preferences")
public class PreferenceController {

  private final UserService userService;

  public PreferenceController(UserService userService) {
    this.userService = userService;
  }

  @PostMapping("/locale")
  public ResponseEntity<Void> changeLocale(
      @RequestParam @Pattern(regexp = LocaleUpdateRequest.ALLOWED_VALUES) String locale,
      HttpServletRequest request,
      HttpServletResponse response) {
    if (isSignedIn(request)) {
      userService.changeLocale(locale);
    } else {
      request.getSession().setAttribute(PreferenceLoginSuccessHandler.LOCALE_CHOICE, locale);
    }
    PreferenceCookies.writeLocale(request, response, locale);
    return backToReferer(request);
  }

  @PostMapping("/theme")
  public ResponseEntity<Void> changeTheme(
      @RequestParam
          @Pattern(
              regexp = ThemeUpdateRequest.ALLOWED_VALUES,
              flags = Pattern.Flag.CASE_INSENSITIVE)
          String theme,
      HttpServletRequest request,
      HttpServletResponse response) {
    Theme chosen = Theme.valueOf(theme.toUpperCase(Locale.ROOT));
    if (isSignedIn(request)) {
      userService.changeTheme(chosen);
    } else {
      request.getSession().setAttribute(PreferenceLoginSuccessHandler.THEME_CHOICE, chosen);
    }
    PreferenceCookies.writeTheme(request, response, chosen);
    return backToReferer(request);
  }

  /** For example a user who was deactivated while the session is still open. */
  @ExceptionHandler(BusinessException.class)
  public void handleBusiness(BusinessException exception, HttpServletResponse response)
      throws IOException {
    response.sendError(exception.getErrorCode().getHttpStatus().value());
  }

  private static boolean isSignedIn(HttpServletRequest request) {
    return request.getUserPrincipal() != null;
  }

  private static ResponseEntity<Void> backToReferer(HttpServletRequest request) {
    return ResponseEntity.status(HttpStatus.FOUND).location(returnTarget(request)).build();
  }

  /**
   * Path and query of a Referer of this site, otherwise the home page. A path starting with two
   * slashes would be read as another host, and the preference paths are no pages to return to.
   */
  static URI returnTarget(HttpServletRequest request) {
    String home = request.getContextPath() + "/";
    try {
      URI referer = new URI(Objects.toString(request.getHeader(HttpHeaders.REFERER), ""));
      if (isSameOrigin(referer, request)
          && referer.getRawPath().startsWith(home)
          && !referer.getRawPath().startsWith("//")
          && !referer.getPath().startsWith(home + "preferences")) {
        String query = referer.getRawQuery();
        return new URI(referer.getRawPath() + (query == null ? "" : "?" + query));
      }
    } catch (URISyntaxException exception) {
      // A malformed Referer is treated like a missing one.
      return URI.create(home);
    }
    return URI.create(home);
  }

  private static boolean isSameOrigin(URI uri, HttpServletRequest request) {
    return request.getScheme().equalsIgnoreCase(uri.getScheme())
        && request.getServerName().equalsIgnoreCase(uri.getHost())
        && request.getServerPort() == portOf(uri);
  }

  private static int portOf(URI uri) {
    if (uri.getPort() != -1) {
      return uri.getPort();
    }
    return "https".equalsIgnoreCase(uri.getScheme()) ? 443 : 80;
  }
}
