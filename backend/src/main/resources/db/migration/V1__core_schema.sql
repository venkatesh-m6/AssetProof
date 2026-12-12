-- AssetProof core schema (SRS section 9)
-- All primary keys are UUIDs. Composite foreign keys that include organisation_id
-- prevent cross-organisation relationships at the database level (SRS 6.9, 9.3).

CREATE TABLE organisations (
    id              UUID PRIMARY KEY,
    name            VARCHAR(150) NOT NULL,
    country         VARCHAR(100) NOT NULL,
    timezone        VARCHAR(80)  NOT NULL,
    status          VARCHAR(20)  NOT NULL DEFAULT 'ACTIVE'
                    CHECK (status IN ('ACTIVE', 'DEACTIVATED')),
    created_at      TIMESTAMPTZ  NOT NULL DEFAULT now(),
    updated_at      TIMESTAMPTZ  NOT NULL DEFAULT now()
);

CREATE TABLE locations (
    id              UUID PRIMARY KEY,
    organisation_id UUID         NOT NULL REFERENCES organisations (id),
    name            VARCHAR(150) NOT NULL,
    address         TEXT,
    city            VARCHAR(100),
    region          VARCHAR(100),
    country         VARCHAR(100) NOT NULL,
    timezone        VARCHAR(80),
    status          VARCHAR(20)  NOT NULL DEFAULT 'ACTIVE'
                    CHECK (status IN ('ACTIVE', 'DEACTIVATED')),
    created_at      TIMESTAMPTZ  NOT NULL DEFAULT now(),
    updated_at      TIMESTAMPTZ  NOT NULL DEFAULT now(),
    CONSTRAINT uq_locations_org_id UNIQUE (organisation_id, id),
    CONSTRAINT uq_locations_org_name UNIQUE (organisation_id, name)
);

CREATE TABLE users (
    id                    UUID PRIMARY KEY,
    organisation_id       UUID         NOT NULL REFERENCES organisations (id),
    full_name             VARCHAR(150) NOT NULL,
    email                 VARCHAR(255) NOT NULL,
    password_hash         VARCHAR(255),
    role                  VARCHAR(30)  NOT NULL
                          CHECK (role IN ('ADMIN', 'MANAGER', 'TECHNICIAN', 'VIEWER')),
    status                VARCHAR(20)  NOT NULL
                          CHECK (status IN ('ACTIVE', 'INVITED', 'DEACTIVATED')),
    must_change_password  BOOLEAN      NOT NULL DEFAULT FALSE,
    token_version         INTEGER      NOT NULL DEFAULT 0,
    mcp_token_version     INTEGER      NOT NULL DEFAULT 0,
    last_login_at         TIMESTAMPTZ,
    created_at            TIMESTAMPTZ  NOT NULL DEFAULT now(),
    updated_at            TIMESTAMPTZ  NOT NULL DEFAULT now(),
    CONSTRAINT uq_users_org_id UNIQUE (organisation_id, id)
);
-- Account model: an email address identifies exactly one login across the platform.
CREATE UNIQUE INDEX uq_users_email_lower ON users (lower(email));

CREATE TABLE user_locations (
    user_id         UUID        NOT NULL,
    location_id     UUID        NOT NULL,
    organisation_id UUID        NOT NULL,
    assigned_at     TIMESTAMPTZ NOT NULL DEFAULT now(),
    PRIMARY KEY (user_id, location_id),
    FOREIGN KEY (organisation_id, user_id) REFERENCES users (organisation_id, id),
    FOREIGN KEY (organisation_id, location_id) REFERENCES locations (organisation_id, id)
);

