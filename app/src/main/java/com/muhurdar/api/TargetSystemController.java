package com.muhurdar.api;

import com.muhurdar.dto.PermissionCreateRequest;
import com.muhurdar.dto.PermissionRef;
import com.muhurdar.dto.SystemCreateRequest;
import com.muhurdar.dto.SystemResponse;
import com.muhurdar.dto.SystemUpdateRequest;
import com.muhurdar.service.TargetSystemService;
import jakarta.validation.Valid;
import java.util.List;
import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PatchMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

/** Target system and permission REST endpoints. */
@RestController
@RequestMapping("/api/systems")
public class TargetSystemController {

  private final TargetSystemService targetSystemService;

  public TargetSystemController(TargetSystemService targetSystemService) {
    this.targetSystemService = targetSystemService;
  }

  @GetMapping
  public List<SystemResponse> list() {
    return targetSystemService.list();
  }

  @PostMapping
  @ResponseStatus(HttpStatus.CREATED)
  public SystemResponse create(@Valid @RequestBody SystemCreateRequest body) {
    return targetSystemService.create(body);
  }

  @PatchMapping("/{id}")
  public SystemResponse update(
      @PathVariable Long id, @Valid @RequestBody SystemUpdateRequest body) {
    return targetSystemService.update(id, body);
  }

  @PostMapping("/{id}/permissions")
  @ResponseStatus(HttpStatus.CREATED)
  public PermissionRef definePermission(
      @PathVariable Long id, @Valid @RequestBody PermissionCreateRequest body) {
    return targetSystemService.definePermission(id, body);
  }
}
