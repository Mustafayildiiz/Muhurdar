package com.muhurdar.service;

import static org.junit.jupiter.api.Assertions.assertAll;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertInstanceOf;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import com.muhurdar.core.exception.BusinessException;
import com.muhurdar.core.exception.ErrorCode;
import com.muhurdar.core.exception.FieldValidationError;
import com.muhurdar.core.exception.InvalidFieldException;
import com.muhurdar.core.security.CurrentUser;
import com.muhurdar.dto.AccessRequestPreview;
import com.muhurdar.dto.AccessRequestRequest;
import com.muhurdar.dto.ChangeDetail;
import com.muhurdar.mapper.ChangeMapperImpl;
import com.muhurdar.model.AccessRequestDetail;
import com.muhurdar.model.ApprovalStep;
import com.muhurdar.model.Change;
import com.muhurdar.model.ChangeType;
import com.muhurdar.model.Permission;
import com.muhurdar.model.RiskLevel;
import com.muhurdar.model.Role;
import com.muhurdar.model.TargetSystem;
import com.muhurdar.model.User;
import com.muhurdar.repository.AccessRequestDetailRepository;
import com.muhurdar.repository.ChangeRepository;
import com.muhurdar.repository.PermissionRepository;
import com.muhurdar.repository.UserRepository;
import com.muhurdar.support.MutableClock;
import java.time.Instant;
import java.time.LocalDate;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.mockito.ArgumentCaptor;

class AccessRequestServiceTest {

  private static final Instant NOW = Instant.parse("2026-12-24T09:00:00Z");
  private static final LocalDate TODAY = LocalDate.of(2026, 12, 24);
  private static final Long ID = 7L;
  private static final Long TARGET = 2L;
  private static final Long PERMISSION = 30L;

  private final CurrentUser currentUser = mock(CurrentUser.class);
  private final ChangeService changeService = mock(ChangeService.class);
  private final ChangeRepository changeRepository = mock(ChangeRepository.class);
  private final AccessRequestDetailRepository accessRequestRepository =
      mock(AccessRequestDetailRepository.class);
  private final UserRepository userRepository = mock(UserRepository.class);
  private final PermissionRepository permissionRepository = mock(PermissionRepository.class);
  private final UserPermissionService userPermissionService = mock(UserPermissionService.class);
  private final ApprovalChainFactory chainFactory = mock(ApprovalChainFactory.class);
  private final SodPolicy sodPolicy = mock(SodPolicy.class);
  private final MutableClock clock = new MutableClock(NOW);
  private final AccessRequestService service =
      new AccessRequestService(
          currentUser,
          changeService,
          changeRepository,
          accessRequestRepository,
          userRepository,
          permissionRepository,
          userPermissionService,
          chainFactory,
          new AccessDurationPolicy(clock),
          sodPolicy,
          new ChangeMapperImpl(),
          clock);

  private final User requester = user(1L, "Mehmet Kaya");
  private final User target = user(TARGET, "Zeynep Arslan");
  private final TargetSystem system = new TargetSystem();
  private final Permission permission = new Permission();
  private final Change change = new Change();
  private final AccessRequestDetail detail = new AccessRequestDetail();
  private final ChangeDetail expected = mock(ChangeDetail.class);

  @BeforeEach
  void prepare() {
    permission.setId(PERMISSION);
    permission.setCode("ERP.INVOICE_CREATE");
    permission.setRiskLevel(RiskLevel.MEDIUM);
    permission.setSystem(system);
    change.setId(ID);
    change.setRequester(requester);
    when(currentUser.require()).thenReturn(requester);
    when(userRepository.findById(TARGET)).thenReturn(Optional.of(target));
    when(permissionRepository.findById(PERMISSION)).thenReturn(Optional.of(permission));
    when(changeService.newDraft(ChangeType.ACCESS_REQUEST)).thenReturn(change);
    when(changeService.lockForEdit(ID, requester, ChangeType.ACCESS_REQUEST, 3L))
        .thenReturn(change);
    when(changeService.detail(ID)).thenReturn(expected);
    when(accessRequestRepository.findById(ID)).thenReturn(Optional.of(detail));
  }

