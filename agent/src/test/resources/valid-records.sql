-- People, a high risk change that went through all its states, and a granted permission.
-- No rule is broken; the tests change one thing at a time.
TRUNCATE users, target_systems, permissions, changes, audit_logs, delegations RESTART IDENTITY CASCADE;

INSERT INTO users (id, username, password_hash, full_name) VALUES
    (1, 'emp', 'x', 'Employee'), (2, 'mgr', 'x', 'Manager'), (3, 'owner', 'x', 'Owner'),
    (4, 'sec', 'x', 'Security'), (5, 'mgr-delegate', 'x', 'Delegate'), (6, 'outsider', 'x', 'Outsider');
INSERT INTO target_systems (id, name, owner_id, risk_level) VALUES (1, 'ERP', 3, 'HIGH'), (2, 'CRM', 3, 'LOW');
INSERT INTO permissions (id, system_id, code, risk_level) VALUES
    (1, 1, 'ERP.CREATE', 'MEDIUM'), (2, 1, 'ERP.APPROVE', 'HIGH'), (3, 2, 'CRM.VIEW', 'LOW');
INSERT INTO sod_rules (permission_a_id, permission_b_id, description) VALUES (1, 2, 'x');
INSERT INTO delegations (from_user_id, to_user_id, role, starts_at, ends_at) VALUES
    (2, 5, 'MANAGER', NOW() - INTERVAL '5 days', NOW() + INTERVAL '5 days');

-- Change 1: rejected once, then approved by a delegate, the owner and security.
INSERT INTO changes (id, type, title, description, risk_level, risk_floor, status, revision,
                     requester_id, planned_at, outcome, result_note) VALUES
    (1, 'SYSTEM_CHANGE', 'Update', 'Text', 'HIGH', 'HIGH', 'CLOSED', 2, 1,
     '2026-12-27T10:00:00.123456Z', 'SUCCESS', 'Done');
INSERT INTO system_change_details (change_id, target_system_id, steps, backout_plan, checklist) VALUES
    (1, 1, 'Stop, update, start', 'Restore', '["Backup"]');
INSERT INTO change_revisions (change_id, revision, snapshot)
SELECT 1, revision, JSONB_BUILD_OBJECT(
    'title', 'Update', 'description', 'Text', 'riskLevel', 'HIGH', 'riskFloor', 'HIGH',
    'plannedAt', '2026-12-27T13:00:00.123456+03:00', 'targetSystemId', 1, 'targetSystem', 'ERP',
    'steps', 'Stop, update, start', 'backoutPlan', 'Restore',
    'checklist', JSONB_BUILD_ARRAY('Backup'))
FROM GENERATE_SERIES(1, 2) AS revision;
INSERT INTO approval_steps (id, change_id, revision, step_order, required_role, approver_id,
                            acted_by_id, acted_as_delegate, decision, decided_at) VALUES
    (1, 1, 1, 1, 'MANAGER', 2, 2, FALSE, 'REJECTED', NOW() - INTERVAL '9 hours'),
    (2, 1, 1, 2, 'SYSTEM_OWNER', 3, NULL, FALSE, 'VOID', NOW() - INTERVAL '9 hours'),
    (3, 1, 1, 3, 'SECURITY', 4, NULL, FALSE, 'VOID', NOW() - INTERVAL '9 hours'),
    (4, 1, 2, 1, 'MANAGER', 2, 5, TRUE, 'APPROVED', NOW() - INTERVAL '8 hours'),
    (5, 1, 2, 2, 'SYSTEM_OWNER', 3, 3, FALSE, 'APPROVED', NOW() - INTERVAL '7 hours'),
    (6, 1, 2, 3, 'SECURITY', 4, 4, FALSE, 'APPROVED', NOW() - INTERVAL '6 hours');

-- Change 2: emp gets a permission. Change 3: it is revoked again, which needs neither steps nor a note.
INSERT INTO changes (id, type, title, risk_level, risk_floor, status, requester_id, outcome, result_note) VALUES
    (2, 'ACCESS_REQUEST', 'Access', 'LOW', 'LOW', 'CLOSED', 6, 'SUCCESS', 'Granted'),
    (3, 'ACCESS_REVOKE', 'Revoke', 'HIGH', 'HIGH', 'CLOSED', 1, 'SUCCESS', NULL);
INSERT INTO user_permissions (id, user_id, permission_id, granted_by_change_id, valid_until, created_at,
                              revoked_at, revoked_by_change_id) VALUES
    (1, 1, 3, 2, NOW() + INTERVAL '2160 hours', NOW(), NOW(), 3);
INSERT INTO access_request_details (change_id, target_user_id, permission_id, valid_until, reason, user_permission_id) VALUES
    (2, 1, 3, '2027-01-20', 'Work', 1), (3, 1, 3, '2027-01-20', 'Over', 1);
INSERT INTO change_revisions (change_id, revision, snapshot) VALUES
    (2, 1, '{"title": "Access", "description": null, "riskLevel": "LOW", "plannedAt": null,
             "targetUserId": 1, "permissionId": 3, "validUntil": "2027-01-20", "reason": "Work"}');
INSERT INTO approval_steps (id, change_id, revision, step_order, required_role, approver_id,
                            acted_by_id, decision, decided_at) VALUES
    (7, 2, 1, 1, 'MANAGER', 2, 2, 'APPROVED', NOW() - INTERVAL '2 hours'),
    (8, 2, 1, 2, 'SYSTEM_OWNER', 3, 3, 'APPROVED', NOW() - INTERVAL '1 hour');

INSERT INTO audit_logs (action, entity_type, entity_id, new_value) VALUES
    ('CHANGE_CREATED', 'CHANGE', 1, NULL), ('CHANGE_SUBMITTED', 'CHANGE', 1, NULL),
    ('STEP_REJECTED', 'APPROVAL_STEP', 1, NULL),
    ('STEPS_VOIDED', 'APPROVAL_STEP', NULL, '{"changeId": 1, "stepIds": [2, 3]}'),
    ('CHANGE_RETURNED_TO_DRAFT', 'CHANGE', 1, NULL), ('CHANGE_SUBMITTED', 'CHANGE', 1, NULL),
    ('STEP_APPROVED', 'APPROVAL_STEP', 4, NULL), ('STEP_APPROVED', 'APPROVAL_STEP', 5, NULL),
    ('STEP_APPROVED', 'APPROVAL_STEP', 6, NULL), ('CHANGE_APPROVED', 'CHANGE', 1, NULL),
    ('CHANGE_STARTED', 'CHANGE', 1, NULL), ('RESULT_RECORDED', 'CHANGE', 1, NULL),
    ('CHANGE_CLOSED', 'CHANGE', 1, NULL),
    ('CHANGE_CREATED', 'CHANGE', 2, NULL), ('CHANGE_SUBMITTED', 'CHANGE', 2, NULL),
    ('STEP_APPROVED', 'APPROVAL_STEP', 7, NULL), ('STEP_APPROVED', 'APPROVAL_STEP', 8, NULL),
    ('CHANGE_APPROVED', 'CHANGE', 2, NULL), ('PERMISSION_GRANTED', 'USER_PERMISSION', 1, NULL),
    ('RESULT_RECORDED', 'CHANGE', 2, NULL), ('CHANGE_CLOSED', 'CHANGE', 2, NULL),
    ('CHANGE_CREATED', 'CHANGE', 3, NULL), ('PERMISSION_REVOKED', 'USER_PERMISSION', 1, NULL),
    ('RESULT_RECORDED', 'CHANGE', 3, NULL), ('CHANGE_CLOSED', 'CHANGE', 3, NULL);
