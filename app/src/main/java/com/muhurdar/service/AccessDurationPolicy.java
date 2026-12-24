package com.muhurdar.service;

import static com.muhurdar.core.clock.ClockConfig.ISTANBUL_ZONE;

import com.muhurdar.core.exception.BusinessException;
import com.muhurdar.core.exception.ErrorCode;
import com.muhurdar.core.exception.InvalidFieldException;
import com.muhurdar.model.RiskLevel;
import java.time.Clock;
import java.time.Instant;
import java.time.LocalDate;
import java.time.temporal.ChronoUnit;
import org.springframework.stereotype.Component;

/** How long a permission may be requested and granted for (R11). */
@Component
public class AccessDurationPolicy {

  public static final int MAX_DAYS = 90;
  public static final int MAX_DAYS_HIGH_RISK = 30;

  private final Clock clock;

  public AccessDurationPolicy(Clock clock) {
    this.clock = clock;
  }

  static int maxDays(RiskLevel riskLevel) {
    return riskLevel == RiskLevel.HIGH ? MAX_DAYS_HIGH_RISK : MAX_DAYS;
  }

  /** The days from today to the last day of a permission; negative for a day that has passed. */
  public long daysUntil(LocalDate validUntil) {
    return ChronoUnit.DAYS.between(LocalDate.ofInstant(clock.instant(), ISTANBUL_ZONE), validUntil);
  }

  /** The last day of a permission that is requested today for some days. */
  public LocalDate lastDayOf(int days) {
    return LocalDate.ofInstant(clock.instant(), ISTANBUL_ZONE).plusDays(days);
  }

  boolean isTooLong(LocalDate validUntil, RiskLevel riskLevel) {
    return daysUntil(validUntil) > maxDays(riskLevel);
  }

  void require(LocalDate validUntil, RiskLevel riskLevel) {
    if (daysUntil(validUntil) < 1) {
      throw new InvalidFieldException("validUntil", "NOT_IN_FUTURE");
    }
    if (isTooLong(validUntil, riskLevel)) {
      throw new BusinessException(ErrorCode.DURATION_LIMIT_EXCEEDED);
    }
  }

  /**
   * When a permission granted now ends: with its last day, but never later than the limit counted
   * from this moment.
   */
  Instant expiryOf(LocalDate validUntil, RiskLevel riskLevel, Instant now) {
    Instant endOfDay = validUntil.plusDays(1).atStartOfDay(ISTANBUL_ZONE).toInstant();
    Instant limit = now.plus(maxDays(riskLevel), ChronoUnit.DAYS);
    return endOfDay.isBefore(limit) ? endOfDay : limit;
  }
}