  @Test
  @Tag("R7")
  void draftTakesItsFloorFromThePermission() {
    assertSame(expected, service.create(request(30, RiskLevel.HIGH)));

    ArgumentCaptor<AccessRequestDetail> saved = ArgumentCaptor.forClass(AccessRequestDetail.class);
    verify(accessRequestRepository).saveAndFlush(saved.capture());
    verify(changeRepository).save(change);
    verify(changeService).recordCreation(change);
    assertAll(
        () -> assertEquals("Fatura girişi", change.getTitle()),
        () -> assertEquals(RiskLevel.HIGH, change.getRiskLevel()),
        () -> assertEquals(RiskLevel.MEDIUM, change.getRiskFloor()),
        () -> assertSame(change, saved.getValue().getChange()),
        () -> assertSame(target, saved.getValue().getTargetUser()),
        () -> assertSame(permission, saved.getValue().getPermission()),
        () -> assertEquals(TODAY.plusDays(30), saved.getValue().getValidUntil()),
        () -> assertEquals("Ay sonu", saved.getValue().getReason()));
  }

  @ParameterizedTest
  @Tag("R11")
  @CsvSource({
    "MEDIUM, 91, DURATION_LIMIT_EXCEEDED",
    "HIGH, 31, DURATION_LIMIT_EXCEEDED",
    "LOW, 10, RISK_BELOW_FLOOR",
    "MEDIUM, 0, VALIDATION_FAILED"
  })
  void draftWithAnImpossibleRequestIsNotStored(RiskLevel risk, int days, ErrorCode code) {
    assertRejected(code, request(days, risk));
  }

  @Test
  void raisedRiskStaysTheFloor() {
    content();
    change.setRaisedRiskFloor(RiskLevel.HIGH);

    BusinessException exception =
        assertThrows(
            BusinessException.class, () -> service.update(ID, request(30, RiskLevel.MEDIUM)));
    assertEquals(ErrorCode.RISK_BELOW_FLOOR, exception.getErrorCode());

    service.update(ID, request(30, RiskLevel.HIGH));
    assertEquals(RiskLevel.HIGH, change.getRiskFloor());
  }

  @Test
  void unknownPermissionAndUserAreRefused() {
    when(permissionRepository.findById(PERMISSION)).thenReturn(Optional.empty());
    assertRejected(ErrorCode.PERMISSION_NOT_FOUND, request(30, RiskLevel.MEDIUM));

    target.setActive(false);
    assertUnknownTarget();
    when(userRepository.findById(TARGET)).thenReturn(Optional.empty());
    assertUnknownTarget();
  }

  @Test
  @Tag("R4")
  @Tag("R7")
  void editIsStoredWithWhatItChanged() {
    content();

    assertSame(expected, service.update(ID, request(20, RiskLevel.HIGH)));

    ArgumentCaptor<Map<String, Object>> before = ArgumentCaptor.captor();
    ArgumentCaptor<Map<String, Object>> after = ArgumentCaptor.captor();
    verify(changeService).storeEdit(eq(change), before.capture(), after.capture(), eq(NOW));
    assertAll(
        () ->
            assertEquals(
                Map.of(
                    "title",
                    "Eski başlık",
                    "targetUserId",
                    TARGET,
                    "permissionId",
                    PERMISSION,
                    "validUntil",
                    "2027-02-01",
                    "reason",
                    "Eski gerekçe",
                    "riskLevel",
                    "MEDIUM",
                    "riskFloor",
                    "MEDIUM"),
                before.getValue()),
        () -> assertEquals("Fatura girişi", after.getValue().get("title")),
        () -> assertEquals("2027-01-13", after.getValue().get("validUntil")),
        () -> assertEquals("Ay sonu", after.getValue().get("reason")),
        () -> assertEquals("HIGH", after.getValue().get("riskLevel")));
  }

  @Test
  void editOfARecordWithoutDetailsIsReported() {
    when(accessRequestRepository.findById(ID)).thenReturn(Optional.empty());

    BusinessException exception =
        assertThrows(
            BusinessException.class, () -> service.update(ID, request(20, RiskLevel.HIGH)));

    assertEquals(ErrorCode.NOT_FOUND, exception.getErrorCode());
  }

