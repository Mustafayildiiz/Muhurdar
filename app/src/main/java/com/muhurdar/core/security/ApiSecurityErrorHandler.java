package com.muhurdar.core.security;

import com.muhurdar.core.exception.ErrorCode;
import com.muhurdar.core.exception.ProblemDetailFactory;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import java.io.IOException;
import java.util.List;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.http.ProblemDetail;
import org.springframework.http.converter.json.ProblemDetailJacksonMixin;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.security.core.AuthenticationException;
import org.springframework.security.web.AuthenticationEntryPoint;
import org.springframework.security.web.access.AccessDeniedHandler;
import org.springframework.stereotype.Component;
import org.springframework.web.servlet.LocaleResolver;
import tools.jackson.databind.json.JsonMapper;

/** Answers API requests rejected by the security filters with a ProblemDetail body. */
@Component
public class ApiSecurityErrorHandler implements AuthenticationEntryPoint, AccessDeniedHandler {

  private static final JsonMapper JSON =
      JsonMapper.builder().addMixIn(ProblemDetail.class, ProblemDetailJacksonMixin.class).build();

  private final ProblemDetailFactory problemDetailFactory;
  private final LocaleResolver localeResolver;

  public ApiSecurityErrorHandler(
      ProblemDetailFactory problemDetailFactory, LocaleResolver localeResolver) {
    this.problemDetailFactory = problemDetailFactory;
    this.localeResolver = localeResolver;
  }

  @Override
  public void commence(
      HttpServletRequest request, HttpServletResponse response, AuthenticationException exception)
      throws IOException {
    ErrorCode errorCode = LoginFailedException.codeOf(exception);
    if (errorCode == ErrorCode.UNAUTHENTICATED) {
      response.setHeader(HttpHeaders.WWW_AUTHENTICATE, "Basic realm=\"muhurdar\"");
    }
    write(request, response, errorCode);
  }

  @Override
  public void handle(
      HttpServletRequest request, HttpServletResponse response, AccessDeniedException exception)
      throws IOException {
    write(request, response, ErrorCode.ACCESS_DENIED);
  }

  private void write(HttpServletRequest request, HttpServletResponse response, ErrorCode errorCode)
      throws IOException {
    ProblemDetail problem =
        problemDetailFactory.create(
            errorCode,
            new Object[0],
            List.of(),
            request.getRequestURI(),
            localeResolver.resolveLocale(request));
    response.setStatus(errorCode.getHttpStatus().value());
    response.setContentType(MediaType.APPLICATION_PROBLEM_JSON_VALUE);
    response.getOutputStream().write(JSON.writeValueAsBytes(problem));
  }
}
