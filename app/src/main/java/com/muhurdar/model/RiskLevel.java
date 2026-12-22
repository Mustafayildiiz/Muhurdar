package com.muhurdar.model;

/** Risk level of a system, permission, or change record. */
public enum RiskLevel {
  LOW(1),
  MEDIUM(2),
  HIGH(3);

  private final int weight;

  RiskLevel(int weight) {
    this.weight = weight;
  }

  public int weight() {
    return weight;
  }

  public boolean isLowerThan(RiskLevel other) {
    return this.weight < other.weight;
  }
}
