package com.muhurdar.core.exception;

import java.util.Locale;
import org.springframework.context.MessageSource;
import org.springframework.context.i18n.LocaleContextHolder;
import org.springframework.stereotype.Component;
import org.springframework.ui.Model;
import org.springframework.web.servlet.mvc.support.RedirectAttributes;

/**
 * Translates error codes into user facing messages for the web (Thymeleaf) side, and offers helpers
 * to expose them as flash messages or model attributes.
 */
@Component
public class WebErrorMessageHelper {

  public static final String ERROR_ATTRIBUTE = "errorMessage";

  private final MessageSource messageSource;

  public WebErrorMessageHelper(MessageSource messageSource) {
    this.messageSource = messageSource;
  }

  public String resolve(ErrorCode errorCode, Locale locale, Object... args) {
    return messageSource.getMessage(errorCode.getMessageKey(), args, errorCode.getTitle(), locale);
  }

  public String resolve(BusinessException exception, Locale locale) {
    return resolve(exception.getErrorCode(), locale, exception.getArgs());
  }

  public String resolve(BusinessException exception) {
    return resolve(exception, LocaleContextHolder.getLocale());
  }

  public void addErrorFlash(RedirectAttributes redirectAttributes, BusinessException exception) {
    redirectAttributes.addFlashAttribute(ERROR_ATTRIBUTE, resolve(exception));
  }

  public void addErrorFlash(
      RedirectAttributes redirectAttributes, ErrorCode errorCode, Object... args) {
    redirectAttributes.addFlashAttribute(
        ERROR_ATTRIBUTE, resolve(errorCode, LocaleContextHolder.getLocale(), args));
  }

  public void addErrorAttribute(Model model, BusinessException exception) {
    model.addAttribute(ERROR_ATTRIBUTE, resolve(exception));
  }
}
