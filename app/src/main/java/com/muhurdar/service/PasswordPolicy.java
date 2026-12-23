package com.muhurdar.service;

import com.muhurdar.core.exception.BusinessException;
import com.muhurdar.core.exception.ErrorCode;
import com.muhurdar.core.exception.InvalidFieldException;
import java.nio.charset.StandardCharsets;
import org.springframework.stereotype.Component;

/**
 * Password rule of docs/06: at least 10 characters with at least one letter and one digit. BCrypt
 * additionally limits a password to 72 bytes.
 */
@Component
public class PasswordPolicy {

  static final int MIN_LENGTH = 10;
  static final int MAX_BYTES = 72;

  public void validate(String password) {
    if (password == null
        || password.codePointCount(0, password.length()) < MIN_LENGTH
        || password.codePoints().noneMatch(Character::isLetter)
        || password.codePoints().noneMatch(Character::isDigit)) {
      throw new BusinessException(ErrorCode.WEAK_PASSWORD);
    }
    if (password.getBytes(StandardCharsets.UTF_8).length > MAX_BYTES) {
      throw new InvalidFieldException("password", "SIZE");
    }
  }
}
