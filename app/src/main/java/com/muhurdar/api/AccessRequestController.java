package com.muhurdar.api;

import com.muhurdar.dto.AccessRequestRequest;
import com.muhurdar.dto.ChangeDetail;
import com.muhurdar.service.AccessRequestService;
import jakarta.validation.Valid;
import java.net.URI;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

/** Opens access requests; from then on they are records like the others ({@code /api/changes}). */
@RestController
@RequestMapping("/api/access-requests")
public class AccessRequestController {

  private final AccessRequestService accessRequestService;

  public AccessRequestController(AccessRequestService accessRequestService) {
    this.accessRequestService = accessRequestService;
  }

  @PostMapping
  public ResponseEntity<ChangeDetail> create(@Valid @RequestBody AccessRequestRequest body) {
    ChangeDetail created = accessRequestService.create(body);
    return ResponseEntity.created(URI.create(ChangeController.PATH + "/" + created.id()))
        .body(created);
  }
}
