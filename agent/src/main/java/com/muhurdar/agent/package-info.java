/**
 * The test agent: tries to get around the rules R1 to R11 through the API (docs/09-ai-test-agent).
 *
 * <p>The application must run on this computer with the profile {@code test} or {@code faultlab}.
 * <strong>Every scenario empties its database.</strong>
 *
 * <pre>
 * mvn -pl agent compile exec:java "-Dagent.profile=test"
 * </pre>
 *
 * <p>{@code -Dagent.base-url} and {@code -Dagent.db-url} name other addresses than those of
 * compose.yaml. The recorded scenarios are in {@code agent/scenarios}, the report of a run is in
 * {@code agent/target/agent-report}. This module must not depend on {@code app}.
 */
package com.muhurdar.agent;
