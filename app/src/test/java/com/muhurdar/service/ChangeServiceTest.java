package com.muhurdar.service;

import static java.util.stream.Collectors.joining;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.clearInvocations;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.inOrder;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.verifyNoMoreInteractions;
import static org.mockito.Mockito.when;

import com.muhurdar.core.exception.BusinessException;
import com.muhurdar.core.exception.ErrorCode;
import com.muhurdar.core.exception.FieldValidationError;
import com.muhurdar.core.exception.InvalidFieldException;
import com.muhurdar.core.security.CurrentUser;
import com.muhurdar.dto.ChangeAction;
import com.muhurdar.dto.ChangeDetail;
import com.muhurdar.dto.ChangeFilter;
import com.muhurdar.dto.SystemChangeRequest;
import com.muhurdar.mapper.ChangeMapperImpl;
import com.muhurdar.model.AuditAction;
import com.muhurdar.model.Change;
import com.muhurdar.model.ChangeStatus;
import com.muhurdar.model.ChangeType;
import com.muhurdar.model.RiskLevel;
import com.muhurdar.model.Role;
import com.muhurdar.model.SystemChangeDetail;
import com.muhurdar.model.TargetSystem;
import com.muhurdar.model.User;
import com.muhurdar.repository.AccessRequestDetailRepository;
import com.muhurdar.repository.ApprovalStepRepository;
import com.muhurdar.repository.ChangeRepository;
import com.muhurdar.repository.SystemChangeDetailRepository;
import com.muhurdar.repository.TargetSystemRepository;
import com.muhurdar.support.MutableClock;
import java.time.Instant;
import java.time.LocalDate;
import java.time.OffsetDateTime;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.function.Executable;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.ValueSource;
import org.mockito.ArgumentCaptor;
import org.mockito.InOrder;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Pageable;
import org.springframework.data.domain.Sort;
import org.springframework.data.jpa.domain.Specification;

class ChangeServiceTest {

  private static final Instant CREATED = Instant.parse("2026-12-20T09:00:00Z");
  private static final Instant NOW = Instant.parse("2026-12-22T09:00:00Z");
  private static final OffsetDateTime TOMORROW = OffsetDateTime.parse("2026-12-23T12:00:00+03:00");
  private static final Long ID = 7L;
  private static final Long LOW_SYSTEM = 10L;
  private static final Long MEDIUM_SYSTEM = 11L;

  private final CurrentUser currentUser = mock(CurrentUser.class);
  private final ChangeRepository changeRepository = mock(ChangeRepository.class);
  private final SystemChangeDetailRepository systemChangeRepository =
      mock(SystemChangeDetailRepository.class);
  private final TargetSystemRepository systemRepository = mock(TargetSystemRepository.class);
  private final AuditService auditService = mock(AuditService.class);
  private final ApplicationEventPublisher eventPublisher = mock(ApplicationEventPublisher.class);
  private final PlanReviewService planReviewService = mock(PlanReviewService.class);
  private final ChangeService service =
      new ChangeService(
          currentUser,
          changeRepository,
          systemChangeRepository,
          mock(AccessRequestDetailRepository.class),
          mock(ApprovalStepRepository.class),
          systemRepository,
          new ChangeActionService(
              new DecisionPolicy(
                  mock(DelegationResolver.class), mock(AccessRequestDetailRepository.class)),
              mock(RevocationPolicy.class)),
          new ChangeTransitions(changeRepository, auditService, eventPublisher),
          new ChangeMapperImpl(),
          auditService,
          planReviewService,
          new MutableClock(NOW));

  private final User requester = user(1L);
  private final Change change = new Change();
  private final SystemChangeDetail detail = new SystemChangeDetail();

  @BeforeEach
  void prepare() {
    TargetSystem low = system(LOW_SYSTEM, RiskLevel.LOW);
    system(MEDIUM_SYSTEM, RiskLevel.MEDIUM);
    when(currentUser.require()).thenReturn(requester);
    when(currentUser.hasAnyRole(Role.EMPLOYEE, Role.MANAGER, Role.SYSTEM_OWNER)).thenReturn(true);
    when(changeRepository.save(any()))
        .thenAnswer(
            call -> {
              call.<Change>getArgument(0).setId(ID);
              return call.getArgument(0);
            });

    change.setId(ID);
    change.setType(ChangeType.SYSTEM_CHANGE);
    change.setStatus(ChangeStatus.DRAFT);
    change.setRequester(requester);
    change.setTitle("Bakım");
    change.setDescription("Açıklama");
    change.setRiskLevel(RiskLevel.LOW);
    change.setRiskFloor(RiskLevel.LOW);
    change.setVersion(3L);
    change.setRevision(2);
    change.setCreatedAt(CREATED);
    change.setUpdatedAt(CREATED);
    detail.setChange(change);
    detail.setTargetSystem(low);
    detail.setChecklist(List.of("Yedek"));
    when(changeRepository.exists(anySpecification())).thenReturn(true);
    when(changeRepository.findOne(anySpecification())).thenReturn(Optional.of(change));
    when(changeRepository.findByIdForUpdate(ID)).thenReturn(Optional.of(change));
    when(systemChangeRepository.findById(ID)).thenReturn(Optional.of(detail));
  }

