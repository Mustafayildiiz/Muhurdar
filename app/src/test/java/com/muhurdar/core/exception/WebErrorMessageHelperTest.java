package com.muhurdar.core.exception;

import static org.junit.jupiter.api.Assertions.assertEquals;

import java.util.Locale;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.context.support.StaticMessageSource;
import org.springframework.ui.ConcurrentModel;
import org.springframework.web.servlet.mvc.support.RedirectAttributesModelMap;

class WebErrorMessageHelperTest {

  private static final Locale TR = Locale.of("tr");
  private static final Locale EN = Locale.of("en");

  private WebErrorMessageHelper helper;

  @BeforeEach
  void setUp() {
    StaticMessageSource messages = new StaticMessageSource();
    messages.addMessage("error.self_approval_forbidden", EN, "You cannot approve your own record.");
    messages.addMessage("error.self_approval_forbidden", TR, "Kendi kaydinizi onaylayamazsiniz.");
    messages.addMessage("error.not_found", EN, "Not found {0}");
    helper = new WebErrorMessageHelper(messages);
  }

  @Test
  void resolvesMessageInRequestedLocale() {
    assertEquals(
        "You cannot approve your own record.",
        helper.resolve(ErrorCode.SELF_APPROVAL_FORBIDDEN, EN));
    assertEquals(
        "Kendi kaydinizi onaylayamazsiniz.", helper.resolve(ErrorCode.SELF_APPROVAL_FORBIDDEN, TR));
  }

  @Test
  void substitutesMessageArguments() {
    assertEquals("Not found 12", helper.resolve(ErrorCode.NOT_FOUND, EN, 12));
  }

  @Test
  void fallsBackToEnglishTitleWhenMessageIsMissing() {
    assertEquals("Delegation overlap", helper.resolve(ErrorCode.DELEGATION_OVERLAP, EN));
  }

  @Test
  void resolvesFromBusinessException() {
    BusinessException exception = new BusinessException(ErrorCode.NOT_FOUND, 7);

    assertEquals("Not found 7", helper.resolve(exception, EN));
  }

  @Test
  void addsFlashAttributeForRedirects() {
    RedirectAttributesModelMap redirectAttributes = new RedirectAttributesModelMap();

    helper.addErrorFlash(redirectAttributes, ErrorCode.DELEGATION_SELF);

    assertEquals(
        "Self delegation forbidden",
        redirectAttributes.getFlashAttributes().get(WebErrorMessageHelper.ERROR_ATTRIBUTE));
  }

  @Test
  void addsModelAttributeForViews() {
    ConcurrentModel model = new ConcurrentModel();

    helper.addErrorAttribute(model, new BusinessException(ErrorCode.DELEGATION_TOO_LONG));

    assertEquals("Delegation too long", model.getAttribute(WebErrorMessageHelper.ERROR_ATTRIBUTE));
  }
}
