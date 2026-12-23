package com.muhurdar.web;

import com.muhurdar.core.exception.ErrorCode;
import com.muhurdar.core.exception.WebErrorMessageHelper;
import java.util.Locale;
import java.util.Set;
import org.springframework.stereotype.Controller;
import org.springframework.ui.Model;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestParam;

/** Plain login page; its final design arrives with the UI skeleton issue. */
@Controller
public class LoginController {

  private static final Set<ErrorCode> LOGIN_ERRORS =
      Set.of(ErrorCode.UNAUTHENTICATED, ErrorCode.USER_INACTIVE, ErrorCode.ACCOUNT_LOCKED);

  private final WebErrorMessageHelper messageHelper;

  public LoginController(WebErrorMessageHelper messageHelper) {
    this.messageHelper = messageHelper;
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
      model.addAttribute(
          WebErrorMessageHelper.ERROR_ATTRIBUTE, messageHelper.resolve(errorCode, locale));
    }
    return "login";
  }
}