CREATE TABLE assets (
    id                 UUID PRIMARY KEY,
    organisation_id    UUID         NOT NULL REFERENCES organisations (id),
    location_id        UUID         NOT NULL,
    asset_code         VARCHAR(80)  NOT NULL,
    name               VARCHAR(150) NOT NULL,
    category           VARCHAR(100) NOT NULL,
    manufacturer       VARCHAR(150),
    model              VARCHAR(150),
    serial_number      VARCHAR(150),
    installation_date  DATE,
    purchase_date      DATE,
    warranty_end_date  DATE,
    supplier           VARCHAR(150),
    description        TEXT,
    status             VARCHAR(20)  NOT NULL DEFAULT 'ACTIVE'
                       CHECK (status IN ('ACTIVE', 'DEACTIVATED', 'RETIRED')),
    created_at         TIMESTAMPTZ  NOT NULL DEFAULT now(),
    updated_at         TIMESTAMPTZ  NOT NULL DEFAULT now(),
    CONSTRAINT uq_assets_org_code UNIQUE (organisation_id, asset_code),
    CONSTRAINT uq_assets_org_id UNIQUE (organisation_id, id),
    FOREIGN KEY (organisation_id, location_id) REFERENCES locations (organisation_id, id)
);

CREATE TABLE maintenance_schedules (
    id               UUID PRIMARY KEY,
    organisation_id  UUID         NOT NULL,
    asset_id         UUID         NOT NULL,
    name             VARCHAR(150) NOT NULL,
    description      TEXT,
    work_type        VARCHAR(40)  NOT NULL DEFAULT 'PREVENTIVE_MAINTENANCE'
                     CHECK (work_type IN ('PREVENTIVE_MAINTENANCE', 'INSPECTION')),
    priority         VARCHAR(20)  NOT NULL DEFAULT 'MEDIUM'
                     CHECK (priority IN ('LOW', 'MEDIUM', 'HIGH', 'CRITICAL')),
    frequency_type   VARCHAR(20)  NOT NULL
                     CHECK (frequency_type IN ('DAILY', 'WEEKLY', 'MONTHLY', 'CUSTOM_DAYS')),
    interval_value   INTEGER      NOT NULL DEFAULT 1 CHECK (interval_value BETWEEN 1 AND 3650),
    start_date       DATE         NOT NULL,
    next_due_date    DATE         NOT NULL,
    timezone         VARCHAR(80)  NOT NULL,
    checklist_template JSONB      NOT NULL DEFAULT '[]'::jsonb,
    default_assignee UUID,
    status           VARCHAR(20)  NOT NULL DEFAULT 'ACTIVE'
                     CHECK (status IN ('ACTIVE', 'PAUSED')),
    pause_reason     VARCHAR(40),
    created_by       UUID         NOT NULL,
    created_at       TIMESTAMPTZ  NOT NULL DEFAULT now(),
    updated_at       TIMESTAMPTZ  NOT NULL DEFAULT now(),
    CONSTRAINT uq_schedules_org_id UNIQUE (organisation_id, id),
    FOREIGN KEY (organisation_id, asset_id) REFERENCES assets (organisation_id, id),
    FOREIGN KEY (organisation_id, created_by) REFERENCES users (organisation_id, id),
    FOREIGN KEY (organisation_id, default_assignee) REFERENCES users (organisation_id, id)
);

CREATE SEQUENCE work_order_number_seq START 1000;

