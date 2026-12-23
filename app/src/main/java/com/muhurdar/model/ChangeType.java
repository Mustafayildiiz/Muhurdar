package com.muhurdar.model;

import java.util.Arrays;
import java.util.Optional;

/** Type of change record. */
public enum ChangeType {
  SYSTEM_CHANGE("CHG"),
  ACCESS_REQUEST("ACR"),
  ACCESS_REVOKE("RVK");

  private final String prefix;

  ChangeType(String prefix) {
    this.prefix = prefix;
  }

  /** Record number as shown to people, e.g. "CHG-12"; only the id is stored. */
  public String displayNo(Long id) {
    return prefix + "-" + id;
  }

  /** The type of a record number prefix, in any case. */
  public static Optional<ChangeType> ofPrefix(String prefix) {
    return Arrays.stream(values()).filter(type -> type.prefix.equalsIgnoreCase(prefix)).findFirst();
  }
}
