package com.muhurdar.core.exception;

/** One field level validation failure, e.g. {@code {"field": "title", "code": "NOT_BLANK"}}. */
public record FieldValidationError(String field, String code) {}
