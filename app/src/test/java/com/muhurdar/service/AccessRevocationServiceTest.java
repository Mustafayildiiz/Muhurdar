package com.muhurdar.service;

import static org.junit.jupiter.api.Assertions.assertAll;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.Mockito.inOrder;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

import com.muhurdar.core.exception.BusinessException;
import com.muhurdar.core.exception.ErrorCode;
import com.muhurdar.core.security.CurrentUser;
import com.muhurdar.dto.AccessRevocationRequest;
import com.muhurdar.dto.ChangeDetail;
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
import com.muhurdar.support.MutableClock;
import java.nio.charset.StandardCharsets;
import java.time.Instant;
import java.time.LocalDate;
import java.util.Map;
import java.util.Optional;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.mockito.InOrder;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.context.support.ResourceBundleMessageSource;

class AccessRevocationServiceTest {

  private static final Instant NOW = Instant.parse("2026-12-24T09:00:00Z");
  private static final Long ID = 7L;
  private static final Long HELD = 50L;
  private static final AccessRevocationRequest REQUEST =
      new AccessRevocationRequest(HELD, " Görev\r\ndeğişti ");

  private final CurrentUser currentUser = mock(CurrentUser.class);
  private final ChangeService changeService = mock(ChangeService.class);
  private final RevocationPolicy policy = mock(RevocationPolicy.class);
  private final ChangeRepository changeRepository = mock(ChangeRepository.class);
  private final AccessRequestDetailRepository detailRepository =
      mock(AccessRequestDetailRepository.class);
  private final UserPermissionRepository userPermissionRepository =
      mock(UserPermissionRepository.class);
  private final AuditService auditService = mock(AuditService.class);
  private final ApplicationEventPublisher eventPublisher = mock(ApplicationEventPublisher.class);
  private final AccessRevocationService service =
      new AccessRevocationService(
          currentUser,
          changeService,
          policy,
          changeRepository,
          detailRepository,
          userPermissionRepository,
          auditService,
          eventPublisher,
          messages(),
          new MutableClock(NOW));

  private final User user = new User();
  private final User holder = new User();
  private final Permission permission = new Permission();
  private final UserPermission held = new UserPermission();
  private final Change record = new Change();
  private final ChangeDetail response = mock(ChangeDetail.class);

  @BeforeEach
  void prepare() {
    user.setLocale("tr");
    permission.setId(30L);
    permission.setCode("ERP.PAYMENT_APPROVE");
    permission.setRiskLevel(RiskLevel.HIGH);
    held.setId(HELD);
    held.setUser(holder);
    held.setPermission(permission);
    held.setValidUntil(Instant.parse("2027-01-07T21:00:00Z"));
    record.setId(ID);
    when(currentUser.require()).thenReturn(user);
    when(userPermissionRepository.findByIdForUpdate(HELD)).thenReturn(Optional.of(held));
    when(policy.isInScope(user, held)).thenReturn(true);
    when(changeService.newRecord(ChangeType.ACCESS_REVOKE, NOW)).thenReturn(record);
    when(changeService.toDetail(record, null, user)).thenReturn(response);
  }

