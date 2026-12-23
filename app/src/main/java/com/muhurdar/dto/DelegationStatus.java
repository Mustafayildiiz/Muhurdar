package com.muhurdar.dto;

import com.fasterxml.jackson.annotation.JsonValue;
import java.time.Instant;
import java.util.Locale;

/** Where the period of a delegation lies. The API writes the values in lower case. */
public enum DelegationStatus {
  ACTIVE,
  UPCOMING,
  EXPIRED;

  /** The start belongs to the period, the end does not. */
  public static DelegationStatus at(Instant now, Instant startsAt, Instant endsAt) {
    if (!endsAt.isAfter(now)) {
      return EXPIRED;
    }
    return startsAt.isAfter(now) ? UPCOMING : ACTIVE;
  }

  /**
   * @throws IllegalArgumentException for an unknown value
   */
  public static DelegationStatus of(String value) {
    return valueOf(value.toUpperCase(Locale.ROOT));
  }

  @JsonValue
  public String value() {
    return name().toLowerCase(Locale.ROOT);
  }
}
