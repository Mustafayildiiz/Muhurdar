package com.muhurdar.web;

import com.muhurdar.core.exception.ErrorCode;
import com.muhurdar.core.exception.WebErrorMessageHelper;
import java.util.Locale;
import java.util.Set;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.context.MessageSource;
import org.springframework.stereotype.Controller;
import org.springframework.ui.Model;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestParam;

/** Login page with its error states and, in the demo profile, the demo accounts. */
@Controller
public class LoginController {

  private static final Set<ErrorCode> LOGIN_ERRORS =
      Set.of(ErrorCode.UNAUTHENTICATED, ErrorCode.USER_INACTIVE, ErrorCode.ACCOUNT_LOCKED);

  private final WebErrorMessageHelper messageHelper;
  private final MessageSource messageSource;
  private final ObjectProvider<DemoLoginPanel> demoLoginPanel;

  public LoginController(
      WebErrorMessageHelper messageHelper,
      MessageSource messageSource,
      ObjectProvider<DemoLoginPanel> demoLoginPanel) {
    this.messageHelper = messageHelper;
    this.messageSource = messageSource;
    this.demoLoginPanel = demoLoginPanel;
  }

  @GetMapping("/login")
  public String login(
      @RequestParam(name = "error", required = false) String error, Model model, Locale locale) {
    if (error != null) {
      ErrorCode errorCode =
          LOGIN_ERRORS.stream()
              .filter(code -> code.name().equalsIgnoreCase(error))
              .findFirst()
              .orElse(ErrorCode.UNAUTHENTICATED);
      // Only wrong credentials can be fixed in the fields, so only they mark them as invalid.
      boolean wrongCredentials = errorCode == ErrorCode.UNAUTHENTICATED;
      model.addAttribute("wrongCredentials", wrongCredentials);
      model.addAttribute(
          WebErrorMessageHelper.ERROR_ATTRIBUTE,
          wrongCredentials
              ? messageSource.getMessage("login.error.credentials", null, locale)
              : messageHelper.resolve(errorCode, locale));
    }
    model.addAttribute("demoPanel", demoLoginPanel.getIfAvailable());
    return "login";
  }
}