CREATE TABLE work_orders (
    id                         UUID PRIMARY KEY,
    organisation_id            UUID         NOT NULL,
    work_order_number          BIGINT       NOT NULL DEFAULT nextval('work_order_number_seq'),
    location_id                UUID         NOT NULL,
    asset_id                   UUID         NOT NULL,
    schedule_id                UUID,
    scheduled_occurrence_date  DATE,
    origin_work_order_id       UUID,
    source                     VARCHAR(20)  NOT NULL
                               CHECK (source IN ('MANUAL', 'SCHEDULED')),
    work_type                  VARCHAR(40)  NOT NULL
                               CHECK (work_type IN ('PREVENTIVE_MAINTENANCE', 'INSPECTION', 'REPAIR', 'CORRECTIVE_MAINTENANCE')),
    title                      VARCHAR(200) NOT NULL,
    description                TEXT,
    priority                   VARCHAR(20)  NOT NULL
                               CHECK (priority IN ('LOW', 'MEDIUM', 'HIGH', 'CRITICAL')),
    due_date                   DATE         NOT NULL,
    assigned_to                UUID,
    status                     VARCHAR(20)  NOT NULL
                               CHECK (status IN ('OPEN', 'ASSIGNED', 'IN_PROGRESS', 'ON_HOLD', 'SUBMITTED', 'COMPLETED', 'CANCELLED')),
    inspection_outcome         VARCHAR(20)
                               CHECK (inspection_outcome IN ('PASSED', 'FAILED')),
    completion_notes           TEXT,
    created_by                 UUID,
    submitted_by               UUID,
    submitted_at               TIMESTAMPTZ,
    completed_at               TIMESTAMPTZ,
    cancelled_at               TIMESTAMPTZ,
    reopen_count               INTEGER      NOT NULL DEFAULT 0,
    created_at                 TIMESTAMPTZ  NOT NULL DEFAULT now(),
    updated_at                 TIMESTAMPTZ  NOT NULL DEFAULT now(),
    CONSTRAINT uq_work_orders_number UNIQUE (work_order_number),
    CONSTRAINT uq_work_orders_org_id UNIQUE (organisation_id, id),
    -- Key protection against duplicate scheduled work (BR-010, SRS 9.1)
    CONSTRAINT uq_work_orders_schedule_occurrence UNIQUE (schedule_id, scheduled_occurrence_date),
    CONSTRAINT ck_work_orders_scheduled_fields CHECK (
        (source = 'SCHEDULED' AND schedule_id IS NOT NULL AND scheduled_occurrence_date IS NOT NULL)
        OR (source = 'MANUAL' AND scheduled_occurrence_date IS NULL)
    ),
    FOREIGN KEY (organisation_id, asset_id) REFERENCES assets (organisation_id, id),
    FOREIGN KEY (organisation_id, location_id) REFERENCES locations (organisation_id, id),
    FOREIGN KEY (organisation_id, schedule_id) REFERENCES maintenance_schedules (organisation_id, id),
    FOREIGN KEY (organisation_id, origin_work_order_id) REFERENCES work_orders (organisation_id, id),
    FOREIGN KEY (organisation_id, assigned_to) REFERENCES users (organisation_id, id),
    FOREIGN KEY (organisation_id, created_by) REFERENCES users (organisation_id, id),
    FOREIGN KEY (organisation_id, submitted_by) REFERENCES users (organisation_id, id)
);

CREATE TABLE work_order_notes (
    id              UUID PRIMARY KEY,
    organisation_id UUID        NOT NULL,
    work_order_id   UUID        NOT NULL,
    author_id       UUID        NOT NULL,
    note            TEXT        NOT NULL,
    created_at      TIMESTAMPTZ NOT NULL DEFAULT now(),
    FOREIGN KEY (organisation_id, work_order_id) REFERENCES work_orders (organisation_id, id),
    FOREIGN KEY (organisation_id, author_id) REFERENCES users (organisation_id, id)
);

CREATE TABLE work_order_submissions (
    id              UUID PRIMARY KEY,
    organisation_id UUID        NOT NULL,
    work_order_id   UUID        NOT NULL,
    submitted_by    UUID        NOT NULL,
    completion_notes TEXT       NOT NULL,
    inspection_outcome VARCHAR(20),
    submitted_at    TIMESTAMPTZ NOT NULL DEFAULT now(),
    FOREIGN KEY (organisation_id, work_order_id) REFERENCES work_orders (organisation_id, id),
    FOREIGN KEY (organisation_id, submitted_by) REFERENCES users (organisation_id, id)
);

CREATE TABLE inspection_checklist_items (
    id              UUID PRIMARY KEY,
    organisation_id UUID         NOT NULL,
    work_order_id   UUID         NOT NULL,
    description     VARCHAR(250) NOT NULL,
    is_required     BOOLEAN      NOT NULL DEFAULT TRUE,
    sort_order      INTEGER      NOT NULL DEFAULT 0,
    CONSTRAINT uq_checklist_org_id UNIQUE (organisation_id, id),
    FOREIGN KEY (organisation_id, work_order_id) REFERENCES work_orders (organisation_id, id)
);

CREATE TABLE inspection_results (
    id                UUID PRIMARY KEY,
    organisation_id   UUID        NOT NULL,
    checklist_item_id UUID        NOT NULL,
    result            VARCHAR(20) NOT NULL CHECK (result IN ('PASS', 'FAIL', 'NOT_APPLICABLE')),
    notes             TEXT,
    recorded_by       UUID        NOT NULL,
    recorded_at       TIMESTAMPTZ NOT NULL DEFAULT now(),
    CONSTRAINT uq_inspection_results_item UNIQUE (checklist_item_id),
    FOREIGN KEY (organisation_id, checklist_item_id) REFERENCES inspection_checklist_items (organisation_id, id),
    FOREIGN KEY (organisation_id, recorded_by) REFERENCES users (organisation_id, id)
);

