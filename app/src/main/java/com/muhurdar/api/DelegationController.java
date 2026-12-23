package com.muhurdar.api;

import com.muhurdar.dto.DelegationRequest;
import com.muhurdar.dto.DelegationResponse;
import com.muhurdar.dto.DelegationScope;
import com.muhurdar.dto.DelegationStatus;
import com.muhurdar.service.DelegationService;
import jakarta.validation.Valid;
import java.util.List;
import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

/** Delegation REST endpoints of the approvers. */
@RestController
@RequestMapping("/api/delegations")
public class DelegationController {

  private final DelegationService delegationService;

  public DelegationController(DelegationService delegationService) {
    this.delegationService = delegationService;
  }

  @GetMapping
  public List<DelegationResponse> list(
      @RequestParam(required = false) DelegationScope scope,
      @RequestParam(required = false) DelegationStatus status) {
    return delegationService.list(scope, status);
  }

  @PostMapping
  @ResponseStatus(HttpStatus.CREATED)
  public DelegationResponse create(@Valid @RequestBody DelegationRequest body) {
    return delegationService.create(body);
  }

  @DeleteMapping("/{id}")
  @ResponseStatus(HttpStatus.NO_CONTENT)
  public void end(@PathVariable Long id) {
    delegationService.end(id);
  }
}
