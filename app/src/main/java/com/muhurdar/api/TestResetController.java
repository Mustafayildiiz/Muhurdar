package com.muhurdar.api;

import com.muhurdar.service.SeedService;
import org.springframework.context.annotation.Profile;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

/**
 * Resets the database to the base seed dataset between automated test or agent scenarios. Exists
 * only in {@code test} and {@code faultlab} profiles (docs/11-api-contract.md).
 */
@RestController
@Profile({"test", "faultlab"})
@RequestMapping("/api/test")
public class TestResetController {

  private final SeedService seedService;

  public TestResetController(SeedService seedService) {
    this.seedService = seedService;
  }

  @PostMapping("/reset")
  public ResponseEntity<Void> reset() {
    seedService.resetAndSeed();
    return ResponseEntity.noContent().build();
  }
}
