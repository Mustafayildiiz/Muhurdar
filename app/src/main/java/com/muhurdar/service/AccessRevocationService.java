package com.muhurdar.service;

import static com.muhurdar.core.clock.ClockConfig.ISTANBUL_ZONE;

import com.muhurdar.core.exception.BusinessException;
import com.muhurdar.core.exception.ErrorCode;
import com.muhurdar.core.security.CurrentUser;
import com.muhurdar.dto.AccessRevocationRequest;
import com.muhurdar.dto.ChangeDetail;
import com.muhurdar.dto.UserPermissionResponse;
import com.muhurdar.model.AccessRequestDetail;
import com.muhurdar.model.AuditAction;
import com.muhurdar.model.Change;
import com.muhurdar.model.ChangeStatus;
import com.muhurdar.model.ChangeType;
import com.muhurdar.model.Outcome;
import com.muhurdar.model.Permission;
import com.muhurdar.model.User;
import com.muhurdar.model.UserPermission;
import com.muhurdar.repository.AccessRequestDetailRepository;
import com.muhurdar.repository.ChangeRepository;
import com.muhurdar.repository.UserPermissionRepository;
import java.time.Clock;
import java.time.Instant;
import java.time.LocalDate;
import java.util.LinkedHashMap;
import java.util.Locale;
import java.util.Map;
import java.util.Optional;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.context.MessageSource;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * Takes permissions back before they end. That needs no approval: the record that documents it is
 * created, carried out and closed at once (docs/02, "Durum akışı").
 */
@Service
public class AccessRevocationService {

  static final String TITLE = "access.revocation.title";

  private final CurrentUser currentUser;
  private final ChangeService changeService;
  private final RevocationPolicy revocationPolicy;
  private final ChangeRepository changeRepository;
  private final AccessRequestDetailRepository detailRepository;
  private final UserPermissionRepository userPermissionRepository;
  private final AuditService auditService;
  private final ApplicationEventPublisher eventPublisher;
  private final MessageSource messageSource;
  private final Clock clock;

  public AccessRevocationService(
      CurrentUser currentUser,
      ChangeService changeService,
      RevocationPolicy revocationPolicy,
      ChangeRepository changeRepository,
      AccessRequestDetailRepository detailRepository,
      UserPermissionRepository userPermissionRepository,
      AuditService auditService,
      ApplicationEventPublisher eventPublisher,
      MessageSource messageSource,
      Clock clock) {
    this.currentUser = currentUser;
    this.changeService = changeService;
    this.revocationPolicy = revocationPolicy;
    this.changeRepository = changeRepository;
    this.detailRepository = detailRepository;
    this.userPermissionRepository = userPermissionRepository;
    this.auditService = auditService;
    this.eventPublisher = eventPublisher;
    this.messageSource = messageSource;
    this.clock = clock;
  }

  /** Revokes exactly the given permission; the user may hold the same one a second time. */
  @Transactional
  public ChangeDetail revoke(AccessRevocationRequest request) {
    User user = currentUser.require();
    // Locked before anything is read: of two parallel requests the second one has to see that the
    // permission is gone.
    UserPermission held =
        userPermissionRepository
            .findByIdForUpdate(request.userPermissionId())
            .orElseThrow(() -> new BusinessException(ErrorCode.NOT_FOUND));
    if (!revocationPolicy.isInScope(user, held)) {
      throw new BusinessException(ErrorCode.REVOKE_FORBIDDEN);
    }
    Instant now = clock.instant();
    if (!UserPermissionService.isActive(held, now)) {
      throw new BusinessException(ErrorCode.PERMISSION_ALREADY_REVOKED);
    }

    // Whoever may revoke may also open this record, whatever roles that person has.
    Change change = changeService.newRecord(ChangeType.ACCESS_REVOKE, now);
    Permission permission = held.getPermission();
    change.setTitle(
        messageSource.getMessage(
            TITLE, new Object[] {permission.getCode()}, Locale.of(user.getLocale())));
    change.setRiskLevel(permission.getRiskLevel());
    change.setRiskFloor(permission.getRiskLevel());
    change.setOutcome(Outcome.SUCCESS);
    change.setStatus(ChangeStatus.CLOSED);
    changeRepository.save(change);
    AccessRequestDetail detail = new AccessRequestDetail();
    detail.setChange(change);
    detail.setTargetUser(held.getUser());
    detail.setPermission(permission);
    detail.setValidUntil(lastDayOf(held));
    detail.setReason(ChangeService.textOf(request.reason()));
    detail.setUserPermission(held);
    held.setRevokedAt(now);
    held.setRevokedByChange(change);
    detailRepository.saveAndFlush(detail);

    changeService.recordCreation(change);
    Map<String, Object> revoked = new LinkedHashMap<>();
    revoked.put("userPermissionId", held.getId());
    revoked.put("revokeChangeId", change.getId());
    auditService.record(
        AuditAction.PERMISSION_REVOKED, PermissionGranter.ENTITY_TYPE, held.getId(), null, revoked);
    auditService.record(
        AuditAction.RESULT_RECORDED,
        ChangeService.ENTITY_TYPE,
        change.getId(),
        null,
        Map.of("outcome", Outcome.SUCCESS.name()));
    auditService.record(
        AuditAction.CHANGE_CLOSED, ChangeService.ENTITY_TYPE, change.getId(), null, null);
    eventPublisher.publishEvent(new PermissionRevokedEvent(held.getId()));
    // Not looked up by its id: an administrator sees no records, not even this one.
    return changeService.toDetail(change, null, user);
  }

  /** The permission that a record has granted or revoked; empty when there is none. */
  @Transactional(readOnly = true)
  public Optional<UserPermissionResponse> permissionOf(Long changeId) {
    Change change = changeService.requireVisible(changeId, currentUser.require());
    Optional<UserPermission> permission =
        change.getType() == ChangeType.ACCESS_REVOKE
            ? detailRepository.findById(changeId).map(AccessRequestDetail::getUserPermission)
            : userPermissionRepository.findByGrantedByChangeId(changeId);
    return permission.map(held -> UserPermissionService.toResponse(held, clock.instant()));
  }

  /** A permission that ends at midnight is valid until the day before. */
  private static LocalDate lastDayOf(UserPermission permission) {
    return LocalDate.ofInstant(permission.getValidUntil().minusNanos(1), ISTANBUL_ZONE);
  }
}
