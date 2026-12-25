package com.muhurdar.service;

import com.muhurdar.core.security.CurrentUser;
import com.muhurdar.dto.AuditFilter;
import com.muhurdar.dto.AuditLogResponse;
import com.muhurdar.dto.DashboardResponse;
import com.muhurdar.dto.DelegationScope;
import com.muhurdar.dto.DelegationStatus;
import com.muhurdar.dto.OutcomeCount;
import com.muhurdar.dto.UserPermissionResponse;
import com.muhurdar.model.Outcome;
import com.muhurdar.model.Role;
import com.muhurdar.model.User;
import com.muhurdar.repository.ChangeRepository;
import java.time.Clock;
import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.EnumMap;
import java.util.List;
import java.util.Map;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Sort;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * Puts the start page together. Every section comes from the service of its list, so the numbers
 * are the ones of the lists.
 */
@Service
public class DashboardService {

  /** Entries of a section; the lists have the rest. */
  static final int MAX_ROWS = 5;

  static final int OUTCOME_DAYS = 90;

  private static final Sort LATEST = Sort.by(Sort.Direction.DESC, "createdAt", "id");

  private final CurrentUser currentUser;
  private final ChangeDecisionService decisionService;
  private final DelegationService delegationService;
  private final ChangeService changeService;
  private final UserPermissionService permissionService;
  private final AuditService auditService;
  private final ChangeRepository changeRepository;
  private final Clock clock;

  public DashboardService(
      CurrentUser currentUser,
      ChangeDecisionService decisionService,
      DelegationService delegationService,
      ChangeService changeService,
      UserPermissionService permissionService,
      AuditService auditService,
      ChangeRepository changeRepository,
      Clock clock) {
    this.currentUser = currentUser;
    this.decisionService = decisionService;
    this.delegationService = delegationService;
    this.changeService = changeService;
    this.permissionService = permissionService;
    this.auditService = auditService;
    this.changeRepository = changeRepository;
    this.clock = clock;
  }

  /** The sections of all roles of the user. */
  @Transactional(readOnly = true)
  public DashboardResponse overview() {
    User user = currentUser.require();
    boolean approver = currentUser.hasAnyRole(Role.MANAGER, Role.SYSTEM_OWNER, Role.SECURITY);
    boolean creator = approver || currentUser.hasAnyRole(Role.EMPLOYEE);
    boolean auditor = currentUser.hasAnyRole(Role.AUDITOR);
    PageRequest firstRows = PageRequest.of(0, MAX_ROWS);
    return new DashboardResponse(
        approver ? decisionService.pending(firstRows) : null,
        approver ? delegationService.list(DelegationScope.RECEIVED, DelegationStatus.ACTIVE) : null,
        creator ? changeService.openRecords(firstRows) : null,
        creator || currentUser.hasAnyRole(Role.ADMIN) ? expiringPermissionsOf(user) : null,
        creator || auditor ? changeService.countByStatus() : null,
        auditor ? recentOutcomes() : null,
        auditor ? recentAudit() : null);
  }

  private List<UserPermissionResponse> expiringPermissionsOf(User user) {
    return permissionService.list(user.getId(), true).stream()
        .filter(UserPermissionResponse::expiresSoon)
        .toList();
  }

  private Map<Outcome, Long> recentOutcomes() {
    Instant from = clock.instant().minus(OUTCOME_DAYS, ChronoUnit.DAYS);
    Map<Outcome, Long> counts = new EnumMap<>(Outcome.class);
    for (Outcome outcome : Outcome.values()) {
      counts.put(outcome, 0L);
    }
    for (OutcomeCount count : changeRepository.countOutcomesRecordedSince(from)) {
      counts.put(count.outcome(), count.records());
    }
    return counts;
  }

  private List<AuditLogResponse> recentAudit() {
    return auditService.search(AuditFilter.none(), PageRequest.of(0, MAX_ROWS, LATEST)).content();
  }
}
