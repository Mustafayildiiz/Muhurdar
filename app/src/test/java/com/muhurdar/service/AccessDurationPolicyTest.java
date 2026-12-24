package com.muhurdar.service;

import static org.junit.jupiter.api.Assertions.assertAll;
import static org.junit.jupiter.api.Assertions.assertDoesNotThrow;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;

import com.muhurdar.core.exception.BusinessException;
import com.muhurdar.core.exception.ErrorCode;
import com.muhurdar.core.exception.FieldValidationError;
import com.muhurdar.core.exception.InvalidFieldException;
import com.muhurdar.model.RiskLevel;
import com.muhurdar.support.MutableClock;
import java.time.Instant;
import java.time.LocalDate;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.ValueSource;

class AccessDurationPolicyTest {

  /** Already the 24th in Istanbul. */
  private static final Instant NOW = Instant.parse("2026-12-23T22:00:00Z");

  private static final LocalDate TODAY = LocalDate.of(2026, 12, 24);

  private final AccessDurationPolicy policy = new AccessDurationPolicy(new MutableClock(NOW));

  @ParameterizedTest
  @Tag("R11")
  @CsvSource({"LOW, 1", "LOW, 90", "MEDIUM, 90", "HIGH, 1", "HIGH, 30"})
  void allowedPeriodsPass(RiskLevel riskLevel, int days) {
    assertDoesNotThrow(() -> policy.require(TODAY.plusDays(days), riskLevel));
  }

  @ParameterizedTest
  @Tag("R11")
  @CsvSource({"LOW, 91", "MEDIUM, 91", "HIGH, 31", "HIGH, 90"})
  void tooLongPeriodsAreRefused(RiskLevel riskLevel, int days) {
    BusinessException exception =
        assertThrows(
            BusinessException.class, () -> policy.require(TODAY.plusDays(days), riskLevel));

    assertEquals(ErrorCode.DURATION_LIMIT_EXCEEDED, exception.getErrorCode());
  }

  @ParameterizedTest
  @ValueSource(ints = {0, -1})
  void periodEndsAfterToday(int days) {
    InvalidFieldException exception =
        assertThrows(
            InvalidFieldException.class, () -> policy.require(TODAY.plusDays(days), RiskLevel.LOW));

    assertEquals(
        new FieldValidationError("validUntil", "NOT_IN_FUTURE"), exception.getFieldError());
  }

  @Test
  void daysAreCountedInIstanbul() {
    assertAll(
        () -> assertEquals(7, policy.daysUntil(TODAY.plusDays(7))),
        () -> assertEquals(TODAY.plusDays(7), policy.lastDayOf(7)));
  }

  @ParameterizedTest
  @Tag("R10")
  @Tag("R11")
  @CsvSource({
    // With the last day itself, in Istanbul.
    "HIGH, 7, 2026-12-31T21:00:00Z",
    "LOW, 60, 2027-02-22T21:00:00Z",
    // The end of the day would be later than the limit from now on.
    "HIGH, 30, 2027-01-22T22:00:00Z",
    "LOW, 90, 2027-03-23T22:00:00Z"
  })
  void permissionEndsWithItsLastDayButNeverAfterTheLimit(
      RiskLevel riskLevel, int days, Instant expected) {
    assertEquals(expected, policy.expiryOf(TODAY.plusDays(days), riskLevel, NOW));
  }
}
