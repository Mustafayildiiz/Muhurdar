package com.muhurdar.core.exception;

/** A business rule violation identified by an {@link ErrorCode}. */
public class BusinessException extends RuntimeException {

  private static final long serialVersionUID = 1L;

  private final ErrorCode errorCode;
  private final transient Object[] args;

  public BusinessException(ErrorCode errorCode, Object... args) {
    super(errorCode.getTitle());
    this.errorCode = errorCode;
    this.args = args == null ? new Object[0] : args.clone();
  }

  public BusinessException(ErrorCode errorCode, Throwable cause, Object... args) {
    super(errorCode.getTitle(), cause);
    this.errorCode = errorCode;
    this.args = args == null ? new Object[0] : args.clone();
  }

  public ErrorCode getErrorCode() {
    return errorCode;
  }

  public Object[] getArgs() {
    return args.clone();
  }
}
