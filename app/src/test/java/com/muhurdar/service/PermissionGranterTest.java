package com.muhurdar.service;

import static org.junit.jupiter.api.Assertions.assertAll;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.inOrder;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.verifyNoMoreInteractions;
import static org.mockito.Mockito.when;

import com.muhurdar.core.exception.BusinessException;
import com.muhurdar.core.exception.ErrorCode;
import com.muhurdar.model.AccessRequestDetail;
import com.muhurdar.model.AuditAction;
import com.muhurdar.model.Change;
import com.muhurdar.model.ChangeStatus;
import com.muhurdar.model.ChangeType;
import com.muhurdar.model.Outcome;
import com.muhurdar.model.Permission;
import com.muhurdar.model.RiskLevel;
import com.muhurdar.model.User;
import com.muhurdar.model.UserPermission;
import com.muhurdar.repository.AccessRequestDetailRepository;
import com.muhurdar.repository.ChangeRepository;
import com.muhurdar.repository.UserPermissionRepository;
import com.muhurdar.repository.UserRepository;
import com.muhurdar.support.MutableClock;
import java.nio.charset.StandardCharsets;
import java.time.Instant;
import java.time.LocalDate;
import java.util.Locale;
import java.util.Map;
import java.util.Optional;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.mockito.InOrder;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.context.support.ResourceBundleMessageSource;

class PermissionGranterTest {

  private static final Instant NOW = Instant.parse("2026-12-24T09:00:00Z");
  private static final Long ID = 7L;
  private static final Long TARGET = 2L;

  private final AccessRequestDetailRepository accessRequestRepository =
      mock(AccessRequestDetailRepository.class);
  private final UserRepository userRepository = mock(UserRepository.class);
  private final UserPermissionRepository userPermissionRepository =
      mock(UserPermissionRepository.class);
  private final SodPolicy sodPolicy = mock(SodPolicy.class);
  private final ChangeRepository changeRepository = mock(ChangeRepository.class);
  private final AuditService auditService = mock(AuditService.class);
  private final ApplicationEventPublisher eventPublisher = mock(ApplicationEventPublisher.class);
  private final PermissionGranter granter =
      new PermissionGranter(
          accessRequestRepository,
          userRepository,
          userPermissionRepository,
          new AccessDurationPolicy(new MutableClock(NOW)),
          sodPolicy,
          new ChangeTransitions(changeRepository, auditService, eventPublisher),
          auditService,
          eventPublisher,
          messages());

  private final Change change = new Change();
  private final User target = new User();
  private final Permission permission = new Permission();
  private final AccessRequestDetail detail = new AccessRequestDetail();

  @BeforeEach
  void prepare() {
    User requester = new User();
    requester.setId(1L);
    requester.setLocale("tr");
    target.setId(TARGET);
    permission.setId(30L);
    permission.setCode("ERP.PAYMENT_APPROVE");
    change.setId(ID);
    change.setType(ChangeType.ACCESS_REQUEST);
    change.setStatus(ChangeStatus.APPROVED);
    change.setRequester(requester);
    change.setRiskLevel(RiskLevel.HIGH);
    detail.setTargetUser(target);
    detail.setPermission(permission);
    detail.setValidUntil(LocalDate.of(2027, 1, 7));
    when(accessRequestRepository.findById(ID)).thenReturn(Optional.of(detail));
    when(userRepository.findByIdForUpdate(TARGET)).thenReturn(Optional.of(target));
    when(userRepository.existsByIdAndActiveTrue(TARGET)).thenReturn(true);
    when(userPermissionRepository.save(any()))
        .thenAnswer(
            call -> {
              call.<UserPermission>getArgument(0).setId(50L);
              return call.getArgument(0);
            });
  }

  @Test
  @Tag("R7")
  @Tag("R8")
  void permissionIsGrantedAndTheRecordClosed() {
    granter.grant(change, NOW);

    ArgumentCaptor<UserPermission> saved = ArgumentCaptor.forClass(UserPermission.class);
    verify(userPermissionRepository).save(saved.capture());
    UserPermission granted = saved.getValue();
    String note = "ERP.PAYMENT_APPROVE yetkisi otomatik olarak tanımlandı.";
    assertAll(
        () -> assertSame(target, granted.getUser()),
        () -> assertSame(permission, granted.getPermission()),
        () -> assertSame(change, granted.getGrantedByChange()),
        () -> assertEquals(Instant.parse("2027-01-07T21:00:00Z"), granted.getValidUntil()),
        () -> assertEquals(NOW, granted.getCreatedAt()),
        () -> assertEquals(ChangeStatus.CLOSED, change.getStatus()),
        () -> assertEquals(Outcome.SUCCESS, change.getOutcome()),
        () -> assertEquals(note, change.getResultNote()),
        () -> assertEquals(NOW, change.getUpdatedAt()));
    verify(changeRepository).saveAndFlush(change);
    InOrder order = inOrder(userRepository, sodPolicy, auditService);
    order.verify(userRepository).findByIdForUpdate(TARGET);
    order.verify(sodPolicy).conflictOf(target, permission, NOW);
    order
        .verify(auditService)
        .recordSystem(
            AuditAction.PERMISSION_GRANTED,
            "USER_PERMISSION",
            50L,
            null,
            Map.of(
                "userId",
                TARGET,
                "permissionId",
                30L,
                "validUntil",
                "2027-01-08T00:00+03:00",
                "changeId",
                ID));
    verifyClosed(order, "SUCCESS", note);
    verify(eventPublisher).publishEvent(new PermissionGrantedEvent(50L));
  }

