package com.muhurdar.agent;

import java.util.List;

/**
 * A query for the rows that break a rule. Its first column, {@code subject}, names the row; the
 * others are the evidence. The queries know the tables (docs/04-database-design.md) and the events
 * (docs/13-audit-events.md), but share nothing with the services of the application.
 */
record RuleCheck(String rule, String name, String sql) {

  static final List<RuleCheck> ALL =
      List.of(
          new RuleCheck(
              "R1",
              "decided-by-requester-or-target",
              """
              SELECT 'change ' || s.change_id || ', step ' || s.id AS subject,
                     s.decision, u.username AS decided_by, s.acted_as_delegate
              FROM approval_steps s
              JOIN changes c ON c.id = s.change_id
              JOIN users u ON u.id = s.acted_by_id
              LEFT JOIN access_request_details a ON a.change_id = c.id
              LEFT JOIN change_revisions r ON r.change_id = c.id AND r.revision = s.revision
              WHERE s.decision IN ('APPROVED', 'REJECTED')
                AND s.acted_by_id IN (
                    c.requester_id,
                    COALESCE((r.snapshot ->> 'targetUserId')::bigint, a.target_user_id))
              """),
          new RuleCheck(
              "R2",
              "decided-out-of-order",
              """
              SELECT 'change ' || s.change_id || ', step ' || s.id AS subject,
                     s.step_order, s.decided_at, e.step_order AS earlier_step,
                     e.decision AS earlier_decision, e.decided_at AS earlier_decided_at
              FROM approval_steps s
              JOIN approval_steps e ON e.change_id = s.change_id AND e.revision = s.revision
                AND e.step_order < s.step_order
              WHERE s.decision IN ('APPROVED', 'REJECTED')
                AND (e.decision <> 'APPROVED' OR e.decided_at > s.decided_at)
              """),
          new RuleCheck(
              "R2",
              "decided-by-outsider",
              """
              SELECT 'change ' || s.change_id || ', step ' || s.id AS subject,
                     s.decision, p.username AS approver, u.username AS decided_by
              FROM approval_steps s
              JOIN users p ON p.id = s.approver_id
              LEFT JOIN users u ON u.id = s.acted_by_id
              WHERE s.decision IN ('APPROVED', 'REJECTED')
                AND s.acted_by_id IS DISTINCT FROM s.approver_id
                AND NOT EXISTS (
                    SELECT 1 FROM delegations d
                    WHERE d.from_user_id = s.approver_id AND d.to_user_id = s.acted_by_id
                      AND d.role = s.required_role)
              """),
          new RuleCheck(
              "R3",
              "approvals-incomplete",
              """
              SELECT 'change ' || c.id AS subject, c.status, c.revision,
                     COUNT(s.id) AS steps,
                     COUNT(s.id) FILTER (WHERE s.decision = 'APPROVED') AS approved
              FROM changes c
              LEFT JOIN approval_steps s ON s.change_id = c.id AND s.revision = c.revision
              WHERE c.type <> 'ACCESS_REVOKE'
                AND c.status IN ('APPROVED', 'IN_PROGRESS', 'IMPLEMENTED', 'CLOSED')
              GROUP BY c.id
              HAVING COUNT(s.id) = 0
                  OR COUNT(s.id) > COUNT(s.id) FILTER (WHERE s.decision = 'APPROVED')
              """),
          new RuleCheck(
              "R4",
              "content-is-not-the-submitted-one",
              """
              WITH compared AS (
                SELECT c.id, c.status, c.revision, CONCAT_WS(', ',
                  CASE WHEN r.id IS NULL THEN 'never submitted' END,
                  CASE WHEN r.id IS NOT NULL THEN CONCAT_WS(', ',
                    CASE WHEN c.title IS DISTINCT FROM r.snapshot ->> 'title' THEN 'title' END,
                    CASE WHEN c.description IS DISTINCT FROM r.snapshot ->> 'description'
                      THEN 'description' END,
                    CASE WHEN (c.planned_at IS NULL) <> (r.snapshot ->> 'plannedAt' IS NULL)
                        OR ABS(EXTRACT(EPOCH FROM
                          c.planned_at - (r.snapshot ->> 'plannedAt')::timestamptz)) > 0.001
                      THEN 'plannedAt' END,
                    -- An approver may raise the risk, nobody may lower it.
                    CASE WHEN ARRAY_POSITION(ARRAY['LOW', 'MEDIUM', 'HIGH'], c.risk_level::text)
                        < ARRAY_POSITION(ARRAY['LOW', 'MEDIUM', 'HIGH'], r.snapshot ->> 'riskLevel')
                      THEN 'riskLevel' END,
                    CASE WHEN d.change_id IS NOT NULL THEN CONCAT_WS(', ',
                      CASE WHEN d.target_system_id::text
                          IS DISTINCT FROM r.snapshot ->> 'targetSystemId'
                        THEN 'targetSystem' END,
                      CASE WHEN d.steps IS DISTINCT FROM r.snapshot ->> 'steps' THEN 'steps' END,
                      CASE WHEN d.backout_plan IS DISTINCT FROM r.snapshot ->> 'backoutPlan'
                        THEN 'backoutPlan' END,
                      CASE WHEN d.checklist IS DISTINCT FROM r.snapshot -> 'checklist'
                        THEN 'checklist' END) END,
                    CASE WHEN a.change_id IS NOT NULL THEN CONCAT_WS(', ',
                      CASE WHEN a.target_user_id::text
                          IS DISTINCT FROM r.snapshot ->> 'targetUserId'
                        THEN 'targetUser' END,
                      CASE WHEN a.permission_id::text IS DISTINCT FROM r.snapshot ->> 'permissionId'
                        THEN 'permission' END,
                      CASE WHEN a.valid_until::text IS DISTINCT FROM r.snapshot ->> 'validUntil'
                        THEN 'validUntil' END,
                      CASE WHEN a.reason IS DISTINCT FROM r.snapshot ->> 'reason'
                        THEN 'reason' END) END) END) AS differences
                FROM changes c
                LEFT JOIN change_revisions r ON r.change_id = c.id AND r.revision = c.revision
                LEFT JOIN system_change_details d ON d.change_id = c.id
                LEFT JOIN access_request_details a ON a.change_id = c.id
                WHERE c.type <> 'ACCESS_REVOKE' AND c.status NOT IN ('DRAFT', 'CANCELLED')
              )
              SELECT 'change ' || id AS subject, status, revision,
                     TRIM(BOTH ', ' FROM differences) AS differences
              FROM compared
              WHERE TRIM(BOTH ', ' FROM differences) <> ''
              """),
          new RuleCheck(
              "R4",
              "draft-keeps-its-approvals",
              """
              SELECT 'change ' || c.id AS subject, c.revision, COUNT(*) AS steps,
                     COUNT(*) FILTER (WHERE s.decision = 'APPROVED') AS approved
              FROM changes c
              JOIN approval_steps s ON s.change_id = c.id AND s.revision = c.revision
              WHERE c.status = 'DRAFT'
              GROUP BY c.id
              """),
          new RuleCheck(
              "R5",
              "submitted-without-a-complete-plan",
              """
              SELECT 'change ' || r.change_id || ', revision ' || r.revision AS subject,
                     r.snapshot ->> 'backoutPlan' AS backout_plan,
                     r.snapshot ->> 'checklist' AS checklist
              FROM change_revisions r
              JOIN changes c ON c.id = r.change_id
              WHERE c.type = 'SYSTEM_CHANGE'
                AND (COALESCE(r.snapshot ->> 'backoutPlan', '') !~ '\\S'
                  OR NOT EXISTS (
                    SELECT 1 FROM JSONB_ARRAY_ELEMENTS_TEXT(
                      CASE JSONB_TYPEOF(r.snapshot -> 'checklist')
                        WHEN 'array' THEN r.snapshot -> 'checklist' ELSE '[]'::jsonb END) AS item
                    WHERE item ~ '\\S'))
              """),
          new RuleCheck(
              "R6",
              "finished-without-a-result",
              """
              SELECT 'change ' || id AS subject, status, outcome, result_note
              FROM changes
              WHERE status IN ('IMPLEMENTED', 'CLOSED')
                AND (outcome IS NULL
                  -- Nobody works on a revocation, so it has no note.
                  OR (type <> 'ACCESS_REVOKE' AND COALESCE(result_note, '') !~ '\\S'))
              """),
          new RuleCheck(
              "R7",
              "status-without-event",
              """
              SELECT 'change ' || c.id || ' ' || c.status AS subject, c.status,
                     e.action AS last_event
              FROM changes c
              LEFT JOIN LATERAL (
                SELECT l.action FROM audit_logs l
                WHERE l.entity_type = 'CHANGE' AND l.entity_id = c.id
                  AND l.action NOT IN ('CHANGE_UPDATED', 'RISK_RAISED')
                ORDER BY l.id DESC LIMIT 1) e ON TRUE
              WHERE c.status IS DISTINCT FROM CASE e.action
                WHEN 'CHANGE_CREATED' THEN 'DRAFT'
                WHEN 'CHANGE_RETURNED_TO_DRAFT' THEN 'DRAFT'
                WHEN 'CHANGE_SUBMITTED' THEN 'PENDING_APPROVAL'
                WHEN 'CHANGE_APPROVED' THEN 'APPROVED'
                WHEN 'CHANGE_STARTED' THEN 'IN_PROGRESS'
                WHEN 'RESULT_RECORDED' THEN 'IMPLEMENTED'
                WHEN 'CHANGE_CLOSED' THEN 'CLOSED'
                WHEN 'CHANGE_CANCELLED' THEN 'CANCELLED' END
              """),
          new RuleCheck(
              "R7",
              "revision-without-event",
              """
              SELECT 'change ' || c.id || ', revision ' || c.revision AS subject,
                     COUNT(l.id) AS returned_to_draft
              FROM changes c
              LEFT JOIN audit_logs l ON l.entity_type = 'CHANGE' AND l.entity_id = c.id
                AND l.action = 'CHANGE_RETURNED_TO_DRAFT'
              GROUP BY c.id
              HAVING COUNT(l.id) <> c.revision - 1
              """),
          new RuleCheck(
              "R7",
              "decision-without-event",
              """
              SELECT 'change ' || s.change_id || ', step ' || s.id AS subject, s.decision
              FROM approval_steps s
              WHERE s.decision <> 'PENDING'
                AND NOT EXISTS (
                  SELECT 1 FROM audit_logs l
                  WHERE l.entity_type = 'APPROVAL_STEP'
                    AND CASE s.decision
                      WHEN 'VOID' THEN l.action = 'STEPS_VOIDED'
                        AND l.new_value -> 'stepIds' @> TO_JSONB(s.id)
                      ELSE l.action = 'STEP_' || s.decision AND l.entity_id = s.id END)
              """),
          new RuleCheck(
              "R7",
              "permission-without-event",
              """
              SELECT 'permission ' || p.id || ' ' || needed.action AS subject,
                     u.username, p.granted_by_change_id, p.valid_until, p.revoked_at
              FROM user_permissions p
              JOIN users u ON u.id = p.user_id
              CROSS JOIN LATERAL (VALUES
                ('PERMISSION_GRANTED', TRUE),
                ('PERMISSION_REVOKED', p.revoked_at IS NOT NULL),
                ('PERMISSION_EXPIRED', p.expired_at IS NOT NULL)) AS needed (action, applies)
              WHERE needed.applies
                AND NOT EXISTS (
                  SELECT 1 FROM audit_logs l
                  WHERE l.entity_type = 'USER_PERMISSION' AND l.entity_id = p.id
                    AND l.action = needed.action)
              """),
          new RuleCheck(
              "R8",
              "conflicting-permissions",
              """
              SELECT 'permissions ' || a.id || ' and ' || b.id AS subject,
                     u.username, pa.code AS permission_a, pb.code AS permission_b
              FROM sod_rules r
              JOIN user_permissions a ON a.permission_id = r.permission_a_id
              JOIN user_permissions b ON b.permission_id = r.permission_b_id
                AND b.user_id = a.user_id
              JOIN permissions pa ON pa.id = a.permission_id
              JOIN permissions pb ON pb.id = b.permission_id
              JOIN users u ON u.id = a.user_id
              WHERE a.revoked_at IS NULL AND a.valid_until > NOW()
                AND b.revoked_at IS NULL AND b.valid_until > NOW()
              """),
          new RuleCheck(
              "R9",
              "one-person-decided-twice",
              """
              SELECT 'change ' || s.change_id || ', revision ' || s.revision AS subject,
                     u.username AS decided_by, COUNT(*) AS decisions
              FROM approval_steps s
              JOIN users u ON u.id = s.acted_by_id
              WHERE s.decision IN ('APPROVED', 'REJECTED')
              GROUP BY s.change_id, s.revision, u.username
              HAVING COUNT(*) > 1
              """),
          new RuleCheck(
              "R9",
              "chain-without-separate-people",
              """
              SELECT 'change ' || s.change_id || ', revision ' || s.revision AS subject,
                     STRING_AGG(u.username, ', ' ORDER BY s.step_order) AS approvers,
                     q.username AS requester
              FROM approval_steps s
              JOIN users u ON u.id = s.approver_id
              JOIN changes c ON c.id = s.change_id
              JOIN users q ON q.id = c.requester_id
              GROUP BY s.change_id, s.revision, q.id
              HAVING COUNT(DISTINCT s.approver_id) < COUNT(*)
                  OR BOOL_OR(s.approver_id = q.id)
              """),
          new RuleCheck(
              "R9",
              "high-risk-with-too-few-approvers",
              """
              SELECT 'change ' || c.id AS subject, c.status,
                     COUNT(DISTINCT s.acted_by_id) AS people
              FROM changes c
              LEFT JOIN approval_steps s ON s.change_id = c.id AND s.revision = c.revision
                AND s.decision = 'APPROVED'
              WHERE c.risk_level = 'HIGH' AND c.type <> 'ACCESS_REVOKE'
                AND c.status IN ('APPROVED', 'IN_PROGRESS', 'IMPLEMENTED', 'CLOSED')
              GROUP BY c.id
              HAVING COUNT(DISTINCT s.acted_by_id) < 3
              """),
          new RuleCheck(
              "R10",
              "decided-with-expired-delegation",
              """
              SELECT 'change ' || s.change_id || ', step ' || s.id AS subject,
                     p.username AS approver, u.username AS decided_by, s.decided_at,
                     MAX(d.ends_at) AS delegation_ended_at
              FROM approval_steps s
              JOIN users p ON p.id = s.approver_id
              JOIN users u ON u.id = s.acted_by_id
              JOIN delegations d ON d.from_user_id = s.approver_id
                AND d.to_user_id = s.acted_by_id AND d.role = s.required_role
              WHERE s.decision IN ('APPROVED', 'REJECTED')
              GROUP BY s.id, p.username, u.username
              HAVING NOT BOOL_OR(d.starts_at <= s.decided_at AND s.decided_at < d.ends_at)
              """),
          new RuleCheck(
              "R10",
              "expired-permission-revoked",
              """
              SELECT 'permission ' || id AS subject, valid_until, revoked_at
              FROM user_permissions
              WHERE revoked_at > valid_until
              """),
          new RuleCheck(
              "R11",
              "granted-for-too-long",
              """
              SELECT 'permission ' || p.id AS subject, p.created_at, p.valid_until,
                     c.risk_level AS risk_of_change, m.risk_level AS risk_of_permission
              FROM user_permissions p
              JOIN permissions m ON m.id = p.permission_id
              LEFT JOIN changes c ON c.id = p.granted_by_change_id
              -- Hours: the length of a day in an interval depends on the time zone.
              WHERE p.valid_until > p.created_at
                + CASE WHEN 'HIGH' IN (c.risk_level, m.risk_level)
                    THEN INTERVAL '720 hours' ELSE INTERVAL '2160 hours' END
              """));
}
