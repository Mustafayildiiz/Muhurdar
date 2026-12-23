package com.muhurdar.web;

import com.muhurdar.core.exception.BusinessException;
import com.muhurdar.core.exception.ErrorCode;
import com.muhurdar.core.exception.FieldValidationError;
import com.muhurdar.core.exception.InvalidFieldException;
import com.muhurdar.core.exception.MissingFieldsException;
import com.muhurdar.core.exception.WebErrorMessageHelper;
import jakarta.servlet.http.HttpServletResponse;
import jakarta.validation.ConstraintViolation;
import jakarta.validation.Validator;
import java.util.Arrays;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.function.Supplier;
import org.springframework.context.i18n.LocaleContextHolder;
import org.springframework.stereotype.Component;
import org.springframework.ui.Model;

/**
 * Handles a submitted form: runs its action, or gives the page the errors to show together with the
 * input.
 */
@Component
public class FormHandler {

  static final String FIELD_ERRORS = "fieldErrors";
  static final String API_ERROR = "apiError";

  private final Validator validator;
  private final WebErrorMessageHelper messageHelper;

  public FormHandler(Validator validator, WebErrorMessageHelper messageHelper) {
    this.validator = validator;
    this.messageHelper = messageHelper;
  }

  /**
   * Validates the inputs and runs the action.
   *
   * @param inputs objects with constraints that the action depends on
   * @return the result, or empty when the form has to be shown again
   */
  <T> Optional<T> submit(
      Supplier<T> action,
      FormTexts texts,
      Model model,
      HttpServletResponse response,
      Object... inputs) {
    Map<String, String> fieldErrors = new LinkedHashMap<>();
    List<String> invalidFields =
        Arrays.stream(inputs)
            .flatMap(input -> validator.validate(input).stream())
            .map(FormHandler::fieldOf)
            .toList();
    ErrorCode errorCode = ErrorCode.VALIDATION_FAILED;
    if (invalidFields.isEmpty()) {
      try {
        return Optional.of(action.get());
      } catch (BusinessException exception) {
        errorCode = exception.getErrorCode();
        if (errorCode == ErrorCode.NOT_FOUND || errorCode == ErrorCode.ACCESS_DENIED) {
          // Not about the input: the error page answers.
          throw exception;
        }
        addFieldError(fieldErrors, texts, exception);
      }
    } else {
      invalidFields.forEach(field -> fieldErrors.put(field, texts.fields().get(field)));
    }
    model.addAttribute(FIELD_ERRORS, fieldErrors);
    model.addAttribute(
        API_ERROR,
        new ApiErrorView(
            messageHelper.resolve(errorCode, LocaleContextHolder.getLocale()), errorCode.name()));
    response.setStatus(errorCode.getHttpStatus().value());
    return Optional.empty();
  }

  private static void addFieldError(
      Map<String, String> fieldErrors, FormTexts texts, BusinessException exception) {
    if (exception instanceof InvalidFieldException invalid) {
      FieldValidationError error = invalid.getFieldError();
      fieldErrors.put(error.field(), texts.of(error.field(), error.code()));
      return;
    }
    if (exception instanceof MissingFieldsException missing) {
      missing
          .getFieldErrors()
          .forEach(error -> fieldErrors.put(error.field(), texts.of(error.field(), error.code())));
      return;
    }
    FormTexts.FieldText text = texts.rules().get(exception.getErrorCode());
    if (text != null) {
      fieldErrors.put(text.field(), text.messageKey());
    }
  }

  private static String fieldOf(ConstraintViolation<?> violation) {
    return violation.getPropertyPath().iterator().next().getName();
  }
}
