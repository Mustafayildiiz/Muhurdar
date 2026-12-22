package com.muhurdar.core.exception;

import java.net.URI;
import java.util.List;
import java.util.Locale;
import org.springframework.http.ProblemDetail;
import org.springframework.stereotype.Component;

/**
 * Builds the ProblemDetail body described in docs/11-api-contract.md. Shared by the REST exception
 * handler and by the security filters, which fail before any controller is reached.
 */
@Component
public class ProblemDetailFactory {

  private final WebErrorMessageHelper messageHelper;

  public ProblemDetailFactory(WebErrorMessageHelper messageHelper) {
    this.messageHelper = messageHelper;
  }

  public ProblemDetail create(
      ErrorCode errorCode,
      Object[] args,
      List<FieldValidationError> errors,
      String requestUri,
      Locale locale) {
    ProblemDetail problem = ProblemDetail.forStatus(errorCode.getHttpStatus());
    problem.setType(URI.create("about:blank"));
    problem.setTitle(errorCode.getTitle());
    problem.setDetail(messageHelper.resolve(errorCode, locale, args));
    problem.setInstance(URI.create(requestUri));
    problem.setProperty("code", errorCode.name());
    problem.setProperty("errors", errors);
    return problem;
  }
}
