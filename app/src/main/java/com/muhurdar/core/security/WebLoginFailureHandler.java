package com.muhurdar.core.security;

import com.muhurdar.core.exception.ErrorCode;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import java.io.IOException;
import java.util.Locale;
import org.springframework.security.core.AuthenticationException;
import org.springframework.security.web.authentication.AuthenticationFailureHandler;

/** Sends a failed form login back to the login page together with its error code. */
public class WebLoginFailureHandler implements AuthenticationFailureHandler {

  @Override
  public void onAuthenticationFailure(
      HttpServletRequest request, HttpServletResponse response, AuthenticationException exception)
      throws IOException {
    ErrorCode errorCode = LoginFailedException.codeOf(exception);
    if (errorCode == ErrorCode.TOO_MANY_REQUESTS) {
      response.sendError(errorCode.getHttpStatus().value());
      return;
    }
    response.sendRedirect(
        request.getContextPath() + "/login?error=" + errorCode.name().toLowerCase(Locale.ROOT));
  }
}
