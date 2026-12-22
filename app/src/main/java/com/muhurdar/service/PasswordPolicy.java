package com.muhurdar.service;

import com.muhurdar.core.exception.BusinessException;
import com.muhurdar.core.exception.ErrorCode;
import org.springframework.stereotype.Component;

/** Password rule of docs/06: at least 10 characters with at least one letter and one digit. */
@Component
public class PasswordPolicy {

  static final int MIN_LENGTH = 10;

  public void validate(String password) {
    if (password == null
        || password.codePointCount(0, password.length()) < MIN_LENGTH
        || password.codePoints().noneMatch(Character::isLetter)
        || password.codePoints().noneMatch(Character::isDigit)) {
      throw new BusinessException(ErrorCode.WEAK_PASSWORD);
    }
  }
}
