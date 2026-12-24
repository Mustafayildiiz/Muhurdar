package com.muhurdar.service;

import static com.muhurdar.core.clock.ClockConfig.ISTANBUL_ZONE;

import com.muhurdar.core.exception.BusinessException;
import com.muhurdar.core.exception.ErrorCode;
import com.muhurdar.core.exception.InvalidFieldException;
import com.muhurdar.core.security.CurrentUser;
import com.muhurdar.dto.DelegationRequest;
import com.muhurdar.dto.DelegationResponse;
import com.muhurdar.dto.DelegationScope;
import com.muhurdar.dto.DelegationStatus;
import com.muhurdar.dto.UserRef;
import com.muhurdar.model.AuditAction;
import com.muhurdar.model.Delegation;
import com.muhurdar.model.Role;
import com.muhurdar.model.RoleEntity;
import com.muhurdar.model.User;
import com.muhurdar.repository.DelegationRepository;
import com.muhurdar.repository.UserRepository;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.OffsetDateTime;
import java.time.temporal.ChronoUnit;
import java.util.EnumMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/** Approvers appoint somebody with the same role to decide in their place for a while (FR-08). */
@Service
public class DelegationService {

  /** Longest period of a delegation. */
  static final Duration MAX_PERIOD = Duration.ofDays(30);

  static final String ENTITY_TYPE = "DELEGATION";
  private static final String TO_USER_ID = "toUserId";
  private static final String STARTS_AT = "startsAt";
  private static final String ENDS_AT = "endsAt";

  /** Later dates do not fit into the date fields of the pages. */
  private static final int MAX_YEAR = 9999;

  private static final Role[] APPROVER_ROLES = {Role.MANAGER, Role.SYSTEM_OWNER, Role.SECURITY};

  private final CurrentUser currentUser;
  private final DelegationRepository delegationRepository;
  private final UserRepository userRepository;
  private final AuditService auditService;
  private final Clock clock;

  public DelegationService(
      CurrentUser currentUser,
      DelegationRepository delegationRepository,
      UserRepository userRepository,
      AuditService auditService,
      Clock clock) {
    this.currentUser = currentUser;
    this.delegationRepository = delegationRepository;
    this.userRepository = userRepository;
    this.auditService = auditService;
    this.clock = clock;
  }

  /**
   * Delegations the user gave or received, the latest start first.
   *
   * @param scope null for both
   * @param status null for every status
   */
  @Transactional(readOnly = true)
  public List<DelegationResponse> list(DelegationScope scope, DelegationStatus status) {
    User user = requireApprover();
    Instant now = clock.instant();
    return delegationRepository.findGivenOrReceived(user.getId()).stream()
        .filter(delegation -> scope == null || scope == scopeOf(delegation, user))
        .map(delegation -> DelegationResponse.from(delegation, now))
        .filter(delegation -> status == null || status == delegation.status())
        .toList();
  }

  /** Who can stand in for the user, by the approver roles that the user holds. */
  @Transactional(readOnly = true)
  public Map<Role, List<UserRef>> candidates() {
    User user = requireApprover();
    Map<Role, List<UserRef>> candidates = new EnumMap<>(Role.class);
    for (Role role : APPROVER_ROLES) {
      if (holds(user, role)) {
        candidates.put(
            role,
            userRepository.findOtherActiveUsersWithRole(role, user.getId()).stream()
                .map(UserRef::from)
                .toList());
      }
    }
    return candidates;
  }

  @Transactional
  public DelegationResponse create(DelegationRequest request) {
    User giver = requireApprover();
    if (giver.getId().equals(request.toUserId())) {
      throw new BusinessException(ErrorCode.DELEGATION_SELF);
    }
    Role role = request.role();
    User delegate = findDelegate(request.toUserId());
    if (!List.of(APPROVER_ROLES).contains(role) || !holds(giver, role) || !holds(delegate, role)) {
      throw new BusinessException(ErrorCode.DELEGATION_INVALID_ROLE);
    }
    Instant now = clock.instant();
    Instant startsAt = instantOf(STARTS_AT, request.startsAt());
    Instant endsAt = instantOf(ENDS_AT, request.endsAt());
    checkPeriod(startsAt, endsAt, now);

    lock(giver);
    if (delegationRepository.existsOverlapping(giver.getId(), role, startsAt, endsAt, now)) {
      throw new BusinessException(ErrorCode.DELEGATION_OVERLAP);
    }
    Delegation delegation = new Delegation();
    delegation.setFromUser(giver);
    delegation.setToUser(delegate);
    delegation.setRole(role);
    delegation.setStartsAt(startsAt);
    delegation.setEndsAt(endsAt);
    delegation.setCreatedAt(now);
    delegationRepository.save(delegation);
    auditService.record(
        AuditAction.DELEGATION_CREATED,
        ENTITY_TYPE,
        delegation.getId(),
        null,
        snapshot(delegation));
    return DelegationResponse.from(delegation, now);
  }

