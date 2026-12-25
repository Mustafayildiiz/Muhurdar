package com.muhurdar.repository;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.muhurdar.model.ApprovalStep;
import com.muhurdar.model.AuditAction;
import com.muhurdar.model.AuditLog;
import com.muhurdar.model.Change;
import com.muhurdar.model.ChangeRevision;
import com.muhurdar.model.ChangeStatus;
import com.muhurdar.model.ChangeType;
import com.muhurdar.model.Decision;
import com.muhurdar.model.Notification;
import com.muhurdar.model.Permission;
import com.muhurdar.model.RiskLevel;
import com.muhurdar.model.Role;
import com.muhurdar.model.SystemChangeDetail;
import com.muhurdar.model.TargetSystem;
import com.muhurdar.model.User;
import java.sql.Timestamp;
import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.testcontainers.service.connection.ServiceConnection;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.context.ActiveProfiles;
import org.testcontainers.junit.jupiter.Container;
import org.testcontainers.junit.jupiter.Testcontainers;
import org.testcontainers.postgresql.PostgreSQLContainer;

@SpringBootTest
@ActiveProfiles("test")
@Testcontainers
class DatabaseSchemaIT {

  @Container @ServiceConnection
  static final PostgreSQLContainer POSTGRES = new PostgreSQLContainer("postgres:17-alpine");

  private static final Instant NOW = Instant.parse("2026-12-22T12:00:00Z");

  @Autowired private JdbcTemplate jdbcTemplate;
  @Autowired private UserRepository userRepository;
  @Autowired private TargetSystemRepository targetSystemRepository;
  @Autowired private PermissionRepository permissionRepository;
  @Autowired private ChangeRepository changeRepository;
  @Autowired private SystemChangeDetailRepository systemChangeDetailRepository;
  @Autowired private ApprovalStepRepository approvalStepRepository;
  @Autowired private ChangeRevisionRepository changeRevisionRepository;
  @Autowired private NotificationRepository notificationRepository;
  @Autowired private AuditLogRepository auditLogRepository;

  @Test
  void allFifteenTablesExistAfterMigration() {
    List<String> tables =
        jdbcTemplate.queryForList(
            "SELECT table_name FROM information_schema.tables WHERE table_schema = 'public'",
            String.class);

    Set<String> expected =
        Set.of(
            "users",
            "roles",
            "user_roles",
            "target_systems",
            "permissions",
            "user_permissions",
            "sod_rules",
            "changes",
            "system_change_details",
            "access_request_details",
            "approval_steps",
            "change_revisions",
            "delegations",
            "notifications",
            "audit_logs");
    assertTrue(tables.containsAll(expected), "Missing tables in: " + tables);
  }

  @Test
  void riskLevelBelowRiskFloorIsRejected() {
    User user = saveUser();
    assertThrows(
        DataIntegrityViolationException.class,
        () ->
            jdbcTemplate.update(
                "INSERT INTO changes (type, title, risk_level, risk_floor, status, requester_id)"
                    + " VALUES ('SYSTEM_CHANGE', 'Invalid risk', 'LOW', 'MEDIUM', 'DRAFT', ?)",
                user.getId()));
  }

  @Test
  void riskFloorBelowTheRaisedOneIsRejected() {
    Long requester = saveUser().getId();
    String insert =
        "INSERT INTO changes (type, title, risk_level, risk_floor, raised_risk_floor, status,"
            + " requester_id) VALUES ('SYSTEM_CHANGE', 'Raised risk', 'HIGH', 'MEDIUM', ?,"
            + " 'DRAFT', ?)";

    assertEquals(1, jdbcTemplate.update(insert, "MEDIUM", requester));
    for (String invalid : List.of("HIGH", "EXTREME")) {
      assertThrows(
          DataIntegrityViolationException.class,
          () -> jdbcTemplate.update(insert, invalid, requester));
    }
  }

  @Test
  void delegationLongerThanThirtyDaysIsRejected() {
    User from = saveUser();
    User to = saveUser();
    assertThrows(
        DataIntegrityViolationException.class,
        () ->
            jdbcTemplate.update(
                "INSERT INTO delegations (from_user_id, to_user_id, role, starts_at, ends_at)"
                    + " VALUES (?, ?, 'MANAGER', ?, ?)",
                from.getId(),
                to.getId(),
                Timestamp.from(NOW),
                Timestamp.from(NOW.plus(31, ChronoUnit.DAYS))));
  }