  @Test
  @Tag("R7")
  void newRecordIsADraftOfTheUserAndIsRecorded() {
    ChangeDetail created =
        service.createSystemChange(
            new SystemChangeRequest(
                " Sürüm yükseltme ",
                "Bir\r\niki\r\n",
                MEDIUM_SYSTEM,
                " ",
                null,
                List.of(" Yedek alındı "),
                TOMORROW,
                RiskLevel.HIGH,
                null));

    assertEquals("CHG-7", created.displayNo());
    assertEquals(ChangeStatus.DRAFT, created.status());
    assertEquals(1, created.revision());
    assertEquals(1L, created.requester().id());
    assertEquals("Sürüm yükseltme", created.title());
    assertEquals("Bir\niki", created.description());
    assertEquals(RiskLevel.HIGH, created.riskLevel());
    assertEquals(RiskLevel.MEDIUM, created.riskFloor());
    assertEquals(TOMORROW, created.plannedAt());
    assertNull(created.systemChange().steps(), "blank text counts as missing");
    assertEquals(List.of("Yedek alındı"), created.systemChange().checklist());
    assertNull(created.accessRequest());
    assertEquals(
        List.of(ChangeAction.EDIT, ChangeAction.SUBMIT, ChangeAction.CANCEL),
        created.allowedActions());
    assertEquals(OffsetDateTime.parse("2026-12-22T12:00:00+03:00"), created.createdAt());
    verify(auditService)
        .record(
            AuditAction.CHANGE_CREATED,
            "CHANGE",
            ID,
            null,
            Map.of(
                "type",
                "SYSTEM_CHANGE",
                "title",
                "Sürüm yükseltme",
                "riskLevel",
                "HIGH",
                "riskFloor",
                "MEDIUM"));
  }

  @Test
  void onlyRequestingRolesCreateRecords() {
    doThrow(new BusinessException(ErrorCode.ACCESS_DENIED))
        .when(currentUser)
        .requireAnyRole(Role.EMPLOYEE, Role.MANAGER, Role.SYSTEM_OWNER, Role.SECURITY);

    assertRejected(
        ErrorCode.ACCESS_DENIED, () -> service.createSystemChange(request(LOW_SYSTEM, "LOW")));
  }

  @ParameterizedTest
  @CsvSource({"10, LOW", "10, HIGH", "11, MEDIUM", "11, HIGH"})
  void riskAtOrAboveTheFloorIsAccepted(Long system, RiskLevel risk) {
    assertEquals(risk, service.createSystemChange(request(system, risk.name())).riskLevel());
    assertEquals(risk, service.updateSystemChange(ID, request(system, risk.name())).riskLevel());
  }

  @Test
  void riskBelowTheFloorIsRejected() {
    SystemChangeRequest request = request(MEDIUM_SYSTEM, "LOW");

    assertRejected(ErrorCode.RISK_BELOW_FLOOR, () -> service.createSystemChange(request));
    assertRejected(ErrorCode.RISK_BELOW_FLOOR, () -> service.updateSystemChange(ID, request));
  }

  @Test
  void plannedDateInThePastIsRejected() {
    SystemChangeRequest past = plannedAt(OffsetDateTime.parse("2026-12-22T11:59:59+03:00"));

    assertRejected(ErrorCode.PLANNED_AT_IN_PAST, () -> service.createSystemChange(past));
    assertRejected(ErrorCode.PLANNED_AT_IN_PAST, () -> service.updateSystemChange(ID, past));
  }

  @Test
  void plannedDateMayBeNowOrMissing() {
    OffsetDateTime now = OffsetDateTime.parse("2026-12-22T12:00:00+03:00");

    assertEquals(now, service.createSystemChange(plannedAt(now)).plannedAt());
    assertNull(service.createSystemChange(plannedAt(null)).plannedAt());
  }

