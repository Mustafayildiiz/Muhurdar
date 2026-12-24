package com.muhurdar.dto;

import java.time.OffsetDateTime;
import java.util.Map;

/** A record as it was submitted for approval (docs/11-api-contract.md). */
public record ChangeRevisionResponse(
    int revision, OffsetDateTime submittedAt, Map<String, Object> snapshot) {}
