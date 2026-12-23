package com.muhurdar.dto;

import java.util.Locale;

/** Whether the user gave a delegation or received it. The API writes the values in lower case. */
public enum DelegationScope {
  GIVEN,
  RECEIVED;

  /**
   * @throws IllegalArgumentException for an unknown value
   */
  public static DelegationScope of(String value) {
    return valueOf(value.toUpperCase(Locale.ROOT));
  }
}
