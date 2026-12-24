package com.muhurdar.service;

import static org.junit.jupiter.api.Assertions.assertAll;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertInstanceOf;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

import com.muhurdar.core.exception.BusinessException;
import com.muhurdar.core.exception.ErrorCode;
import com.muhurdar.core.exception.FieldValidationError;
import com.muhurdar.core.exception.InvalidFieldException;
import com.muhurdar.core.exception.MissingFieldsException;
import com.muhurdar.core.security.CurrentUser;
import com.muhurdar.dto.ApprovalStepResponse;
import com.muhurdar.dto.ChangeDetail;
import com.muhurdar.dto.SystemChangeRequest;
import com.muhurdar.mapper.ChangeMapperImpl;
import com.muhurdar.model.AccessRequestDetail;
import com.muhurdar.model.ApprovalStep;
import com.muhurdar.model.AuditAction;
import com.muhurdar.model.Change;
import com.muhurdar.model.ChangeRevision;
import com.muhurdar.model.ChangeStatus;
import com.muhurdar.model.ChangeType;
import com.muhurdar.model.Permission;
import com.muhurdar.model.RiskLevel;
import com.muhurdar.model.Role;
import com.muhurdar.model.SystemChangeDetail;
import com.muhurdar.model.TargetSystem;
import com.muhurdar.model.User;
import com.muhurdar.repository.AccessRequestDetailRepository;
import com.muhurdar.repository.ApprovalStepRepository;
import com.muhurdar.repository.ChangeRepository;
import com.muhurdar.repository.ChangeRevisionRepository;
import com.muhurdar.repository.SystemChangeDetailRepository;
import com.muhurdar.support.MutableClock;
import java.time.Instant;
import java.time.LocalDate;
import java.util.Arrays;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.EnumSource;
import org.mockito.ArgumentCaptor;
import org.springframework.context.ApplicationEventPublisher;

class ChangeSubmissionServiceTest {

  private static final Instant NOW = Instant.parse("2026-12-23T09:00:00Z");
  private static final Long ID = 7L;
  private static final Long VERSION = 3L;

  private final CurrentUser currentUser = mock(CurrentUser.class);
  private final ChangeService changeService = mock(ChangeService.class);
  private final ChangeRepository changeRepository = mock(ChangeRepository.class);
  private final SystemChangeDetailRepository systemChangeRepository =
      mock(SystemChangeDetailRepository.class);
  private final AccessRequestDetailRepository accessRequestRepository =
      mock(AccessRequestDetailRepository.class);
  private final ApprovalStepRepository approvalStepRepository = mock(ApprovalStepRepository.class);
  private final ChangeRevisionRepository revisionRepository = mock(ChangeRevisionRepository.class);
  private final ApprovalChainFactory chainFactory = mock(ApprovalChainFactory.class);
  private final AccessRequestService accessRequestService = mock(AccessRequestService.class);
  private final SodPolicy sodPolicy = mock(SodPolicy.class);
  private final AuditService auditService = mock(AuditService.class);
  private final ApplicationEventPublisher eventPublisher = mock(ApplicationEventPublisher.class);
  private final ChangeSubmissionService service =
      new ChangeSubmissionService(
          currentUser,
          changeService,
          accessRequestService,
          changeRepository,
          systemChangeRepository,
          accessRequestRepository,
          approvalStepRepository,
          revisionRepository,
          chainFactory,
          new AccessDurationPolicy(new MutableClock(NOW)),
          sodPolicy,
          new ChangeMapperImpl(),
          auditService,
          eventPublisher,
          new MutableClock(NOW));

  private final User requester = user(1L, "Can Yılmaz");
  private final Change change = new Change();
  private final SystemChangeDetail detail = new SystemChangeDetail();
  private final TargetSystem system = new TargetSystem();
  private final User target = user(2L, "Zeynep Arslan");
  private final Permission permission = new Permission();
  private final AccessRequestDetail accessRequest = new AccessRequestDetail();
  private final List<ApprovalStep> chain =
      List.of(step(1, Role.MANAGER, 20L), step(2, Role.SYSTEM_OWNER, 21L));

  @BeforeEach
  void prepare() {
    system.setId(10L);
    system.setName("CRM");
    system.setRiskLevel(RiskLevel.MEDIUM);
    change.setId(ID);
    change.setType(ChangeType.SYSTEM_CHANGE);
    change.setStatus(ChangeStatus.DRAFT);
    change.setRequester(requester);
    change.setTitle("Bakım");
    change.setDescription("Açıklama");
    change.setRiskLevel(RiskLevel.MEDIUM);
    change.setRiskFloor(RiskLevel.LOW);
    change.setPlannedAt(Instant.parse("2026-12-24T20:00:00Z"));
    change.setRevision(2);
    change.setVersion(VERSION);
    detail.setTargetSystem(system);
    detail.setSteps("Yükselt");
    detail.setBackoutPlan("Yedekten dön");
    detail.setChecklist(List.of("Yedek"));
    when(currentUser.require()).thenReturn(requester);
    when(changeService.lockForRequester(ID, requester)).thenReturn(change);
    when(changeService.requireVisible(ID, requester)).thenReturn(change);
    when(systemChangeRepository.findById(ID)).thenReturn(Optional.of(detail));
    when(chainFactory.create(change, requester, system)).thenReturn(chain);
  }

