package com.muhurdar.api;

import com.muhurdar.dto.AccessRevocationRequest;
import com.muhurdar.dto.ChangeDetail;
import com.muhurdar.service.AccessRevocationService;
import jakarta.validation.Valid;
import java.net.URI;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

/** Revokes permissions; the answer is the closed record of it. */
@RestController
@RequestMapping("/api/access-revocations")
public class AccessRevocationController {

  private final AccessRevocationService revocationService;

  public AccessRevocationController(AccessRevocationService revocationService) {
    this.revocationService = revocationService;
  }

  @PostMapping
  public ResponseEntity<ChangeDetail> revoke(@Valid @RequestBody AccessRevocationRequest body) {
    ChangeDetail revoked = revocationService.revoke(body);
    return ResponseEntity.created(URI.create(ChangeController.PATH + "/" + revoked.id()))
        .body(revoked);
  }
}
