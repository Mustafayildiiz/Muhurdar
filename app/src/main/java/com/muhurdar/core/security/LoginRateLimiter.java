package com.muhurdar.core.security;

import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.util.ArrayDeque;
import java.util.Deque;
import java.util.HashMap;
import java.util.Map;
import org.springframework.core.env.Environment;
import org.springframework.core.env.Profiles;
import org.springframework.stereotype.Component;

/**
 * Limits login attempts to 20 per minute and client IP in the {@code demo} profile, where the
 * shared public accounts are exempt from the account lock (docs/06). Uses a sliding window kept in
 * memory; other profiles are not limited.
 */
@Component
public class LoginRateLimiter {

  static final int MAX_ATTEMPTS = 20;
  static final Duration WINDOW = Duration.ofMinutes(1);

  private final boolean enabled;
  private final Clock clock;
  private final Map<String, Deque<Instant>> attemptsByIp = new HashMap<>();
  private Instant lastCleanup = Instant.MIN;

  public LoginRateLimiter(Environment environment, Clock clock) {
    this.enabled = environment.acceptsProfiles(Profiles.of("demo"));
    this.clock = clock;
  }

  /** Counts an attempt and returns {@code false} when the address has used up its quota. */
  public synchronized boolean tryAcquire(String ipAddress) {
    if (!enabled) {
      return true;
    }
    Instant now = clock.instant();
    Instant windowStart = now.minus(WINDOW);
    if (lastCleanup.isBefore(windowStart)) {
      attemptsByIp.values().removeIf(attempts -> !attempts.peekLast().isAfter(windowStart));
      lastCleanup = now;
    }
    Deque<Instant> attempts = attemptsByIp.computeIfAbsent(ipAddress, key -> new ArrayDeque<>());
    while (!attempts.isEmpty() && !attempts.peekFirst().isAfter(windowStart)) {
      attempts.removeFirst();
    }
    if (attempts.size() >= MAX_ATTEMPTS) {
      return false;
    }
    attempts.addLast(now);
    return true;
  }

  synchronized int trackedAddressCount() {
    return attemptsByIp.size();
  }
}
