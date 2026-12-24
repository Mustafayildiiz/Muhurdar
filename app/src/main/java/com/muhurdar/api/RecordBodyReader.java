package com.muhurdar.api;

import com.muhurdar.core.exception.BusinessException;
import com.muhurdar.core.exception.ErrorCode;
import org.springframework.stereotype.Component;
import org.springframework.validation.BeanPropertyBindingResult;
import org.springframework.validation.BindException;
import org.springframework.validation.BindingResult;
import org.springframework.validation.SmartValidator;
import tools.jackson.core.JacksonException;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;

/**
 * Reads a body whose type depends on the record it is for. Problems are reported like the ones of
 * an argument with {@code @Valid @RequestBody}.
 */
@Component
class RecordBodyReader {

  private final JsonMapper jsonMapper;
  private final SmartValidator validator;

  RecordBodyReader(JsonMapper jsonMapper, SmartValidator validator) {
    this.jsonMapper = jsonMapper;
    this.validator = validator;
  }

  <T> T read(JsonNode body, Class<T> type) throws BindException {
    T request;
    try {
      request = jsonMapper.treeToValue(body, type);
    } catch (JacksonException exception) {
      throw new BusinessException(ErrorCode.VALIDATION_FAILED);
    }
    if (request == null) {
      throw new BusinessException(ErrorCode.VALIDATION_FAILED);
    }
    BindingResult result = new BeanPropertyBindingResult(request, "body");
    validator.validate(request, result);
    if (result.hasErrors()) {
      throw new BindException(result);
    }
    return request;
  }
}
