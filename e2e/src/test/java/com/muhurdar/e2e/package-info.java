/**
 * End-to-end tests in a headless Chrome, which Selenium Manager provides.
 *
 * <p>The application must run with the profile {@code test}, because every test starts with {@code
 * POST /api/test/reset}. <strong>This empties the database</strong>, so the Compose project has a
 * name and a volume of its own:
 *
 * <pre>
 * $env:SPRING_PROFILES_ACTIVE = "test"     (PowerShell)
 * export SPRING_PROFILES_ACTIVE=test       (other shells)
 * docker compose -p muhurdar-e2e up -d --build
 * mvn -pl e2e verify -Pe2e
 * docker compose -p muhurdar-e2e down -v
 * </pre>
 *
 * <p>{@code -De2e.base-url} names another address than {@code http://localhost:8080}. A failed test
 * leaves a picture in {@code e2e/target/screenshots}.
 */
package com.muhurdar.e2e;
