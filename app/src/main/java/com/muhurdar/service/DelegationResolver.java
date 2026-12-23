package com.muhurdar.service;

import com.muhurdar.model.Role;
import com.muhurdar.model.User;
import com.muhurdar.repository.DelegationRepository;
import java.time.Clock;
import org.springframework.stereotype.Component;

/**
 * Tells who stands in for whom right now. The period is checked on every use (R10), whether or not
 * the scheduled job has closed an ended delegation yet.
 */
@Component
class DelegationResolver {

  private final DelegationRepository delegationRepository;
  private final Clock clock;

  DelegationResolver(DelegationRepository delegationRepository, Clock clock) {
    this.delegationRepository = delegationRepository;
    this.clock = clock;
  }

  boolean isDelegate(User user, User approver, Role role) {
    return delegationRepository.existsActive(approver.getId(), user.getId(), role, clock.instant());
  }

  boolean wasDelegate(User user, User approver, Role role) {
    return delegationRepository.existsByFromUserIdAndToUserIdAndRoleAndEndsAtLessThanEqual(
        approver.getId(), user.getId(), role, clock.instant());
  }
}
