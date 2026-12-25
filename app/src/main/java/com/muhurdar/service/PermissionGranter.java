package com.muhurdar.service;

import static com.muhurdar.core.clock.ClockConfig.ISTANBUL_ZONE;

import com.muhurdar.core.exception.BusinessException;
import com.muhurdar.core.exception.ErrorCode;
import com.muhurdar.model.AccessRequestDetail;
import com.muhurdar.model.AuditAction;
import com.muhurdar.model.Change;
import com.muhurdar.model.ChangeStatus;
import com.muhurdar.model.Outcome;
import com.muhurdar.model.Permission;
import com.muhurdar.model.User;
import com.muhurdar.model.UserPermission;
import com.muhurdar.repository.AccessRequestDetailRepository;
import com.muhurdar.repository.UserPermissionRepository;
import com.muhurdar.repository.UserRepository;
import java.time.Instant;
import java.time.OffsetDateTime;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Optional;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.context.MessageSource;
import org.springframework.stereotype.Component;

/**
 * Carries out an access request after its last approval: grants the permission and closes the
 * record (docs/02, "Durum akışı"). The application does that by itself, so its events have no
 * actor.
 */
@Component
class PermissionGranter {

  static final String GRANTED = "access.note.granted";
  static final String CONFLICT = "access.note.conflict";
  static final String TOO_LATE = "access.note.too_late";
  static final String INACTIVE = "access.note.inactive";

  /** Message keys of the result notes. */
  static final List<String> NOTES = List.of(GRANTED, CONFLICT, TOO_LATE, INACTIVE);

  static final String ENTITY_TYPE = "USER_PERMISSION";

  private final AccessRequestDetailRepository accessRequestRepository;
  private final UserRepository userRepository;
  private final UserPermissionRepository userPermissionRepository;
  private final AccessDurationPolicy durationPolicy;
  private final SodPolicy sodPolicy;
  private final ChangeTransitions transitions;
  private final AuditService auditService;
  private final ApplicationEventPublisher eventPublisher;
  private final MessageSource messageSource;

  PermissionGranter(
      AccessRequestDetailRepository accessRequestRepository,
      UserRepository userRepository,
      UserPermissionRepository userPermissionRepository,
      AccessDurationPolicy durationPolicy,
      SodPolicy sodPolicy,
      ChangeTransitions transitions,
      AuditService auditService,
      ApplicationEventPublisher eventPublisher,
      MessageSource messageSource) {
    this.accessRequestRepository = accessRequestRepository;
    this.userRepository = userRepository;
    this.userPermissionRepository = userPermissionRepository;
    this.durationPolicy = durationPolicy;
    this.sodPolicy = sodPolicy;
    this.transitions = transitions;
    this.auditService = auditService;
    this.eventPublisher = eventPublisher;
    this.messageSource = messageSource;
  }

  /**
   * Grants the permission of an approved request, unless the target user has been deactivated or
   * has got one that excludes it (R8), or the requested period is over; then the record ends
   * without a permission.
   */
  void grant(Change change, Instant now) {
    AccessRequestDetail request =
        accessRequestRepository
            .findById(change.getId())
            .orElseThrow(() -> new BusinessException(ErrorCode.NOT_FOUND));
    // Parallel grants to one user wait here, so that each one sees what the other has granted.
    User target =
        userRepository
            .findByIdForUpdate(request.getTargetUser().getId())
            .orElseThrow(() -> new BusinessException(ErrorCode.NOT_FOUND));
    Permission permission = request.getPermission();
    Map<String, Object> event = new LinkedHashMap<>();
    event.put("userId", target.getId());
    event.put("permissionId", permission.getId());

    Optional<Permission> conflict = sodPolicy.conflictOf(target, permission, now);
    Instant validUntil =
        durationPolicy.expiryOf(request.getValidUntil(), change.getRiskLevel(), now);
    String obstacle = null;
    // Asked again: the user may have been loaded before a parallel deactivation.
    if (!userRepository.existsByIdAndActiveTrue(target.getId())) {
      obstacle = INACTIVE;
    } else if (conflict.isPresent()) {
      obstacle = CONFLICT;
    } else if (!validUntil.isAfter(now)) {
      obstacle = TOO_LATE;
    }
    if (obstacle != null) {
      conflict.ifPresent(held -> event.put("conflictingPermissionId", held.getId()));
      event.put(ChangeTransitions.CHANGE_ID, change.getId());
      auditService.recordSystem(
          AuditAction.PERMISSION_GRANT_FAILED, ENTITY_TYPE, null, null, event);
      close(change, Outcome.FAILED_ROLLED_BACK, obstacle, permission, now);
      eventPublisher.publishEvent(
          new PermissionGrantFailedEvent(change.getId(), permission.getCode()));
      return;
    }

    UserPermission granted = new UserPermission();
    granted.setUser(target);
    granted.setPermission(permission);
    granted.setGrantedByChange(change);
    granted.setValidUntil(validUntil);
    granted.setCreatedAt(now);
    userPermissionRepository.save(granted);
    event.put("validUntil", OffsetDateTime.ofInstant(validUntil, ISTANBUL_ZONE).toString());
    event.put(ChangeTransitions.CHANGE_ID, change.getId());
    auditService.recordSystem(
        AuditAction.PERMISSION_GRANTED, ENTITY_TYPE, granted.getId(), null, event);
    close(change, Outcome.SUCCESS, GRANTED, permission, now);
    eventPublisher.publishEvent(new PermissionGrantedEvent(granted.getId()));
  }

  /** Implemented and closed at once: nobody has to record the result of an access request. */
  private void close(
      Change change, Outcome outcome, String noteKey, Permission permission, Instant now) {
    // The note is part of the record, so it is in the language of whoever opened the record.
    Locale locale = Locale.of(change.getRequester().getLocale());
    String note = messageSource.getMessage(noteKey, new Object[] {permission.getCode()}, locale);
    change.setOutcome(outcome);
    change.setResultNote(note);
    change.setStatus(ChangeStatus.CLOSED);
    transitions.store(change, now);
    auditService.recordSystem(
        AuditAction.RESULT_RECORDED,
        ChangeService.ENTITY_TYPE,
        change.getId(),
        null,
        Map.of("outcome", outcome.name(), "resultNote", note));
    auditService.recordSystem(
        AuditAction.CHANGE_CLOSED, ChangeService.ENTITY_TYPE, change.getId(), null, null);
  }
}
