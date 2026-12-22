-- Muhurdar initial schema (docs/04-database-design.md)

CREATE TABLE users (
    id                    BIGSERIAL    PRIMARY KEY,
    username              VARCHAR(64)  NOT NULL UNIQUE,
    password_hash         VARCHAR(100) NOT NULL,
    full_name             VARCHAR(120) NOT NULL,
    manager_id            BIGINT       REFERENCES users (id),
    active                BOOLEAN      NOT NULL DEFAULT TRUE,
    locale                VARCHAR(5)   NOT NULL DEFAULT 'tr',
    theme                 VARCHAR(10)  NOT NULL DEFAULT 'SYSTEM',
    is_demo               BOOLEAN      NOT NULL DEFAULT FALSE,
    failed_login_count    INT          NOT NULL DEFAULT 0,
    first_failed_login_at TIMESTAMPTZ,
    locked_until          TIMESTAMPTZ,
    created_at            TIMESTAMPTZ  NOT NULL DEFAULT NOW(),
    updated_at            TIMESTAMPTZ  NOT NULL DEFAULT NOW(),
    CONSTRAINT chk_users_locale CHECK (locale IN ('tr', 'en')),
    CONSTRAINT chk_users_theme CHECK (theme IN ('LIGHT', 'DARK', 'SYSTEM')),
    CONSTRAINT chk_users_failed_login_count CHECK (failed_login_count >= 0)
);

CREATE TABLE roles (
    id   BIGSERIAL   PRIMARY KEY,
    name VARCHAR(32) NOT NULL UNIQUE,
    CONSTRAINT chk_roles_name CHECK (
        name IN ('EMPLOYEE', 'MANAGER', 'SYSTEM_OWNER', 'SECURITY', 'AUDITOR', 'ADMIN')
    )
);

CREATE TABLE user_roles (
    user_id BIGINT NOT NULL REFERENCES users (id) ON DELETE CASCADE,
    role_id BIGINT NOT NULL REFERENCES roles (id) ON DELETE CASCADE,
    PRIMARY KEY (user_id, role_id)
);

CREATE TABLE target_systems (
    id         BIGSERIAL    PRIMARY KEY,
    name       VARCHAR(120) NOT NULL UNIQUE,
    owner_id   BIGINT       NOT NULL REFERENCES users (id),
    risk_level VARCHAR(16)  NOT NULL,
    created_at TIMESTAMPTZ  NOT NULL DEFAULT NOW(),
    updated_at TIMESTAMPTZ  NOT NULL DEFAULT NOW(),
    CONSTRAINT chk_target_systems_risk_level CHECK (risk_level IN ('LOW', 'MEDIUM', 'HIGH'))
);

CREATE TABLE permissions (
    id         BIGSERIAL    PRIMARY KEY,
    system_id  BIGINT       NOT NULL REFERENCES target_systems (id),
    code       VARCHAR(100) NOT NULL UNIQUE,
    risk_level VARCHAR(16)  NOT NULL,
    created_at TIMESTAMPTZ  NOT NULL DEFAULT NOW(),
    CONSTRAINT chk_permissions_risk_level CHECK (risk_level IN ('LOW', 'MEDIUM', 'HIGH'))
);

CREATE TABLE sod_rules (
    id              BIGSERIAL    PRIMARY KEY,
    permission_a_id BIGINT       NOT NULL REFERENCES permissions (id),
    permission_b_id BIGINT       NOT NULL REFERENCES permissions (id),
    description     TEXT         NOT NULL,
    created_at      TIMESTAMPTZ  NOT NULL DEFAULT NOW(),
    CONSTRAINT chk_sod_rules_distinct CHECK (permission_a_id <> permission_b_id)
);

CREATE UNIQUE INDEX uq_sod_rules_pair
    ON sod_rules (LEAST(permission_a_id, permission_b_id), GREATEST(permission_a_id, permission_b_id));