  @Test
  void impossiblePlannedYearIsAnInvalidField() {
    SystemChangeRequest request = plannedAt(OffsetDateTime.parse("+202612-12-22T12:00:00+03:00"));

    assertInvalid("plannedAt", "INVALID", () -> service.createSystemChange(request));
  }

  @Test
  void unknownTargetSystemIsRejected() {
    assertRejected(
        ErrorCode.TARGET_SYSTEM_NOT_FOUND, () -> service.createSystemChange(request(99L, "HIGH")));
  }

  @Test
  @Tag("R7")
  void editIsRecordedWithTheChangedFieldsAndTheRevision() {
    ChangeDetail updated =
        service.updateSystemChange(
            ID,
            new SystemChangeRequest(
                "Bakım",
                "Açıklama",
                LOW_SYSTEM,
                "1. Dur",
                null,
                List.of("Yedek"),
                TOMORROW,
                RiskLevel.LOW,
                3L));

    assertEquals("1. Dur", updated.systemChange().steps());
    assertEquals(NOW, change.getUpdatedAt());
    verify(changeRepository).saveAndFlush(change);
    ArgumentCaptor<Map<String, Object>> before = mapCaptor();
    ArgumentCaptor<Map<String, Object>> after = mapCaptor();
    verify(auditService)
        .record(
            eq(AuditAction.CHANGE_UPDATED),
            eq("CHANGE"),
            eq(ID),
            before.capture(),
            after.capture());
    assertEquals(Set.of("steps", "plannedAt"), before.getValue().keySet());
    assertEquals(
        Map.of("steps", "1. Dur", "plannedAt", "2026-12-23T12:00+03:00", "revision", 2),
        after.getValue());
  }

  @Test
  void raisedRiskStaysTheFloorWhateverTheSystem() {
    change.setRiskLevel(RiskLevel.MEDIUM);
    change.setRiskFloor(RiskLevel.MEDIUM);
    change.setRaisedRiskFloor(RiskLevel.MEDIUM);

    assertRejected(
        ErrorCode.RISK_BELOW_FLOOR, () -> service.updateSystemChange(ID, edit(LOW_SYSTEM, "LOW")));
    service.updateSystemChange(ID, edit(MEDIUM_SYSTEM, "HIGH"));
    clearInvocations(auditService);
    assertRejected(
        ErrorCode.RISK_BELOW_FLOOR, () -> service.updateSystemChange(ID, edit(LOW_SYSTEM, "LOW")));

    service.updateSystemChange(ID, edit(LOW_SYSTEM, "MEDIUM"));
    assertEquals(RiskLevel.MEDIUM, change.getRiskFloor());
    assertEquals(Optional.of(RiskLevel.MEDIUM), service.raisedRiskFloor(ID));
  }

  @Test
  void systemMayBeRiskierThanTheRaisedFloor() {
    change.setRaisedRiskFloor(RiskLevel.LOW);

    assertRejected(
        ErrorCode.RISK_BELOW_FLOOR,
        () -> service.updateSystemChange(ID, edit(MEDIUM_SYSTEM, "LOW")));
  }

  @Test
  void floorFollowsTheSystemWhenNobodyRaisedTheRisk() {
    service.updateSystemChange(ID, edit(MEDIUM_SYSTEM, "MEDIUM"));
    assertEquals(RiskLevel.MEDIUM, change.getRiskFloor());

    service.updateSystemChange(ID, edit(LOW_SYSTEM, "LOW"));
    assertEquals(RiskLevel.LOW, change.getRiskFloor());
    assertEquals(Optional.empty(), service.raisedRiskFloor(ID));
  }

  @Test
  void savingWithoutAChangeLeavesNoTrace() {
    SystemChangeRequest same =
        new SystemChangeRequest(
            "Bakım", "Açıklama", LOW_SYSTEM, "", null, List.of("Yedek"), null, RiskLevel.LOW, 3L);

    service.updateSystemChange(ID, same);

    assertEquals(CREATED, change.getUpdatedAt());
    verify(changeRepository, never()).saveAndFlush(any());
    verifyNoInteractions(auditService);
  }

  @Test
  void invisibleRecordIsNotFound() {
    when(changeRepository.exists(anySpecification())).thenReturn(false);
    when(changeRepository.findOne(anySpecification())).thenReturn(Optional.empty());

    assertRejected(ErrorCode.NOT_FOUND, () -> service.detail(ID));
    assertRejected(
        ErrorCode.NOT_FOUND, () -> service.updateSystemChange(ID, request(LOW_SYSTEM, "LOW")));
  }