CREATE TABLE work_order_reviews (
    id              UUID PRIMARY KEY,
    organisation_id UUID        NOT NULL,
    work_order_id   UUID        NOT NULL,
    reviewer_id     UUID        NOT NULL,
    decision        VARCHAR(20) NOT NULL CHECK (decision IN ('APPROVED', 'RETURNED', 'REOPENED')),
    comments        TEXT,
    reviewed_at     TIMESTAMPTZ NOT NULL DEFAULT now(),
    CONSTRAINT ck_reviews_comment_required CHECK (
        decision = 'APPROVED' OR (comments IS NOT NULL AND length(trim(comments)) > 0)
    ),
    FOREIGN KEY (organisation_id, work_order_id) REFERENCES work_orders (organisation_id, id),
    FOREIGN KEY (organisation_id, reviewer_id) REFERENCES users (organisation_id, id)
);

CREATE TABLE audit_logs (
    id              UUID PRIMARY KEY,
    organisation_id UUID         NOT NULL REFERENCES organisations (id),
    actor_user_id   UUID,
    action          VARCHAR(100) NOT NULL,
    entity_type     VARCHAR(50)  NOT NULL,
    entity_id       UUID         NOT NULL,
    asset_id        UUID,
    channel         VARCHAR(20)  NOT NULL DEFAULT 'WEB'
                    CHECK (channel IN ('WEB', 'MCP', 'SYSTEM')),
    change_summary  JSONB        NOT NULL DEFAULT '{}'::jsonb,
    created_at      TIMESTAMPTZ  NOT NULL DEFAULT now()
);

-- Audit records are append-only (FR-018): block UPDATE and DELETE at the database level.
CREATE FUNCTION audit_logs_immutable() RETURNS trigger AS $$
BEGIN
    RAISE EXCEPTION 'audit_logs is append-only';
END;
$$ LANGUAGE plpgsql;

CREATE TRIGGER trg_audit_logs_immutable
    BEFORE UPDATE OR DELETE ON audit_logs
    FOR EACH ROW EXECUTE FUNCTION audit_logs_immutable();

-- Indexes (SRS 9.4)
CREATE INDEX idx_locations_org ON locations (organisation_id);
CREATE INDEX idx_users_org ON users (organisation_id);
CREATE INDEX idx_user_locations_location ON user_locations (location_id);
CREATE INDEX idx_assets_org ON assets (organisation_id);
CREATE INDEX idx_assets_location ON assets (location_id);
CREATE INDEX idx_assets_org_status ON assets (organisation_id, status);
CREATE INDEX idx_schedules_org ON maintenance_schedules (organisation_id);
CREATE INDEX idx_schedules_asset ON maintenance_schedules (asset_id);
CREATE INDEX idx_schedules_due ON maintenance_schedules (status, next_due_date);
CREATE INDEX idx_work_orders_org ON work_orders (organisation_id);
CREATE INDEX idx_work_orders_location ON work_orders (location_id);
CREATE INDEX idx_work_orders_asset ON work_orders (asset_id);
CREATE INDEX idx_work_orders_assignee_status ON work_orders (assigned_to, status);
CREATE INDEX idx_work_orders_due_status ON work_orders (due_date, status);
CREATE INDEX idx_work_orders_schedule ON work_orders (schedule_id);
CREATE INDEX idx_work_order_notes_wo ON work_order_notes (work_order_id);
CREATE INDEX idx_submissions_wo ON work_order_submissions (work_order_id);
CREATE INDEX idx_checklist_wo ON inspection_checklist_items (work_order_id);
CREATE INDEX idx_reviews_wo ON work_order_reviews (work_order_id);
CREATE INDEX idx_audit_org_created ON audit_logs (organisation_id, created_at DESC);
CREATE INDEX idx_audit_asset ON audit_logs (asset_id, created_at DESC);
CREATE INDEX idx_audit_entity ON audit_logs (entity_type, entity_id);