  @Test
  void userPermissionWithoutValidUntilIsRejected() {
    User user = saveUser();
    TargetSystem system = saveSystem(user);
    Permission permission = savePermission(system);
    assertThrows(
        DataIntegrityViolationException.class,
        () ->
            jdbcTemplate.update(
                "INSERT INTO user_permissions (user_id, permission_id, valid_until)"
                    + " VALUES (?, ?, NULL)",
                user.getId(),
                permission.getId()));
  }

  @Test
  void implementedOrClosedChangeWithoutOutcomeIsRejected() {
    User user = saveUser();
    for (String status : new String[] {"IMPLEMENTED", "CLOSED"}) {
      assertThrows(
          DataIntegrityViolationException.class,
          () ->
              jdbcTemplate.update(
                  "INSERT INTO changes (type, title, risk_level, risk_floor, status, requester_id)"
                      + " VALUES ('SYSTEM_CHANGE', 'No outcome', 'LOW', 'LOW', ?, ?)",
                  status,
                  user.getId()));
    }
  }

  @Test
  void duplicateChangeRevisionIsRejected() {
    User user = saveUser();
    Change change = saveChange(user);
    jdbcTemplate.update(
        "INSERT INTO change_revisions (change_id, revision, snapshot) VALUES (?, 1, '{}'::jsonb)",
        change.getId());

    assertThrows(
        DataIntegrityViolationException.class,
        () ->
            jdbcTemplate.update(
                "INSERT INTO change_revisions (change_id, revision, snapshot)"
                    + " VALUES (?, 1, '{}'::jsonb)",
                change.getId()));
  }

  @Test
  void duplicateSymmetricSodPairIsRejected() {
    User user = saveUser();
    TargetSystem system = saveSystem(user);
    Permission permA = savePermission(system);
    Permission permB = savePermission(system);
    jdbcTemplate.update(
        "INSERT INTO sod_rules (permission_a_id, permission_b_id, description)"
            + " VALUES (?, ?, 'Conflict')",
        permA.getId(),
        permB.getId());

    assertThrows(
        DataIntegrityViolationException.class,
        () ->
            jdbcTemplate.update(
                "INSERT INTO sod_rules (permission_a_id, permission_b_id, description)"
                    + " VALUES (?, ?, 'Reverse conflict')",
                permB.getId(),
                permA.getId()));
  }

  @Test
  void jsonbColumnsAndOptimisticLockingRoundTrip() {
    User requester = saveUser();
    User approver = saveUser();
    TargetSystem system = saveSystem(requester);
    Change change = saveChange(requester);
    assertEquals(0L, change.getVersion());

    change.setTitle("Updated title");
    change = changeRepository.saveAndFlush(change);
    assertEquals(1L, change.getVersion());

    SystemChangeDetail detail = new SystemChangeDetail();
    detail.setChange(change);
    detail.setTargetSystem(system);
    detail.setSteps("Deploy patch");
    detail.setBackoutPlan("Restore backup");
    detail.setChecklist(List.of("Smoke test", "Check logs"));
    systemChangeDetailRepository.saveAndFlush(detail);
    assertEquals(
        List.of("Smoke test", "Check logs"),
        systemChangeDetailRepository.findById(change.getId()).orElseThrow().getChecklist());

    ApprovalStep step = new ApprovalStep();
    step.setChange(change);
    step.setRevision(1);
    step.setStepOrder(1);
    step.setRequiredRole(Role.MANAGER);
    step.setApprover(approver);
    step.setDecision(Decision.PENDING);
    step.setCreatedAt(NOW);
    step = approvalStepRepository.saveAndFlush(step);
    assertEquals(0L, step.getVersion());
    step.setDecision(Decision.APPROVED);
    step.setActedBy(approver);
    step.setDecidedAt(NOW);
    step = approvalStepRepository.saveAndFlush(step);
    assertEquals(1L, step.getVersion());

    ChangeRevision revision = new ChangeRevision();
    revision.setChange(change);
    revision.setRevision(1);
    revision.setSnapshot(Map.of("title", "Updated title", "riskLevel", "LOW"));
    revision.setSubmittedAt(NOW);
    revision = changeRevisionRepository.saveAndFlush(revision);
    assertEquals(
        "Updated title",
        changeRevisionRepository
            .findById(revision.getId())
            .orElseThrow()
            .getSnapshot()
            .get("title"));

    Notification notification = new Notification();
    notification.setUser(approver);
    notification.setChange(change);
    notification.setMessageKey("notification.step_assigned");
    notification.setMessageArgs(List.of("CHG-" + change.getId()));
    notification.setCreatedAt(NOW);
    notification = notificationRepository.saveAndFlush(notification);
    assertEquals(
        List.of("CHG-" + change.getId()),
        notificationRepository.findById(notification.getId()).orElseThrow().getMessageArgs());

    AuditLog auditLog = new AuditLog();
    auditLog.setActor(requester);
    auditLog.setAction(AuditAction.CHANGE_CREATED);
    auditLog.setEntityType("CHANGE");
    auditLog.setEntityId(change.getId());
    auditLog.setOldValue(Map.of());
    auditLog.setNewValue(Map.of("title", "Updated title"));
    auditLog.setCreatedAt(NOW);
    auditLog = auditLogRepository.save(auditLog);
    assertEquals(
        "Updated title",
        auditLogRepository.findById(auditLog.getId()).orElseThrow().getNewValue().get("title"));
  }

