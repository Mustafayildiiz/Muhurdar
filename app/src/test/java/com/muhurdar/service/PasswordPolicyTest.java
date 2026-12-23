package com.muhurdar.service;

import static org.junit.jupiter.api.Assertions.assertDoesNotThrow;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;

import com.muhurdar.core.exception.BusinessException;
import com.muhurdar.core.exception.ErrorCode;
import com.muhurdar.core.exception.FieldValidationError;
import com.muhurdar.core.exception.InvalidFieldException;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.NullAndEmptySource;
import org.junit.jupiter.params.provider.ValueSource;

class PasswordPolicyTest {

  private final PasswordPolicy policy = new PasswordPolicy();

  @ParameterizedTest
  @ValueSource(strings = {"abcdefghi1", "123456789a", "Muhurdar123", "şifreğüçö1", "a1 !?-_.,;"})
  void acceptsTenCharactersWithLetterAndDigit(String password) {
    assertDoesNotThrow(() -> policy.validate(password));
  }

  @ParameterizedTest
  @NullAndEmptySource
  @ValueSource(strings = {"abcdefgh1", "abcdefghij", "1234567890", "!!!!!!!!!!", "          "})
  void rejectsShortOrOneSidedPasswords(String password) {
    BusinessException exception =
        assertThrows(BusinessException.class, () -> policy.validate(password));
    assertEquals(ErrorCode.WEAK_PASSWORD, exception.getErrorCode());
  }

  @Test
  void rejectsPasswordsBcryptCannotStore() {
    assertDoesNotThrow(() -> policy.validate("a1" + "x".repeat(70)));
    // 38 characters, but 74 bytes.
    InvalidFieldException exception =
        assertThrows(InvalidFieldException.class, () -> policy.validate("a1" + "ş".repeat(36)));
    assertEquals(new FieldValidationError("password", "SIZE"), exception.getFieldError());
  }
}
