package com.muhurdar.dto;

import com.muhurdar.core.clock.ClockConfig;
import com.muhurdar.model.Delegation;
import com.muhurdar.model.Role;
import java.time.Instant;
import java.time.OffsetDateTime;

/** A delegation with its status at the time of the request (docs/11-api-contract.md). */
public record DelegationResponse(
    Long id,
    UserRef fromUser,
    UserRef toUser,
    Role role,
    OffsetDateTime startsAt,
    OffsetDateTime endsAt,
    DelegationStatus status) {

  public static DelegationResponse from(Delegation delegation, Instant now) {
    return new DelegationResponse(
        delegation.getId(),
        UserRef.from(delegation.getFromUser()),
        UserRef.from(delegation.getToUser()),
        delegation.getRole(),
        OffsetDateTime.ofInstant(delegation.getStartsAt(), ClockConfig.ISTANBUL_ZONE),
        OffsetDateTime.ofInstant(delegation.getEndsAt(), ClockConfig.ISTANBUL_ZONE),
        DelegationStatus.at(now, delegation.getStartsAt(), delegation.getEndsAt()));
  }
}
