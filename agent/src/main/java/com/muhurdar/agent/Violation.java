package com.muhurdar.agent;

import java.util.Map;

/**
 * A broken rule, found in the database.
 *
 * @param check the check that found it, such as {@code decided-out-of-order}
 * @param subject the row it is about, such as {@code change 12, step 3}
 * @param evidence the values that prove it
 */
public record Violation(String rule, String check, String subject, Map<String, String> evidence) {}