  @Test
  void onlyTheRequesterEdits() {
    User other = user(2L);
    when(currentUser.require()).thenReturn(other);

    assertEquals(List.of(), service.detail(ID).allowedActions());
    assertRejected(
        ErrorCode.ACCESS_DENIED, () -> service.updateSystemChange(ID, request(LOW_SYSTEM, "LOW")));
  }

  @ParameterizedTest
  @CsvSource({
    "PENDING_APPROVAL, PENDING_EDIT_FORBIDDEN",
    "IN_PROGRESS, INVALID_STATE_TRANSITION",
    "IMPLEMENTED, INVALID_STATE_TRANSITION",
    "CLOSED, INVALID_STATE_TRANSITION",
    "CANCELLED, INVALID_STATE_TRANSITION"
  })
  void onlyDraftsAndApprovedRecordsAreEdited(ChangeStatus status, ErrorCode expected) {
    change.setStatus(status);

    assertRejected(expected, () -> service.updateSystemChange(ID, request(LOW_SYSTEM, "LOW")));
  }

  @Test
  @Tag("R4")
  @Tag("R7")
  void editedApprovedRecordIsTheDraftOfANewRevision() {
    change.setStatus(ChangeStatus.APPROVED);

    ChangeDetail edited =
        service.updateSystemChange(
            ID,
            new SystemChangeRequest(
                "Bakım",
                "Açıklama",
                LOW_SYSTEM,
                null,
                "Yedekten dön",
                List.of("Yedek"),
                null,
                RiskLevel.LOW,
                3L));

    assertEquals(ChangeStatus.DRAFT, edited.status());
    assertEquals(3, edited.revision());
    assertEquals(NOW, change.getUpdatedAt());
    InOrder audit = inOrder(auditService);
    audit
        .verify(auditService)
        .record(
            eq(AuditAction.CHANGE_UPDATED),
            eq("CHANGE"),
            eq(ID),
            any(),
            eq(Map.of("backoutPlan", "Yedekten dön", "revision", 3)));
    audit
        .verify(auditService)
        .record(
            AuditAction.CHANGE_RETURNED_TO_DRAFT,
            "CHANGE",
            ID,
            null,
            Map.of("reason", "EDITED_AFTER_APPROVAL", "newRevision", 3));
    verifyNoMoreInteractions(auditService);
    verify(eventPublisher)
        .publishEvent(
            new ChangeReturnedToDraftEvent(
                ID, ChangeReturnedToDraftEvent.Reason.EDITED_AFTER_APPROVAL));
  }

  @Test
  @Tag("R4")
  void approvalsStayValidWhileTheContentIsTheSame() {
    change.setStatus(ChangeStatus.APPROVED);

    ChangeDetail saved =
        service.updateSystemChange(
            ID,
            new SystemChangeRequest(
                "Bakım",
                "Açıklama",
                LOW_SYSTEM,
                "",
                null,
                List.of("Yedek"),
                null,
                RiskLevel.LOW,
                3L));

    assertEquals(ChangeStatus.APPROVED, saved.status());
    assertEquals(2, saved.revision());
    verify(changeRepository, never()).saveAndFlush(any());
    verifyNoInteractions(auditService, eventPublisher);
  }

  @ParameterizedTest
  @CsvSource({
    "SYSTEM_CHANGE, DRAFT, EDIT SUBMIT CANCEL",
    "SYSTEM_CHANGE, PENDING_APPROVAL, CANCEL",
    "SYSTEM_CHANGE, APPROVED, EDIT CANCEL START",
    "SYSTEM_CHANGE, IN_PROGRESS, RECORD_RESULT",
    "SYSTEM_CHANGE, IMPLEMENTED, CLOSE",
    "SYSTEM_CHANGE, CLOSED, ''",
    "SYSTEM_CHANGE, CANCELLED, ''",
    "ACCESS_REQUEST, DRAFT, EDIT SUBMIT CANCEL",
    "ACCESS_REQUEST, PENDING_APPROVAL, CANCEL",
    "ACCESS_REQUEST, APPROVED, CANCEL",
    "ACCESS_REQUEST, CLOSED, ''",
    "ACCESS_REVOKE, DRAFT, SUBMIT CANCEL"
  })
  void requesterIsOfferedWhatTheStatusAllows(
      ChangeType type, ChangeStatus status, String expected) {
    change.setType(type);
    change.setStatus(status);

    assertEquals(
        expected,
        service.detail(ID).allowedActions().stream().map(Enum::name).collect(joining(" ")));
  }

  @Test
  void otherRecordTypesAreNotEditedAsASystemChange() {
    change.setType(ChangeType.ACCESS_REQUEST);

    assertRejected(
        ErrorCode.INVALID_STATE_TRANSITION,
        () -> service.updateSystemChange(ID, request(LOW_SYSTEM, "LOW")));
  }

