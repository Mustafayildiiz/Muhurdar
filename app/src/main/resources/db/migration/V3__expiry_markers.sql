-- Set once, when the scheduled job has recorded that a permission or a delegation is over. Without
-- them every run would find the same rows again. Whether a row is in force never depends on them:
-- that is decided by its dates on each use (R10).
ALTER TABLE user_permissions
    ADD COLUMN expired_at TIMESTAMPTZ;

-- Also set when a delegation is ended early, because that is not an expiry.
ALTER TABLE delegations
    ADD COLUMN closed_at TIMESTAMPTZ;

UPDATE delegations d
SET closed_at = d.ends_at
WHERE EXISTS (
    SELECT 1
    FROM audit_logs a
    WHERE a.entity_type = 'DELEGATION' AND a.action = 'DELEGATION_ENDED' AND a.entity_id = d.id
);
