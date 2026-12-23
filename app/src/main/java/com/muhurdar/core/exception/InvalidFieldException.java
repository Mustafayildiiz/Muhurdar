package com.muhurdar.core.exception;

/** A single invalid field that only a service can detect, reported as {@code VALIDATION_FAILED}. */
public class InvalidFieldException extends BusinessException {

  private static final long serialVersionUID = 1L;

  private final String field;
  private final String fieldCode;

  public InvalidFieldException(String field, String fieldCode) {
    super(ErrorCode.VALIDATION_FAILED);
    this.field = field;
    this.fieldCode = fieldCode;
  }

  public FieldValidationError getFieldError() {
    return new FieldValidationError(field, fieldCode);
  }
}