  @Test
  void previewShowsTheChainForTheRiskOfThePermissionAtLeast() {
    ApprovalStep step = new ApprovalStep();
    step.setStepOrder(1);
    step.setRequiredRole(Role.MANAGER);
    step.setApprover(user(20L, "Ayşe Yılmaz"));
    when(chainFactory.create(any(), eq(target), eq(system))).thenReturn(List.of(step));

    AccessRequestPreview preview = service.preview(TARGET, PERMISSION, RiskLevel.LOW).orElseThrow();
    service.preview(TARGET, PERMISSION, null).orElseThrow();
    service.preview(TARGET, PERMISSION, RiskLevel.HIGH).orElseThrow();

    ArgumentCaptor<Change> draft = ArgumentCaptor.forClass(Change.class);
    verify(chainFactory, times(3)).create(draft.capture(), eq(target), eq(system));
    assertAll(
        () ->
            assertEquals(
                List.of(RiskLevel.MEDIUM, RiskLevel.MEDIUM, RiskLevel.HIGH),
                draft.getAllValues().stream().map(Change::getRiskLevel).toList()),
        () -> assertSame(requester, draft.getValue().getRequester()),
        () -> assertEquals("Ayşe Yılmaz", preview.chain().getFirst().approver().fullName()),
        () -> assertEquals("Zeynep Arslan", preview.targetUser().fullName()),
        () -> assertEquals("ERP.INVOICE_CREATE", preview.permission()),
        () -> assertEquals(false, preview.conflicting()),
        () -> assertNull(preview.conflictingPermission()));
    verify(changeRepository, never()).save(any());
  }

  @Test
  @Tag("R8")
  void previewNamesTheConflictOnlyToThoseWhoMaySeeIt() {
    Permission held = new Permission();
    held.setCode("ERP.PAYMENT_APPROVE");
    when(sodPolicy.conflictOf(target, permission, NOW)).thenReturn(Optional.of(held));
    when(chainFactory.create(any(), any(), any()))
        .thenThrow(new BusinessException(ErrorCode.APPROVER_NOT_FOUND));

    AccessRequestPreview hidden = service.preview(TARGET, PERMISSION, null).orElseThrow();
    when(userPermissionService.maySee(requester, target)).thenReturn(true);
    AccessRequestPreview named = service.preview(TARGET, PERMISSION, null).orElseThrow();

    assertAll(
        () -> assertTrue(hidden.conflicting()),
        () -> assertNull(hidden.conflictingPermission()),
        () -> assertTrue(named.conflicting()),
        () -> assertEquals("ERP.PAYMENT_APPROVE", named.conflictingPermission()),
        () -> assertEquals(List.of(), named.chain(), "nobody can approve"));
  }

  @Test
  void previewNeedsAKnownUserAndPermission() {
    assertEquals(Optional.empty(), service.preview(TARGET, 99L, null));
    assertEquals(Optional.empty(), service.preview(99L, PERMISSION, null));
    target.setActive(false);
    assertEquals(Optional.empty(), service.preview(TARGET, PERMISSION, null));
  }

  private void assertUnknownTarget() {
    InvalidFieldException exception =
        assertInstanceOf(
            InvalidFieldException.class,
            assertRejected(ErrorCode.VALIDATION_FAILED, request(30, RiskLevel.MEDIUM)));
    assertEquals(new FieldValidationError("targetUserId", "NOT_FOUND"), exception.getFieldError());
  }

  private BusinessException assertRejected(ErrorCode expected, AccessRequestRequest request) {
    BusinessException exception =
        assertThrows(BusinessException.class, () -> service.create(request));
    assertEquals(expected, exception.getErrorCode());
    verify(changeRepository, never()).save(any());
    verify(accessRequestRepository, never()).saveAndFlush(any());
    return exception;
  }

  private void content() {
    change.setTitle("Eski başlık");
    change.setRiskLevel(RiskLevel.MEDIUM);
    change.setRiskFloor(RiskLevel.MEDIUM);
    detail.setTargetUser(target);
    detail.setPermission(permission);
    detail.setValidUntil(LocalDate.of(2027, 2, 1));
    detail.setReason("Eski gerekçe");
  }

  private static AccessRequestRequest request(int days, RiskLevel riskLevel) {
    return new AccessRequestRequest(
        " Fatura girişi ", TARGET, PERMISSION, TODAY.plusDays(days), riskLevel, "Ay sonu", 3L);
  }

  private static User user(Long id, String fullName) {
    User user = new User();
    user.setId(id);
    user.setFullName(fullName);
    user.setActive(true);
    return user;
  }
}