  @Test
  @Tag("R4")
  @Tag("R7")
  void submittedRevisionsAndAuditEventsCannotBeOverwritten() {
    Change change = saveChange(saveUser());
    ChangeRevision revision = new ChangeRevision();
    revision.setChange(change);
    revision.setRevision(1);
    revision.setSnapshot(Map.of("title", "Submitted"));
    revision.setSubmittedAt(NOW);
    revision = changeRevisionRepository.saveAndFlush(revision);
    AuditLog event = new AuditLog();
    event.setAction(AuditAction.CHANGE_SUBMITTED);
    event.setEntityType("CHANGE");
    event.setNewValue(Map.of("revision", 1));
    event.setCreatedAt(NOW);
    event = auditLogRepository.save(event);

    revision.setSnapshot(Map.of("title", "Other"));
    changeRevisionRepository.saveAndFlush(revision);
    event.setAction(AuditAction.CHANGE_UPDATED);
    event.setNewValue(Map.of("revision", 2));
    auditLogRepository.save(event);

    assertEquals(
        Map.of("title", "Submitted"),
        changeRevisionRepository.findById(revision.getId()).orElseThrow().getSnapshot());
    AuditLog stored = auditLogRepository.findById(event.getId()).orElseThrow();
    assertEquals(AuditAction.CHANGE_SUBMITTED, stored.getAction());
    assertEquals(Map.of("revision", 1), stored.getNewValue());
  }

  private User saveUser() {
    User user = new User();
    user.setUsername("u_" + suffix());
    user.setPasswordHash("bcrypt-placeholder");
    user.setFullName("Test User");
    user.setCreatedAt(NOW);
    user.setUpdatedAt(NOW);
    return userRepository.saveAndFlush(user);
  }

  private TargetSystem saveSystem(User owner) {
    TargetSystem system = new TargetSystem();
    system.setName("System " + suffix());
    system.setOwner(owner);
    system.setRiskLevel(RiskLevel.LOW);
    system.setCreatedAt(NOW);
    system.setUpdatedAt(NOW);
    return targetSystemRepository.saveAndFlush(system);
  }

  private Permission savePermission(TargetSystem system) {
    Permission permission = new Permission();
    permission.setSystem(system);
    permission.setCode("SYS.PERM_" + suffix());
    permission.setRiskLevel(RiskLevel.LOW);
    permission.setCreatedAt(NOW);
    return permissionRepository.saveAndFlush(permission);
  }

  private Change saveChange(User requester) {
    Change change = new Change();
    change.setType(ChangeType.SYSTEM_CHANGE);
    change.setTitle("Change " + suffix());
    change.setRiskLevel(RiskLevel.LOW);
    change.setRiskFloor(RiskLevel.LOW);
    change.setStatus(ChangeStatus.DRAFT);
    change.setRequester(requester);
    change.setCreatedAt(NOW);
    change.setUpdatedAt(NOW);
    return changeRepository.saveAndFlush(change);
  }

  private static String suffix() {
    return UUID.randomUUID().toString().substring(0, 8);
  }
}
