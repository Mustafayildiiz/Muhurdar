package com.muhurdar.core.security;

import com.muhurdar.core.exception.ErrorCode;
import org.springframework.security.core.AuthenticationException;

/** Authentication failure carrying the catalog code shown to the web and API clients. */
public class LoginFailedException extends AuthenticationException {

  private static final long serialVersionUID = 1L;

  private final ErrorCode errorCode;

  public LoginFailedException(ErrorCode errorCode) {
    super(errorCode.getTitle());
    this.errorCode = errorCode;
  }

  public ErrorCode getErrorCode() {
    return errorCode;
  }

  /** Any other authentication failure means missing or wrong credentials. */
  public static ErrorCode codeOf(AuthenticationException exception) {
    return exception instanceof LoginFailedException loginFailed
        ? loginFailed.getErrorCode()
        : ErrorCode.UNAUTHENTICATED;
  }
}
