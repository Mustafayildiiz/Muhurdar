package com.muhurdar.core.clock;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.time.Clock;
import java.time.Instant;
import java.time.ZoneId;
import java.time.ZoneOffset;
import java.util.concurrent.CompletableFuture;
import org.junit.jupiter.api.Test;

class ApplicationClockTest {

  private static final Instant NOW = Instant.parse("2026-12-30T09:00:00Z");
  private static final Instant PAST = Instant.parse("2026-11-01T09:00:00Z");
  private static final ZoneId ISTANBUL = ZoneId.of("Europe/Istanbul");

  private final Clock clock = new ApplicationClock(Clock.fixed(NOW, ISTANBUL));

  @Test
  void onlyTheActionHappensAtTheOtherMoment() {
    ApplicationClock.runAt(
        PAST,
        () -> {
          assertEquals(PAST, clock.instant());
          assertEquals(PAST, clock.withZone(ZoneOffset.UTC).instant());
          assertEquals(NOW, CompletableFuture.supplyAsync(clock::instant).join());
        });

    assertEquals(NOW, clock.instant());
    assertTrue(ApplicationClock.moment().isEmpty());
  }

  @Test
  void failedActionDoesNotKeepTheMoment() {
    Runnable failing =
        () -> {
          throw new IllegalStateException();
        };

    assertThrows(IllegalStateException.class, () -> ApplicationClock.runAt(PAST, failing));

    assertEquals(NOW, clock.instant());
  }

  @Test
  void zoneIsThatOfTheSystemClock() {
    assertEquals(ISTANBUL, clock.getZone());
    assertEquals(ZoneOffset.UTC, clock.withZone(ZoneOffset.UTC).getZone());
  }
}