  @Test
  @Tag("R4")
  void approvedRecordThatStaysTheSameIsNotSubmittedAgain() {
    SystemChangeRequest same = mock(SystemChangeRequest.class);
    ChangeDetail unchanged = mock(ChangeDetail.class);
    when(unchanged.status()).thenReturn(ChangeStatus.APPROVED);
    when(changeService.updateSystemChange(ID, same)).thenReturn(unchanged);

    assertSame(unchanged, service.updateAndSubmit(ID, same));

    verifyNoInteractions(revisionRepository, auditService);
  }

  @Test
  @Tag("R5")
  @Tag("R7")
  void completeDraftIsSubmitted() {
    ChangeDetail expected = mock(ChangeDetail.class);
    when(changeService.detail(ID)).thenReturn(expected);

    assertSame(expected, service.submit(ID, VERSION));

    ArgumentCaptor<ChangeRevision> revision = ArgumentCaptor.forClass(ChangeRevision.class);
    verify(revisionRepository).save(revision.capture());
    verify(approvalStepRepository).saveAll(chain);
    verify(changeRepository).saveAndFlush(change);
    verify(auditService)
        .record(
            AuditAction.CHANGE_SUBMITTED,
            "CHANGE",
            ID,
            null,
            Map.of("revision", 2, "approverIds", List.of(20L, 21L)));
    verify(eventPublisher).publishEvent(new ApprovalTurnEvent(ID, chain.getFirst().getId()));
    assertAll(
        () -> assertEquals(ChangeStatus.PENDING_APPROVAL, change.getStatus()),
        () -> assertEquals(NOW, change.getUpdatedAt()),
        () -> assertEquals(2, change.getRevision()),
        () -> assertEquals(change, revision.getValue().getChange()),
        () -> assertEquals(2, revision.getValue().getRevision()),
        () -> assertEquals(NOW, revision.getValue().getSubmittedAt()),
        () ->
            assertEquals(
                Map.ofEntries(
                    Map.entry("title", "Bakım"),
                    Map.entry("description", "Açıklama"),
                    Map.entry("riskLevel", "MEDIUM"),
                    Map.entry("riskFloor", "LOW"),
                    Map.entry("plannedAt", "2026-12-24T23:00+03:00"),
                    Map.entry("targetSystemId", 10L),
                    Map.entry("targetSystem", "CRM"),
                    Map.entry("steps", "Yükselt"),
                    Map.entry("backoutPlan", "Yedekten dön"),
                    Map.entry("checklist", List.of("Yedek"))),
                revision.getValue().getSnapshot()));
  }

  @ParameterizedTest
  @Tag("R5")
  @CsvSource(
      nullValues = "-",
      value = {
        "Yükselt, -,      Yedek, BACKOUT_PLAN_REQUIRED, backoutPlan",
        "Yükselt, ' ',    Yedek, BACKOUT_PLAN_REQUIRED, backoutPlan",
        "Yükselt, Dön,    -,     CHECKLIST_REQUIRED,    checklist",
        "Yükselt, Dön,    ' ',   CHECKLIST_REQUIRED,    checklist",
        "-,       Dön,    Yedek, VALIDATION_FAILED,     steps",
        "-,       -,      -,     BACKOUT_PLAN_REQUIRED, steps backoutPlan checklist"
      })
  void incompleteDraftIsNotSubmitted(
      String steps, String backoutPlan, String item, ErrorCode expected, String missing) {
    detail.setSteps(steps);
    detail.setBackoutPlan(backoutPlan);
    detail.setChecklist(item == null ? List.of() : List.of(item));

    MissingFieldsException exception =
        assertInstanceOf(MissingFieldsException.class, assertRejected(expected));

    assertEquals(
        Arrays.asList(missing.split(" ")),
        exception.getFieldErrors().stream().map(FieldValidationError::field).toList());
  }

  @Test
  @Tag("R8")
  @Tag("R11")
  void accessRequestIsDecidedForItsTargetUser() {
    requestAccessUntil(LocalDate.of(2027, 1, 20));

    service.submit(ID, VERSION);

    ArgumentCaptor<ChangeRevision> revision = ArgumentCaptor.forClass(ChangeRevision.class);
    verify(revisionRepository).save(revision.capture());
    Map<String, Object> snapshot = revision.getValue().getSnapshot();
    assertAll(
        () -> assertEquals(ChangeStatus.PENDING_APPROVAL, change.getStatus()),
        () -> assertEquals("Zeynep Arslan", snapshot.get("targetUser")),
        () -> assertEquals("CRM.EXPORT", snapshot.get("permission")),
        () -> assertEquals("2027-01-20", snapshot.get("validUntil")),
        () -> assertEquals("Ay sonu", snapshot.get("reason")));
  }

