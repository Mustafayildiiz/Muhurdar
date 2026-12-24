package com.muhurdar.support;

import java.time.Instant;
import java.time.LocalDate;
import java.time.OffsetDateTime;
import java.time.ZoneId;
import java.time.ZoneOffset;
import org.springframework.jdbc.core.JdbcTemplate;

/** Stores records in states that the application cannot reach by itself yet. */
public class ChangeFixture {

  private static final Instant CREATED = Instant.parse("2026-12-10T09:00:00Z");
  private static final ZoneId ISTANBUL = ZoneId.of("Europe/Istanbul");

  private final JdbcTemplate jdbcTemplate;

  public ChangeFixture(JdbcTemplate jdbcTemplate) {
    this.jdbcTemplate = jdbcTemplate;
  }

  public Long systemChange(String requester, String system) {
    return systemChange(requester, system, "Bakım", "DRAFT", "HIGH", CREATED);
  }

  public Long systemChange(
      String requester,
      String system,
      String title,
      String status,
      String riskLevel,
      Instant created) {
    Long id = change("SYSTEM_CHANGE", requester, title, status, riskLevel, created);
    jdbcTemplate.update(
        "INSERT INTO system_change_details (change_id, target_system_id)"
            + " VALUES (?, (SELECT id FROM target_systems WHERE name = ?))",
        id,
        system);
    return id;
  }

  /** A draft with everything that R5 asks for. */
  public Long completeSystemChange(String requester, String system, String riskLevel) {
    Long id = systemChange(requester, system, "Bakım", "DRAFT", riskLevel, CREATED);
    jdbcTemplate.update(
        "UPDATE system_change_details SET steps = 'Yükselt', backout_plan = 'Yedekten dön',"
            + " checklist = '[\"Yedek alındı\"]' WHERE change_id = ?",
        id);
    return id;
  }

  /** A request that may be submitted: the period is short enough for HIGH. */
  public Long accessRequest(String requester, String targetUser, String permission) {
    return accessRequest(
        requester, targetUser, permission, "HIGH", LocalDate.now(ISTANBUL).plusDays(27));
  }

  public Long accessRequest(
      String requester,
      String targetUser,
      String permission,
      String riskLevel,
      LocalDate validUntil) {
    Long id = change("ACCESS_REQUEST", requester, "Yetki talebi", "DRAFT", riskLevel, CREATED);
    jdbcTemplate.update(
        "INSERT INTO access_request_details"
            + " (change_id, target_user_id, permission_id, valid_until, reason)"
            + " VALUES (?, (SELECT id FROM users WHERE username = ?),"
            + " (SELECT id FROM permissions WHERE code = ?), ?, 'Ay sonu')",
        id,
        targetUser,
        permission,
        validUntil);
    return id;
  }

  /** A closed request that has granted its permission for the given number of days. */
  public Long grantedAccessRequest(
      String requester, String targetUser, String permission, int days) {
    Long id =
        accessRequest(
            requester, targetUser, permission, "LOW", LocalDate.now(ISTANBUL).plusDays(days));
    jdbcTemplate.update(
        "UPDATE changes SET status = 'CLOSED', outcome = 'SUCCESS' WHERE id = ?", id);
    jdbcTemplate.update(
        "INSERT INTO user_permissions (user_id, permission_id, granted_by_change_id, valid_until)"
            + " SELECT target_user_id, permission_id, change_id, ? FROM access_request_details"
            + " WHERE change_id = ?",
        LocalDate.now(ISTANBUL).plusDays(days + 1L).atStartOfDay(ISTANBUL).toOffsetDateTime(),
        id);
    return id;
  }

  public void approvalStep(Long changeId, int order, String role, String approver) {
    jdbcTemplate.update(
        "INSERT INTO approval_steps (change_id, revision, step_order, required_role, approver_id)"
            + " VALUES (?, 1, ?, ?, (SELECT id FROM users WHERE username = ?))",
        changeId,
        order,
        role,
        approver);
  }

  private Long change(
      String type,
      String requester,
      String title,
      String status,
      String riskLevel,
      Instant created) {
    OffsetDateTime time = created.atOffset(ZoneOffset.UTC);
    return jdbcTemplate.queryForObject(
        "INSERT INTO changes (type, title, description, risk_level, risk_floor, status, outcome,"
            + " requester_id, created_at, updated_at)"
            + " VALUES (?, ?, 'Açıklama', ?, 'LOW', ?, ?,"
            + " (SELECT id FROM users WHERE username = ?), ?, ?) RETURNING id",
        Long.class,
        type,
        title,
        riskLevel,
        status,
        "CLOSED".equals(status) || "IMPLEMENTED".equals(status) ? "SUCCESS" : null,
        requester,
        time,
        time);
  }
}
