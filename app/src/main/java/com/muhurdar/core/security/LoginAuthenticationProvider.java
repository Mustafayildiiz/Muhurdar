package com.muhurdar.core.security;

import com.muhurdar.core.exception.BusinessException;
import com.muhurdar.core.exception.ErrorCode;
import com.muhurdar.service.LoginService;
import java.util.Objects;
import org.springframework.security.authentication.AuthenticationProvider;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.Authentication;
import org.springframework.security.web.authentication.WebAuthenticationDetails;

/** Single entry point of web form logins and API HTTP Basic requests into {@link LoginService}. */
public class LoginAuthenticationProvider implements AuthenticationProvider {

  private final LoginService loginService;
  private final LoginRateLimiter rateLimiter;

  public LoginAuthenticationProvider(LoginService loginService, LoginRateLimiter rateLimiter) {
    this.loginService = loginService;
    this.rateLimiter = rateLimiter;
  }

  @Override
  public Authentication authenticate(Authentication authentication) {
    if (!rateLimiter.tryAcquire(ipAddressOf(authentication))) {
      throw new LoginFailedException(ErrorCode.TOO_MANY_REQUESTS);
    }
    AuthenticatedUser user;
    try {
      user =
          loginService.authenticate(
              authentication.getName(), Objects.toString(authentication.getCredentials(), ""));
    } catch (BusinessException exception) {
      throw new LoginFailedException(exception.getErrorCode());
    }
    UsernamePasswordAuthenticationToken result =
        UsernamePasswordAuthenticationToken.authenticated(
            user, null, AuthenticatedUser.authoritiesOf(user.roles()));
    result.setDetails(authentication.getDetails());
    return result;
  }

  @Override
  public boolean supports(Class<?> authentication) {
    return UsernamePasswordAuthenticationToken.class.isAssignableFrom(authentication);
  }

  private static String ipAddressOf(Authentication authentication) {
    return authentication.getDetails() instanceof WebAuthenticationDetails details
        ? details.getRemoteAddress()
        : "unknown";
  }
}