  @Test
  @Tag("R7")
  @Tag("R10")
  void permissionEndsAtOnceAndTheRecordIsClosed() {
    assertSame(response, service.revoke(REQUEST));

    ArgumentCaptor<AccessRequestDetail> saved = ArgumentCaptor.forClass(AccessRequestDetail.class);
    verify(detailRepository).saveAndFlush(saved.capture());
    AccessRequestDetail detail = saved.getValue();
    assertAll(
        () -> assertEquals(NOW, held.getRevokedAt()),
        () -> assertSame(record, held.getRevokedByChange()),
        () -> assertNull(held.getExpiredAt()),
        () -> assertEquals(ChangeStatus.CLOSED, record.getStatus()),
        () -> assertEquals(Outcome.SUCCESS, record.getOutcome()),
        () -> assertEquals(RiskLevel.HIGH, record.getRiskLevel()),
        () -> assertEquals(RiskLevel.HIGH, record.getRiskFloor()),
        () -> assertEquals("ERP.PAYMENT_APPROVE yetkisinin erken geri alınması", record.getTitle()),
        () -> assertSame(record, detail.getChange()),
        () -> assertSame(holder, detail.getTargetUser()),
        () -> assertSame(permission, detail.getPermission()),
        () -> assertSame(held, detail.getUserPermission()),
        () -> assertEquals("Görev\ndeğişti", detail.getReason()),
        () -> assertEquals(LocalDate.of(2027, 1, 7), detail.getValidUntil(), "its last day"));
    InOrder order = inOrder(changeRepository, changeService, auditService);
    order.verify(changeRepository).save(record);
    order.verify(changeService).recordCreation(record);
    order
        .verify(auditService)
        .record(
            AuditAction.PERMISSION_REVOKED,
            "USER_PERMISSION",
            HELD,
            null,
            Map.of("userPermissionId", HELD, "revokeChangeId", ID));
    order
        .verify(auditService)
        .record(AuditAction.RESULT_RECORDED, "CHANGE", ID, null, Map.of("outcome", "SUCCESS"));
    order.verify(auditService).record(AuditAction.CHANGE_CLOSED, "CHANGE", ID, null, null);
    verify(eventPublisher).publishEvent(new PermissionRevokedEvent(HELD));
  }

  @Test
  void titleIsInTheLanguageOfWhoeverRevokes() {
    user.setLocale("en");

    service.revoke(REQUEST);

    assertEquals("Early revocation of the permission ERP.PAYMENT_APPROVE", record.getTitle());
  }

  @Test
  void unknownPermissionIsNotFound() {
    when(userPermissionRepository.findByIdForUpdate(HELD)).thenReturn(Optional.empty());

    assertRefused(ErrorCode.NOT_FOUND);
  }

  @Test
  @Tag("R7")
  void scopeIsCheckedBeforeTheState() {
    when(policy.isInScope(user, held)).thenReturn(false);
    held.setRevokedAt(NOW);

    assertRefused(ErrorCode.REVOKE_FORBIDDEN);
  }

  @Test
  @Tag("R10")
  void revokedOrExpiredPermissionCannotBeRevoked() {
    held.setRevokedAt(NOW.minusSeconds(1));
    assertRefused(ErrorCode.PERMISSION_ALREADY_REVOKED);

    held.setRevokedAt(null);
    held.setValidUntil(NOW);
    assertRefused(ErrorCode.PERMISSION_ALREADY_REVOKED);
  }

  @Test
  void permissionOfARecordIsTheGrantedOrTheRevokedOne() {
    when(changeService.requireVisible(ID, user)).thenReturn(record);
    record.setType(ChangeType.ACCESS_REQUEST);
    assertTrue(service.permissionOf(ID).isEmpty());

    when(userPermissionRepository.findByGrantedByChangeId(ID)).thenReturn(Optional.of(held));
    assertEquals(HELD, service.permissionOf(ID).orElseThrow().id());

    record.setType(ChangeType.ACCESS_REVOKE);
    assertTrue(service.permissionOf(ID).isEmpty());

    AccessRequestDetail detail = new AccessRequestDetail();
    detail.setUserPermission(held);
    when(detailRepository.findById(ID)).thenReturn(Optional.of(detail));
    assertEquals(HELD, service.permissionOf(ID).orElseThrow().id());
  }

  private void assertRefused(ErrorCode code) {
    BusinessException refused =
        assertThrows(BusinessException.class, () -> service.revoke(REQUEST));

    assertEquals(code, refused.getErrorCode());
    assertNull(held.getRevokedByChange());
    verifyNoInteractions(changeRepository, detailRepository, auditService);
  }

  private static ResourceBundleMessageSource messages() {
    ResourceBundleMessageSource source = new ResourceBundleMessageSource();
    source.setBasename("messages");
    source.setDefaultEncoding(StandardCharsets.UTF_8.name());
    source.setFallbackToSystemLocale(false);
    return source;
  }
}
