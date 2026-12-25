package com.muhurdar.core.exception;

import jakarta.servlet.http.HttpServletRequest;
import jakarta.validation.ConstraintViolation;
import jakarta.validation.ConstraintViolationException;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.context.i18n.LocaleContextHolder;
import org.springframework.dao.OptimisticLockingFailureException;
import org.springframework.http.MediaType;
import org.springframework.http.ProblemDetail;
import org.springframework.http.ResponseEntity;
import org.springframework.http.converter.HttpMessageNotReadableException;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.security.core.AuthenticationException;
import org.springframework.validation.BindException;
import org.springframework.validation.FieldError;
import org.springframework.web.HttpMediaTypeNotSupportedException;
import org.springframework.web.bind.MissingServletRequestParameterException;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.bind.annotation.RestControllerAdvice;
import org.springframework.web.method.annotation.MethodArgumentTypeMismatchException;
import org.springframework.web.servlet.resource.NoResourceFoundException;

/**
 * Converts exceptions thrown by REST controllers into RFC 9457 ProblemDetail responses carrying a
 * {@code code} from the {@link ErrorCode} catalog. Unknown errors are logged and returned as {@code
 * INTERNAL_ERROR} without leaking any detail.
 */
@RestControllerAdvice(annotations = RestController.class)
public class GlobalApiExceptionHandler {

  private static final Logger LOGGER = LoggerFactory.getLogger(GlobalApiExceptionHandler.class);

  private final ProblemDetailFactory problemDetailFactory;

  public GlobalApiExceptionHandler(ProblemDetailFactory problemDetailFactory) {
    this.problemDetailFactory = problemDetailFactory;
  }

  @ExceptionHandler(BusinessException.class)
  public ResponseEntity<ProblemDetail> handleBusiness(
      BusinessException exception, HttpServletRequest request) {
    return build(exception.getErrorCode(), exception.getArgs(), List.of(), request);
  }

  @ExceptionHandler(InvalidFieldException.class)
  public ResponseEntity<ProblemDetail> handleInvalidField(
      InvalidFieldException exception, HttpServletRequest request) {
    return build(
        exception.getErrorCode(), exception.getArgs(), List.of(exception.getFieldError()), request);
  }

  /** The contract lists fields only for {@code VALIDATION_FAILED}. */
  @ExceptionHandler(MissingFieldsException.class)
  public ResponseEntity<ProblemDetail> handleMissingFields(
      MissingFieldsException exception, HttpServletRequest request) {
    ErrorCode errorCode = exception.getErrorCode();
    return build(
        errorCode,
        exception.getArgs(),
        errorCode == ErrorCode.VALIDATION_FAILED ? exception.getFieldErrors() : List.of(),
        request);
  }

  @ExceptionHandler(BindException.class)
  public ResponseEntity<ProblemDetail> handleBind(
      BindException exception, HttpServletRequest request) {
    List<FieldValidationError> errors = new ArrayList<>();
    for (FieldError fieldError : exception.getBindingResult().getFieldErrors()) {
      errors.add(
          new FieldValidationError(fieldError.getField(), toUpperSnake(fieldError.getCode())));
    }
    return build(ErrorCode.VALIDATION_FAILED, new Object[0], errors, request);
  }

  @ExceptionHandler(ConstraintViolationException.class)
  public ResponseEntity<ProblemDetail> handleConstraintViolation(
      ConstraintViolationException exception, HttpServletRequest request) {
    List<FieldValidationError> errors = new ArrayList<>();
    for (ConstraintViolation<?> violation : exception.getConstraintViolations()) {
      String path = violation.getPropertyPath().toString();
      String field = path.substring(path.lastIndexOf('.') + 1);
      String code =
          violation.getConstraintDescriptor().getAnnotation().annotationType().getSimpleName();
      errors.add(new FieldValidationError(field, toUpperSnake(code)));
    }
    return build(ErrorCode.VALIDATION_FAILED, new Object[0], errors, request);
  }

  @ExceptionHandler({
    HttpMessageNotReadableException.class,
    HttpMediaTypeNotSupportedException.class,
    MethodArgumentTypeMismatchException.class,
    MissingServletRequestParameterException.class
  })
  public ResponseEntity<ProblemDetail> handleMalformedRequest(
      Exception exception, HttpServletRequest request) {
    return build(ErrorCode.VALIDATION_FAILED, new Object[0], List.of(), request);
  }

  @ExceptionHandler(OptimisticLockingFailureException.class)
  public ResponseEntity<ProblemDetail> handleOptimisticLocking(
      OptimisticLockingFailureException exception, HttpServletRequest request) {
    return build(ErrorCode.CONCURRENT_MODIFICATION, new Object[0], List.of(), request);
  }

  @ExceptionHandler(AccessDeniedException.class)
  public ResponseEntity<ProblemDetail> handleAccessDenied(
      AccessDeniedException exception, HttpServletRequest request) {
    return build(ErrorCode.ACCESS_DENIED, new Object[0], List.of(), request);
  }

  @ExceptionHandler(AuthenticationException.class)
  public ResponseEntity<ProblemDetail> handleAuthentication(
      AuthenticationException exception, HttpServletRequest request) {
    return build(ErrorCode.UNAUTHENTICATED, new Object[0], List.of(), request);
  }

  @ExceptionHandler(NoResourceFoundException.class)
  public ResponseEntity<ProblemDetail> handleNoResource(
      NoResourceFoundException exception, HttpServletRequest request) {
    return build(ErrorCode.NOT_FOUND, new Object[0], List.of(), request);
  }

  @ExceptionHandler(Exception.class)
  public ResponseEntity<ProblemDetail> handleUnexpected(
      Exception exception, HttpServletRequest request) {
    LOGGER.error("Unhandled API exception on {}", request.getRequestURI(), exception);
    return build(ErrorCode.INTERNAL_ERROR, new Object[0], List.of(), request);
  }

  private ResponseEntity<ProblemDetail> build(
      ErrorCode errorCode,
      Object[] args,
      List<FieldValidationError> errors,
      HttpServletRequest request) {
    ProblemDetail problem =
        problemDetailFactory.create(
            errorCode, args, errors, request.getRequestURI(), LocaleContextHolder.getLocale());
    return ResponseEntity.status(errorCode.getHttpStatus())
        .contentType(MediaType.APPLICATION_PROBLEM_JSON)
        .body(problem);
  }

  private static String toUpperSnake(String value) {
    if (value == null) {
      return "INVALID";
    }
    return value.replaceAll("([a-z0-9])([A-Z])", "$1_$2").toUpperCase(Locale.ROOT);
  }
}
