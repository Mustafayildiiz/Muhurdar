package com.muhurdar.e2e.support;

import java.nio.file.Path;

/** Where the application runs; {@code -De2e.base-url} or E2E_BASE_URL changes it. */
public final class Settings {

  /** Password of all users in the profile {@code test} (docs/14). */
  public static final String PASSWORD = "Muhurdar123";

  private Settings() {}

  public static String baseUrl() {
    String property = System.getProperty("e2e.base-url");
    if (property != null && !property.isBlank()) {
      return property;
    }
    return System.getenv().getOrDefault("E2E_BASE_URL", "http://localhost:8080");
  }

  public static Path screenshots() {
    return Path.of(System.getProperty("e2e.screenshots", "target/screenshots"));
  }
}
