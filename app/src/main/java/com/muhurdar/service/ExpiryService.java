package com.muhurdar.service;

import com.muhurdar.model.AuditAction;
import com.muhurdar.model.Delegation;
import com.muhurdar.model.UserPermission;
import com.muhurdar.repository.DelegationRepository;
import com.muhurdar.repository.UserPermissionRepository;
import java.time.Clock;
import java.time.Instant;
import java.util.Map;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * Records that permissions and delegations are over. It is not what makes them unusable: every use
 * checks their period itself (R10), also when this has not run for a while.
 */
@Service
public class ExpiryService {

  private final UserPermissionRepository userPermissionRepository;
  private final DelegationRepository delegationRepository;
  private final AuditService auditService;
  private final Clock clock;

  public ExpiryService(
      UserPermissionRepository userPermissionRepository,
      DelegationRepository delegationRepository,
      AuditService auditService,
      Clock clock) {
    this.userPermissionRepository = userPermissionRepository;
    this.delegationRepository = delegationRepository;
    this.auditService = auditService;
    this.clock = clock;
  }

  /** Closes everything that has ended since the last run, each one exactly once. */
  @Transactional
  public void closeExpired() {
    Instant now = clock.instant();
    for (UserPermission permission : userPermissionRepository.findUnrecordedExpired(now)) {
      permission.setExpiredAt(now);
      auditService.recordSystem(
          AuditAction.PERMISSION_EXPIRED,
          PermissionGranter.ENTITY_TYPE,
          permission.getId(),
          null,
          Map.of("userPermissionId", permission.getId()));
    }
    for (Delegation delegation : delegationRepository.findUnrecordedExpired(now)) {
      delegation.setClosedAt(now);
      auditService.recordSystem(
          AuditAction.DELEGATION_EXPIRED,
          DelegationService.ENTITY_TYPE,
          delegation.getId(),
          null,
          null);
    }
  }
}
