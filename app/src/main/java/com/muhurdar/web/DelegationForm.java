package com.muhurdar.web;

import com.muhurdar.core.clock.ClockConfig;
import com.muhurdar.dto.DelegationRequest;
import com.muhurdar.model.Role;
import java.time.LocalDateTime;
import java.time.OffsetDateTime;
import org.springframework.format.annotation.DateTimeFormat;

/** Input of the dialog for a new delegation; the times are local times in Istanbul. */
public record DelegationForm(
    Long toUserId,
    Role role,
    @DateTimeFormat(iso = DateTimeFormat.ISO.DATE_TIME) LocalDateTime startsAt,
    @DateTimeFormat(iso = DateTimeFormat.ISO.DATE_TIME) LocalDateTime endsAt) {

  static DelegationForm startingAt(LocalDateTime startsAt) {
    return new DelegationForm(null, null, startsAt, null);
  }

  DelegationRequest toRequest() {
    return new DelegationRequest(toUserId, role, withOffset(startsAt), withOffset(endsAt));
  }

  private static OffsetDateTime withOffset(LocalDateTime time) {
    return time == null ? null : time.atZone(ClockConfig.ISTANBUL_ZONE).toOffsetDateTime();
  }
}