CREATE TABLE changes (
    id           BIGSERIAL    PRIMARY KEY,
    type         VARCHAR(32)  NOT NULL,
    title        VARCHAR(200) NOT NULL,
    description  TEXT,
    risk_level   VARCHAR(16)  NOT NULL,
    risk_floor   VARCHAR(16)  NOT NULL,
    status       VARCHAR(32)  NOT NULL,
    revision     INT          NOT NULL DEFAULT 1,
    requester_id BIGINT       NOT NULL REFERENCES users (id),
    planned_at   TIMESTAMPTZ,
    outcome      VARCHAR(32),
    result_note  TEXT,
    cancelled_at TIMESTAMPTZ,
    version      BIGINT       NOT NULL DEFAULT 0,
    created_at   TIMESTAMPTZ  NOT NULL DEFAULT NOW(),
    updated_at   TIMESTAMPTZ  NOT NULL DEFAULT NOW(),
    CONSTRAINT chk_changes_type CHECK (type IN ('SYSTEM_CHANGE', 'ACCESS_REQUEST', 'ACCESS_REVOKE')),
    CONSTRAINT chk_changes_risk_level CHECK (risk_level IN ('LOW', 'MEDIUM', 'HIGH')),
    CONSTRAINT chk_changes_risk_floor CHECK (risk_floor IN ('LOW', 'MEDIUM', 'HIGH')),
    CONSTRAINT chk_changes_risk_gte_floor CHECK (
        (CASE risk_level WHEN 'LOW' THEN 1 WHEN 'MEDIUM' THEN 2 WHEN 'HIGH' THEN 3 END)
        >=
        (CASE risk_floor WHEN 'LOW' THEN 1 WHEN 'MEDIUM' THEN 2 WHEN 'HIGH' THEN 3 END)
    ),
    CONSTRAINT chk_changes_status CHECK (
        status IN (
            'DRAFT',
            'PENDING_APPROVAL',
            'APPROVED',
            'IN_PROGRESS',
            'IMPLEMENTED',
            'CLOSED',
            'CANCELLED'
        )
    ),
    CONSTRAINT chk_changes_revision CHECK (revision >= 1),
    CONSTRAINT chk_changes_outcome CHECK (
        outcome IS NULL OR outcome IN ('SUCCESS', 'FAILED_ROLLED_BACK', 'PARTIAL')
    ),
    CONSTRAINT chk_changes_outcome_required CHECK (
        status NOT IN ('IMPLEMENTED', 'CLOSED') OR outcome IS NOT NULL
    )
);

CREATE TABLE user_permissions (
    id                   BIGSERIAL   PRIMARY KEY,
    user_id              BIGINT      NOT NULL REFERENCES users (id),
    permission_id        BIGINT      NOT NULL REFERENCES permissions (id),
    granted_by_change_id BIGINT      REFERENCES changes (id),
    valid_until          TIMESTAMPTZ NOT NULL,
    revoked_at           TIMESTAMPTZ,
    revoked_by_change_id BIGINT      REFERENCES changes (id),
    created_at           TIMESTAMPTZ NOT NULL DEFAULT NOW()
);

CREATE TABLE system_change_details (
    change_id        BIGINT PRIMARY KEY REFERENCES changes (id) ON DELETE CASCADE,
    target_system_id BIGINT NOT NULL REFERENCES target_systems (id),
    steps            TEXT,
    backout_plan     TEXT,
    checklist        JSONB  NOT NULL DEFAULT '[]'::jsonb
);

CREATE TABLE access_request_details (
    change_id          BIGINT PRIMARY KEY REFERENCES changes (id) ON DELETE CASCADE,
    target_user_id     BIGINT NOT NULL REFERENCES users (id),
    permission_id      BIGINT NOT NULL REFERENCES permissions (id),
    valid_until        DATE   NOT NULL,
    reason             TEXT,
    user_permission_id BIGINT REFERENCES user_permissions (id)
);

CREATE TABLE approval_steps (
    id                  BIGSERIAL   PRIMARY KEY,
    change_id           BIGINT      NOT NULL REFERENCES changes (id) ON DELETE CASCADE,
    revision            INT         NOT NULL,
    step_order          INT         NOT NULL,
    required_role       VARCHAR(32) NOT NULL,
    approver_id         BIGINT      NOT NULL REFERENCES users (id),
    acted_by_id         BIGINT      REFERENCES users (id),
    acted_as_delegate   BOOLEAN     NOT NULL DEFAULT FALSE,
    decision            VARCHAR(16) NOT NULL DEFAULT 'PENDING',
    comment             TEXT,
    decided_at          TIMESTAMPTZ,
    added_by_risk_raise BOOLEAN     NOT NULL DEFAULT FALSE,
    version             BIGINT      NOT NULL DEFAULT 0,
    created_at          TIMESTAMPTZ NOT NULL DEFAULT NOW(),
    CONSTRAINT uq_approval_steps_order UNIQUE (change_id, revision, step_order),
    CONSTRAINT chk_approval_steps_revision CHECK (revision >= 1),
    CONSTRAINT chk_approval_steps_order CHECK (step_order >= 1),
    CONSTRAINT chk_approval_steps_role CHECK (
        required_role IN ('MANAGER', 'SYSTEM_OWNER', 'SECURITY')
    ),
    CONSTRAINT chk_approval_steps_decision CHECK (
        decision IN ('PENDING', 'APPROVED', 'REJECTED', 'VOID')
    )
);

