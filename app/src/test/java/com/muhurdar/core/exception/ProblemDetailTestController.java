package com.muhurdar.core.exception;

import jakarta.validation.Valid;
import jakarta.validation.constraints.NotBlank;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

/** Test-only endpoints used to exercise {@link GlobalApiExceptionHandler}. */
@RestController
@RequestMapping("/api/test-support")
class ProblemDetailTestController {

  @GetMapping("/business-error")
  void businessError() {
    throw new BusinessException(ErrorCode.SELF_APPROVAL_FORBIDDEN);
  }

  @PostMapping("/validate")
  void validate(@Valid @RequestBody SampleRequest request) {}

  @GetMapping("/unexpected")
  void unexpected() {
    throw new IllegalStateException("secret-stack-info");
  }

  record SampleRequest(@NotBlank String title) {}
}
