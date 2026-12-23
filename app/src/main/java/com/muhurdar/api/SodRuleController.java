package com.muhurdar.api;

import com.muhurdar.dto.SodRuleCreateRequest;
import com.muhurdar.dto.SodRuleResponse;
import com.muhurdar.service.SodRuleService;
import jakarta.validation.Valid;
import java.util.List;
import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

/** Segregation of duties REST endpoints. */
@RestController
@RequestMapping("/api/sod-rules")
public class SodRuleController {

  private final SodRuleService sodRuleService;

  public SodRuleController(SodRuleService sodRuleService) {
    this.sodRuleService = sodRuleService;
  }

  @GetMapping
  public List<SodRuleResponse> list() {
    return sodRuleService.list();
  }

  @PostMapping
  @ResponseStatus(HttpStatus.CREATED)
  public SodRuleResponse create(@Valid @RequestBody SodRuleCreateRequest body) {
    return sodRuleService.create(body);
  }

  @DeleteMapping("/{id}")
  @ResponseStatus(HttpStatus.NO_CONTENT)
  public void delete(@PathVariable Long id) {
    sodRuleService.delete(id);
  }
}