CREATE TABLE change_revisions (
    id           BIGSERIAL   PRIMARY KEY,
    change_id    BIGINT      NOT NULL REFERENCES changes (id) ON DELETE CASCADE,
    revision     INT         NOT NULL,
    snapshot     JSONB       NOT NULL,
    submitted_at TIMESTAMPTZ NOT NULL DEFAULT NOW(),
    CONSTRAINT uq_change_revisions UNIQUE (change_id, revision),
    CONSTRAINT chk_change_revisions_revision CHECK (revision >= 1)
);

CREATE TABLE delegations (
    id           BIGSERIAL   PRIMARY KEY,
    from_user_id BIGINT      NOT NULL REFERENCES users (id),
    to_user_id   BIGINT      NOT NULL REFERENCES users (id),
    role         VARCHAR(32) NOT NULL,
    starts_at    TIMESTAMPTZ NOT NULL,
    ends_at      TIMESTAMPTZ NOT NULL,
    created_at   TIMESTAMPTZ NOT NULL DEFAULT NOW(),
    CONSTRAINT chk_delegations_distinct_users CHECK (from_user_id <> to_user_id),
    CONSTRAINT chk_delegations_role CHECK (role IN ('MANAGER', 'SYSTEM_OWNER', 'SECURITY')),
    CONSTRAINT chk_delegations_range CHECK (ends_at > starts_at),
    CONSTRAINT chk_delegations_max_duration CHECK (ends_at <= starts_at + INTERVAL '30 days')
);

CREATE TABLE notifications (
    id           BIGSERIAL    PRIMARY KEY,
    user_id      BIGINT       NOT NULL REFERENCES users (id),
    change_id    BIGINT       REFERENCES changes (id) ON DELETE CASCADE,
    message_key  VARCHAR(120) NOT NULL,
    message_args JSONB        NOT NULL DEFAULT '[]'::jsonb,
    read_at      TIMESTAMPTZ,
    created_at   TIMESTAMPTZ  NOT NULL DEFAULT NOW()
);

CREATE TABLE audit_logs (
    id          BIGSERIAL    PRIMARY KEY,
    actor_id    BIGINT       REFERENCES users (id),
    action      VARCHAR(64)  NOT NULL,
    entity_type VARCHAR(64)  NOT NULL,
    entity_id   BIGINT,
    old_value   JSONB,
    new_value   JSONB,
    created_at  TIMESTAMPTZ  NOT NULL DEFAULT NOW()
);

-- Indexes for frequent queries
CREATE INDEX idx_users_manager_id ON users (manager_id);
CREATE INDEX idx_permissions_system_id ON permissions (system_id);
CREATE INDEX idx_changes_status ON changes (status);
CREATE INDEX idx_changes_requester_id ON changes (requester_id);
CREATE INDEX idx_changes_created_at ON changes (created_at);
CREATE INDEX idx_changes_type_status ON changes (type, status);
CREATE INDEX idx_user_permissions_user_id ON user_permissions (user_id);
CREATE INDEX idx_user_permissions_valid_until ON user_permissions (valid_until);
CREATE INDEX idx_approval_steps_approver_decision ON approval_steps (approver_id, decision);
CREATE INDEX idx_approval_steps_change_revision ON approval_steps (change_id, revision);
CREATE INDEX idx_delegations_from_user ON delegations (from_user_id);
CREATE INDEX idx_delegations_to_user ON delegations (to_user_id);
CREATE INDEX idx_delegations_ends_at ON delegations (ends_at);
CREATE INDEX idx_notifications_user_read ON notifications (user_id, read_at);
CREATE INDEX idx_notifications_created_at ON notifications (created_at);
CREATE INDEX idx_audit_logs_entity ON audit_logs (entity_type, entity_id);
CREATE INDEX idx_audit_logs_actor_id ON audit_logs (actor_id);
CREATE INDEX idx_audit_logs_action ON audit_logs (action);
CREATE INDEX idx_audit_logs_created_at ON audit_logs (created_at);
