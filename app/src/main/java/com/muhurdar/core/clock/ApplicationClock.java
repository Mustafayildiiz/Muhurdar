package com.muhurdar.core.clock;

import java.time.Clock;
import java.time.Instant;
import java.time.ZoneId;
import java.util.Optional;

/**
 * The system time, except for work that is told to happen at another moment: the sample records of
 * the demo go through the same services as real ones, but in the past.
 */
public final class ApplicationClock extends Clock {

  private static final ScopedValue<Instant> MOMENT = ScopedValue.newInstance();

  private final Clock system;

  ApplicationClock(Clock system) {
    this.system = system;
  }

  /** Runs the action as if it were that moment; other threads keep the present time. */
  public static void runAt(Instant moment, Runnable action) {
    ScopedValue.where(MOMENT, moment).run(action);
  }

  /** The moment of {@link #runAt}; empty in all other code. */
  public static Optional<Instant> moment() {
    return MOMENT.isBound() ? Optional.of(MOMENT.get()) : Optional.empty();
  }

  @Override
  public Instant instant() {
    return moment().orElseGet(system::instant);
  }

  @Override
  public ZoneId getZone() {
    return system.getZone();
  }

  @Override
  public Clock withZone(ZoneId zone) {
    return new ApplicationClock(system.withZone(zone));
  }
}
