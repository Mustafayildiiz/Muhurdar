package com.muhurdar.core.exception;

import java.util.List;

/**
 * A draft that is not complete enough for the next step. The error code names the first problem,
 * the field errors name all of them, so that a form can mark every field at once.
 */
public class MissingFieldsException extends BusinessException {

  private static final long serialVersionUID = 1L;

  private final transient List<FieldValidationError> fieldErrors;

  public MissingFieldsException(ErrorCode errorCode, List<FieldValidationError> fieldErrors) {
    super(errorCode);
    this.fieldErrors = List.copyOf(fieldErrors);
  }

  public List<FieldValidationError> getFieldErrors() {
    return fieldErrors;
  }
}