  @Test
  void editNeedsTheCurrentVersion() {
    assertRejected(
        ErrorCode.CONCURRENT_MODIFICATION, () -> service.updateSystemChange(ID, version(2L)));
    assertInvalid("version", "NOT_NULL", () -> service.updateSystemChange(ID, version(null)));
  }

  @Test
  void passedPlannedDateIsReportedOnlyForApprovedRecords() {
    assertFalse(service.detail(ID).plannedAtPassed(), "no planned date");
    change.setPlannedAt(CREATED);
    assertFalse(service.detail(ID).plannedAtPassed(), "draft");
    change.setStatus(ChangeStatus.APPROVED);
    assertTrue(service.detail(ID).plannedAtPassed(), "approved and passed");
    change.setPlannedAt(TOMORROW.toInstant());
    assertFalse(service.detail(ID).plannedAtPassed(), "approved and still ahead");
    change.setPlannedAt(null);
    assertFalse(service.detail(ID).plannedAtPassed(), "approved without a date");
  }

  @Test
  void listIsSortedByTheLastUpdateAndLimited() {
    assertEquals(
        PageRequest.of(0, 100, Sort.by(Sort.Direction.DESC, "updatedAt", "id")),
        requestedPage(PageRequest.of(0, 5000)));
    assertEquals(
        PageRequest.of(2, 20, Sort.by(Sort.Order.asc("createdAt"), Sort.Order.desc("id"))),
        requestedPage(PageRequest.of(2, 20, Sort.by("createdAt", "requester.passwordHash"))));
  }

  @ParameterizedTest
  @ValueSource(strings = {"-0001-01-01", "+999999999-12-31"})
  void impossibleFilterDaysAreInvalidFields(LocalDate day) {
    assertInvalid("from", "INVALID", () -> search(day, null));
    assertInvalid("to", "INVALID", () -> search(null, day));
  }

  private Pageable requestedPage(Pageable pageable) {
    ArgumentCaptor<Pageable> requested = ArgumentCaptor.forClass(Pageable.class);
    when(changeRepository.findAll(anySpecification(), requested.capture()))
        .thenReturn(Page.empty());
    service.search(new ChangeFilter(null, null, null, null, null, null, false), pageable);
    return requested.getValue();
  }

  private void search(LocalDate from, LocalDate to) {
    service.search(
        new ChangeFilter(null, null, null, from, to, null, false), PageRequest.of(0, 20));
  }

  private void assertRejected(ErrorCode expected, Executable call) {
    assertEquals(expected, assertThrows(BusinessException.class, call).getErrorCode());
    verifyNoInteractions(auditService);
  }

  private static void assertInvalid(String field, String code, Executable call) {
    assertEquals(
        new FieldValidationError(field, code),
        assertThrows(InvalidFieldException.class, call).getFieldError());
  }

  private static SystemChangeRequest request(Long system, String risk) {
    return new SystemChangeRequest(
        "Yeni", "Metin", system, null, null, null, null, RiskLevel.valueOf(risk), 3L);
  }

  private static SystemChangeRequest edit(Long system, String risk) {
    return new SystemChangeRequest(
        "Bakım", null, system, null, null, List.of(), null, RiskLevel.valueOf(risk), 3L);
  }

  private static SystemChangeRequest plannedAt(OffsetDateTime plannedAt) {
    return new SystemChangeRequest(
        "Yeni", "Metin", LOW_SYSTEM, null, null, null, plannedAt, RiskLevel.LOW, 3L);
  }

  private static SystemChangeRequest version(Long version) {
    return new SystemChangeRequest(
        "Yeni", "Metin", LOW_SYSTEM, null, null, null, null, RiskLevel.LOW, version);
  }

  private static User user(Long id) {
    User user = new User();
    user.setId(id);
    user.setUsername("user" + id);
    user.setFullName("User " + id);
    return user;
  }

  private TargetSystem system(Long id, RiskLevel riskLevel) {
    TargetSystem system = new TargetSystem();
    system.setId(id);
    system.setName("System " + id);
    system.setRiskLevel(riskLevel);
    when(systemRepository.findById(id)).thenReturn(Optional.of(system));
    return system;
  }

  private static Specification<Change> anySpecification() {
    return any();
  }

  @SuppressWarnings("unchecked")
  private static ArgumentCaptor<Map<String, Object>> mapCaptor() {
    return ArgumentCaptor.forClass(Map.class);
  }
}
