package com.muhurdar.core.preference;

import com.muhurdar.dto.UserPreferences;
import com.muhurdar.model.Theme;
import com.muhurdar.service.UserService;
import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import jakarta.servlet.http.HttpSession;
import java.io.IOException;
import org.springframework.security.core.Authentication;
import org.springframework.security.web.authentication.SavedRequestAwareAuthenticationSuccessHandler;

/**
 * Aligns profile and cookies after a web login: a choice made on the login page goes to the
 * profile, otherwise the profile value goes to the cookie. The choice is kept in the session,
 * because a cookie alone may be left over from an earlier visit.
 */
public class PreferenceLoginSuccessHandler extends SavedRequestAwareAuthenticationSuccessHandler {

  /** Session attribute holding the language ({@code String}) picked on the login page. */
  public static final String LOCALE_CHOICE = "muhurdar.login.locale";

  /** Session attribute holding the {@link Theme} picked on the login page. */
  public static final String THEME_CHOICE = "muhurdar.login.theme";

  private final UserService userService;

  public PreferenceLoginSuccessHandler(UserService userService) {
    this.userService = userService;
  }

  @Override
  public void onAuthenticationSuccess(
      HttpServletRequest request, HttpServletResponse response, Authentication authentication)
      throws ServletException, IOException {
    HttpSession session = request.getSession();
    String chosenLocale = (String) session.getAttribute(LOCALE_CHOICE);
    Theme chosenTheme = (Theme) session.getAttribute(THEME_CHOICE);

    UserPreferences preferences = userService.applyLoginChoices(chosenLocale, chosenTheme);
    // The profile of a demo account never replaces a cookie the visitor already has.
    if (!preferences.demo()
        || chosenLocale != null
        || PreferenceCookies.readLocale(request).isEmpty()) {
      PreferenceCookies.writeLocale(request, response, preferences.locale());
    }
    if (!preferences.demo()
        || chosenTheme != null
        || PreferenceCookies.readTheme(request).isEmpty()) {
      PreferenceCookies.writeTheme(request, response, preferences.theme());
    }
    session.removeAttribute(LOCALE_CHOICE);
    session.removeAttribute(THEME_CHOICE);
    super.onAuthenticationSuccess(request, response, authentication);
  }
}
