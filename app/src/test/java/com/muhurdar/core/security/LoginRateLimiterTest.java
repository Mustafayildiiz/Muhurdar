package com.muhurdar.core.security;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.muhurdar.support.MutableClock;
import java.time.Duration;
import java.time.Instant;
import org.junit.jupiter.api.Test;
import org.springframework.mock.env.MockEnvironment;

class LoginRateLimiterTest {

  private final MutableClock clock = new MutableClock(Instant.parse("2026-12-22T09:00:00Z"));

  @Test
  void otherProfilesAreNotLimited() {
    LoginRateLimiter limiter = limiter("prod");

    for (int i = 0; i < 100; i++) {
      assertTrue(limiter.tryAcquire("10.0.0.1"));
    }
    assertEquals(0, limiter.trackedAddressCount());
  }

  @Test
  void windowSlidesInsteadOfResettingAtMinuteBoundaries() {
    LoginRateLimiter limiter = limiter("prod", "demo");
    assertTrue(limiter.tryAcquire("10.0.0.1"));
    clock.advance(Duration.ofSeconds(50));
    for (int i = 0; i < 19; i++) {
      assertTrue(limiter.tryAcquire("10.0.0.1"));
    }
    assertFalse(limiter.tryAcquire("10.0.0.1"));

    clock.advance(Duration.ofSeconds(10));
    assertTrue(limiter.tryAcquire("10.0.0.1"));
    assertFalse(limiter.tryAcquire("10.0.0.1"));
  }

  @Test
  void addressesAreLimitedSeparatelyAndForgottenWhenIdle() {
    LoginRateLimiter limiter = limiter("demo");
    for (int i = 0; i < 21; i++) {
      limiter.tryAcquire("10.0.0.1");
    }
    assertFalse(limiter.tryAcquire("10.0.0.1"));
    assertTrue(limiter.tryAcquire("10.0.0.2"));
    assertEquals(2, limiter.trackedAddressCount());

    clock.advance(Duration.ofMinutes(2));
    assertTrue(limiter.tryAcquire("10.0.0.3"));
    assertEquals(1, limiter.trackedAddressCount());
  }

  private LoginRateLimiter limiter(String... profiles) {
    MockEnvironment environment = new MockEnvironment();
    environment.setActiveProfiles(profiles);
    return new LoginRateLimiter(environment, clock);
  }
}