  @Test
  @Tag("R7")
  @Tag("R8")
  void conflictThatHasArisenMeanwhilePreventsTheGrant() {
    Permission held = new Permission();
    held.setId(31L);
    held.setCode("ERP.INVOICE_CREATE");
    when(sodPolicy.conflictOf(target, permission, NOW)).thenReturn(Optional.of(held));

    granter.grant(change, NOW);

    verify(userPermissionRepository, never()).save(any());
    String note = change.getResultNote();
    assertAll(
        () -> assertEquals(ChangeStatus.CLOSED, change.getStatus()),
        () -> assertEquals(Outcome.FAILED_ROLLED_BACK, change.getOutcome()),
        () -> assertEquals(message("access.note.conflict", "tr"), note));
    InOrder order = inOrder(auditService);
    order
        .verify(auditService)
        .recordSystem(
            AuditAction.PERMISSION_GRANT_FAILED,
            "USER_PERMISSION",
            null,
            null,
            Map.of(
                "userId",
                TARGET,
                "permissionId",
                30L,
                "conflictingPermissionId",
                31L,
                "changeId",
                ID));
    verifyClosed(order, "FAILED_ROLLED_BACK", note);
    verify(eventPublisher).publishEvent(new PermissionGrantFailedEvent(ID, "ERP.PAYMENT_APPROVE"));
    verifyNoMoreInteractions(eventPublisher);
  }

  @Test
  void deactivatedUserGetsNoPermission() {
    when(userRepository.existsByIdAndActiveTrue(TARGET)).thenReturn(false);

    granter.grant(change, NOW);

    verify(userPermissionRepository, never()).save(any());
    assertEquals(ChangeStatus.CLOSED, change.getStatus());
    assertEquals(Outcome.FAILED_ROLLED_BACK, change.getOutcome());
    assertEquals(message("access.note.inactive", "tr"), change.getResultNote());
    verify(eventPublisher).publishEvent(new PermissionGrantFailedEvent(ID, "ERP.PAYMENT_APPROVE"));
  }

  @Test
  @Tag("R10")
  void requestThatWasApprovedTooLateGrantsNothing() {
    detail.setValidUntil(LocalDate.of(2026, 12, 23));
    change.getRequester().setLocale("en");

    granter.grant(change, NOW);

    verify(userPermissionRepository, never()).save(any());
    assertAll(
        () -> assertEquals(ChangeStatus.CLOSED, change.getStatus()),
        () -> assertEquals(Outcome.FAILED_ROLLED_BACK, change.getOutcome()),
        () -> assertEquals(message("access.note.too_late", "en"), change.getResultNote()));
    verify(auditService)
        .recordSystem(
            AuditAction.PERMISSION_GRANT_FAILED,
            "USER_PERMISSION",
            null,
            null,
            Map.of("userId", TARGET, "permissionId", 30L, "changeId", ID));
  }

  @Test
  void recordWithoutItsDetailsIsReported() {
    when(accessRequestRepository.findById(ID)).thenReturn(Optional.empty());

    BusinessException exception =
        assertThrows(BusinessException.class, () -> granter.grant(change, NOW));

    assertEquals(ErrorCode.NOT_FOUND, exception.getErrorCode());
    verifyNoInteractions(auditService, userPermissionRepository);
  }

  private void verifyClosed(InOrder order, String outcome, String note) {
    order
        .verify(auditService)
        .recordSystem(
            AuditAction.RESULT_RECORDED,
            "CHANGE",
            ID,
            null,
            Map.of("outcome", outcome, "resultNote", note));
    order.verify(auditService).recordSystem(AuditAction.CHANGE_CLOSED, "CHANGE", ID, null, null);
    verifyNoMoreInteractions(auditService);
  }

  private String message(String key, String locale) {
    return messages().getMessage(key, new Object[] {"ERP.PAYMENT_APPROVE"}, Locale.of(locale));
  }

  private static ResourceBundleMessageSource messages() {
    ResourceBundleMessageSource source = new ResourceBundleMessageSource();
    source.setBasename("messages");
    source.setDefaultEncoding(StandardCharsets.UTF_8.name());
    source.setFallbackToSystemLocale(false);
    return source;
  }
}
