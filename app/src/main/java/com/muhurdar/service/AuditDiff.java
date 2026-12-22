package com.muhurdar.service;

import java.util.Map;

/** Changed-fields-only old and new snapshots ready for {@link AuditService}. */
public record AuditDiff(Map<String, Object> oldValue, Map<String, Object> newValue) {}