  @Test
  @Tag("R8")
  void conflictingPermissionIsNotSubmitted() {
    requestAccessUntil(LocalDate.of(2027, 1, 20));
    when(sodPolicy.conflictOf(target, permission, NOW)).thenReturn(Optional.of(new Permission()));

    assertRejected(ErrorCode.SOD_CONFLICT);
  }

  @ParameterizedTest
  @Tag("R11")
  @CsvSource({"MEDIUM, 90, 91", "HIGH, 30, 31"})
  void tooLongPeriodIsNotSubmitted(RiskLevel riskLevel, int longest, int tooLong) {
    change.setRiskLevel(riskLevel);
    LocalDate today = LocalDate.of(2026, 12, 23);

    requestAccessUntil(today.plusDays(tooLong));
    assertRejected(ErrorCode.DURATION_LIMIT_EXCEEDED);

    requestAccessUntil(today.plusDays(longest));
    service.submit(ID, VERSION);
    assertEquals(ChangeStatus.PENDING_APPROVAL, change.getStatus());
  }

  @Test
  void draftThatHasBecomeUselessIsNotSubmitted() {
    requestAccessUntil(LocalDate.of(2026, 12, 23));
    InvalidFieldException over =
        assertInstanceOf(InvalidFieldException.class, assertRejected(ErrorCode.VALIDATION_FAILED));
    assertEquals(new FieldValidationError("validUntil", "NOT_IN_FUTURE"), over.getFieldError());

    requestAccessUntil(LocalDate.of(2027, 1, 20));
    target.setActive(false);
    InvalidFieldException inactive =
        assertInstanceOf(InvalidFieldException.class, assertRejected(ErrorCode.VALIDATION_FAILED));
    assertEquals(new FieldValidationError("targetUserId", "NOT_FOUND"), inactive.getFieldError());
  }

  private void requestAccessUntil(LocalDate validUntil) {
    permission.setId(30L);
    permission.setCode("CRM.EXPORT");
    permission.setSystem(system);
    permission.setRiskLevel(RiskLevel.LOW);
    accessRequest.setTargetUser(target);
    accessRequest.setPermission(permission);
    accessRequest.setValidUntil(validUntil);
    accessRequest.setReason("Ay sonu");
    change.setType(ChangeType.ACCESS_REQUEST);
    change.setPlannedAt(null);
    when(accessRequestRepository.findById(ID)).thenReturn(Optional.of(accessRequest));
    when(chainFactory.create(change, target, system)).thenReturn(chain);
  }

  @Test
  void riskIsComparedWithThePresentRiskOfTheSystem() {
    system.setRiskLevel(RiskLevel.HIGH);

    assertRejected(ErrorCode.RISK_BELOW_FLOOR);
  }

  @ParameterizedTest
  @EnumSource(value = ChangeStatus.class, mode = EnumSource.Mode.EXCLUDE, names = "DRAFT")
  void onlyDraftsAreSubmitted(ChangeStatus status) {
    change.setStatus(status);

    BusinessException exception =
        assertThrows(BusinessException.class, () -> service.submit(ID, VERSION));

    assertEquals(ErrorCode.INVALID_STATE_TRANSITION, exception.getErrorCode());
    verifyNoInteractions(approvalStepRepository, revisionRepository, auditService);
  }

  @Test
  void submissionNeedsTheCurrentVersion() {
    change.setVersion(VERSION + 1);

    assertRejected(ErrorCode.CONCURRENT_MODIFICATION);
  }

  @Test
  @Tag("R9")
  void nothingIsStoredWithoutACompleteChain() {
    when(chainFactory.create(any(), any(), any()))
        .thenThrow(new BusinessException(ErrorCode.APPROVER_NOT_FOUND));

    assertRejected(ErrorCode.APPROVER_NOT_FOUND);
  }

  @Test
  void draftShowsTheChainItWouldGet() {
    assertEquals(
        List.of(20L, 21L),
        service.previewChain(ID).stream()
            .map(ApprovalStepResponse::approver)
            .map(approver -> approver.id())
            .toList());

    when(chainFactory.create(any(), any(), any()))
        .thenThrow(new BusinessException(ErrorCode.APPROVER_NOT_FOUND));
    assertEquals(List.of(), service.previewChain(ID));

    change.setStatus(ChangeStatus.PENDING_APPROVAL);
    assertThrows(BusinessException.class, () -> service.previewChain(ID));
    verifyNoInteractions(approvalStepRepository, revisionRepository, auditService);
  }

  private BusinessException assertRejected(ErrorCode expected) {
    BusinessException exception =
        assertThrows(BusinessException.class, () -> service.submit(ID, VERSION));
    assertEquals(expected, exception.getErrorCode());
    assertEquals(ChangeStatus.DRAFT, change.getStatus());
    verifyNoInteractions(approvalStepRepository, revisionRepository, auditService);
    return exception;
  }

  private static ApprovalStep step(int order, Role role, Long approverId) {
    ApprovalStep step = new ApprovalStep();
    step.setStepOrder(order);
    step.setRequiredRole(role);
    step.setApprover(user(approverId, "Onaylayıcı"));
    return step;
  }

  private static User user(Long id, String fullName) {
    User user = new User();
    user.setId(id);
    user.setFullName(fullName);
    return user;
  }
}