  /**
   * Ends a delegation right now (R10). One that has not started yet never was in force, so it is
   * deleted; the audit event keeps its data.
   *
   * @return the delegation as it was before
   */
  @Transactional
  public DelegationResponse end(Long id) {
    User user = requireApprover();
    lock(user);
    Delegation delegation =
        delegationRepository
            .findById(id)
            .filter(found -> isGivenBy(user, found) || isReceivedBy(user, found))
            .orElseThrow(() -> new BusinessException(ErrorCode.NOT_FOUND));
    if (!isGivenBy(user, delegation)) {
      throw new BusinessException(ErrorCode.ACCESS_DENIED);
    }
    Instant now = clock.instant();
    DelegationResponse before = DelegationResponse.from(delegation, now);
    if (before.status() == DelegationStatus.EXPIRED) {
      throw new BusinessException(ErrorCode.INVALID_STATE_TRANSITION);
    }
    Map<String, Object> oldValue = snapshot(delegation);
    Map<String, Object> newValue = null;
    if (delegation.getStartsAt().isBefore(now)) {
      delegation.setEndsAt(now);
      delegation.setClosedAt(now);
      newValue = snapshot(delegation);
    } else {
      delegationRepository.delete(delegation);
    }
    auditService.record(AuditAction.DELEGATION_ENDED, ENTITY_TYPE, id, oldValue, newValue);
    return before;
  }

  private User requireApprover() {
    currentUser.requireAnyRole(APPROVER_ROLES);
    return currentUser.require();
  }

  /**
   * Changes of the delegations somebody gave run one after another. Two parallel requests could
   * otherwise both find that nothing overlaps.
   */
  private void lock(User giver) {
    userRepository.findByIdForUpdate(giver.getId());
  }

  private User findDelegate(Long id) {
    return userRepository
        .findById(id)
        .filter(User::isActive)
        .orElseThrow(() -> new InvalidFieldException(TO_USER_ID, "NOT_FOUND"));
  }

  /** The database keeps microseconds; rounding must not make an empty period out of a valid one. */
  private static Instant instantOf(String field, OffsetDateTime time) {
    if (time.getYear() > MAX_YEAR || time.getYear() < 1) {
      throw new InvalidFieldException(field, "INVALID");
    }
    return time.toInstant().truncatedTo(ChronoUnit.MICROS);
  }

  private static void checkPeriod(Instant startsAt, Instant endsAt, Instant now) {
    if (!endsAt.isAfter(startsAt)) {
      throw new InvalidFieldException(ENDS_AT, "NOT_AFTER_START");
    }
    if (endsAt.isAfter(startsAt.plus(MAX_PERIOD))) {
      throw new BusinessException(ErrorCode.DELEGATION_TOO_LONG);
    }
    if (!endsAt.isAfter(now)) {
      throw new InvalidFieldException(ENDS_AT, "IN_PAST");
    }
  }

  private static DelegationScope scopeOf(Delegation delegation, User user) {
    return isGivenBy(user, delegation) ? DelegationScope.GIVEN : DelegationScope.RECEIVED;
  }

  private static boolean isGivenBy(User user, Delegation delegation) {
    return delegation.getFromUser().getId().equals(user.getId());
  }

  private static boolean isReceivedBy(User user, Delegation delegation) {
    return delegation.getToUser().getId().equals(user.getId());
  }

  private static boolean holds(User user, Role role) {
    return user.getRoles().stream().map(RoleEntity::getName).anyMatch(role::equals);
  }

  private static Map<String, Object> snapshot(Delegation delegation) {
    Map<String, Object> values = new LinkedHashMap<>();
    values.put("fromUserId", delegation.getFromUser().getId());
    values.put(TO_USER_ID, delegation.getToUser().getId());
    values.put("role", delegation.getRole().name());
    values.put(
        STARTS_AT, OffsetDateTime.ofInstant(delegation.getStartsAt(), ISTANBUL_ZONE).toString());
    values.put(ENDS_AT, OffsetDateTime.ofInstant(delegation.getEndsAt(), ISTANBUL_ZONE).toString());
    return values;
  }
}
