package com.muhurdar.service;

import com.muhurdar.core.exception.BusinessException;
import com.muhurdar.core.exception.ErrorCode;
import com.muhurdar.core.security.AuthenticatedUser;
import com.muhurdar.model.RoleEntity;
import com.muhurdar.model.User;
import com.muhurdar.repository.UserRepository;
import java.util.stream.Collectors;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Service;

/**
 * Verifies credentials for the web form and the API. Deliberately not transactional: the slow
 * BCrypt check must not hold a row lock, and the failure counter has to be committed even though
 * the login itself ends with an exception.
 */
@Service
public class LoginService {

  private final UserRepository userRepository;
  private final LoginAttemptService loginAttemptService;
  private final PasswordEncoder passwordEncoder;
  private final String unknownUserHash;

  public LoginService(
      UserRepository userRepository,
      LoginAttemptService loginAttemptService,
      PasswordEncoder passwordEncoder) {
    this.userRepository = userRepository;
    this.loginAttemptService = loginAttemptService;
    this.passwordEncoder = passwordEncoder;
    this.unknownUserHash = passwordEncoder.encode("unknown-user");
  }

  public AuthenticatedUser authenticate(String username, String rawPassword) {
    User user = findUser(username);
    if (user == null) {
      // Same cost as a real check, so response times do not reveal which usernames exist.
      passwordEncoder.matches(rawPassword, unknownUserHash);
      throw new BusinessException(ErrorCode.UNAUTHENTICATED);
    }
    if (loginAttemptService.isLocked(user)) {
      throw new BusinessException(ErrorCode.ACCOUNT_LOCKED);
    }
    if (!passwordEncoder.matches(rawPassword, user.getPasswordHash())) {
      boolean counted = loginAttemptService.registerFailure(user.getId());
      throw new BusinessException(counted ? ErrorCode.UNAUTHENTICATED : ErrorCode.ACCOUNT_LOCKED);
    }
    if (!user.isActive()) {
      throw new BusinessException(ErrorCode.USER_INACTIVE);
    }
    if (!loginAttemptService.registerSuccess(user.getId())) {
      throw new BusinessException(ErrorCode.ACCOUNT_LOCKED);
    }
    return new AuthenticatedUser(
        user.getId(),
        user.getUsername(),
        user.getRoles().stream().map(RoleEntity::getName).collect(Collectors.toSet()));
  }

  private User findUser(String username) {
    // PostgreSQL rejects NUL characters in text parameters.
    if (username == null || username.indexOf('\0') >= 0) {
      return null;
    }
    return userRepository.findWithRolesByUsername(username).orElse(null);
  }
}
