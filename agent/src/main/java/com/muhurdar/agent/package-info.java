/**
 * The test agent: tries to get around the rules R1 to R11 through the API (docs/09-ai-test-agent).
 *
 * <p>The application must run on this computer with the profile {@code test} or {@code faultlab}.
 * <strong>Every scenario empties its database.</strong>
 *
 * <pre>
 * mvn -pl agent -am compile exec:java "-Dagent.profile=test"
 * </pre>
 *
 * <p>{@code -Dagent.base-url} and {@code -Dagent.db-url} name other addresses than those of
 * compose.yaml. The recorded scenarios are in {@code agent/scenarios}, the report of a run is in
 * {@code agent/target/agent-report}. With a key in the environment variable {@code GEMINI_API_KEY}
 * a language model plans up to five more attacks and explains violations; only violations of those
 * attacks fail the run. This module must not depend on {@code app}.
 */
package com.muhurdar.agent;
