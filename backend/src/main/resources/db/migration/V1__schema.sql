-- Core schema for the dispatch board.
-- Every tenant-owned table carries agency_id; the application always filters by it.

CREATE EXTENSION IF NOT EXISTS pg_trgm;

CREATE TABLE agencies (
    id            BIGSERIAL PRIMARY KEY,
    name          VARCHAR(100) NOT NULL UNIQUE,
    -- Per-agency counter behind incident numbers (INC-<year>-<seq>).
    -- Incremented with UPDATE ... RETURNING, which serialises concurrent creates per agency.
    incident_seq  BIGINT       NOT NULL DEFAULT 0 CHECK (incident_seq >= 0)
);

CREATE TABLE units (
    id          BIGSERIAL PRIMARY KEY,
    agency_id   BIGINT      NOT NULL REFERENCES agencies (id),
    call_sign   VARCHAR(20) NOT NULL,
    status      VARCHAR(20) NOT NULL DEFAULT 'AVAILABLE'
                CHECK (status IN ('AVAILABLE', 'EN_ROUTE', 'ON_SCENE', 'OUT_OF_SERVICE')),
    updated_at  TIMESTAMPTZ NOT NULL DEFAULT now(),
    version     BIGINT      NOT NULL DEFAULT 0,
    CONSTRAINT uq_units_agency_call_sign UNIQUE (agency_id, call_sign)
);

CREATE TABLE users (
    id             BIGSERIAL PRIMARY KEY,
    agency_id      BIGINT       NOT NULL REFERENCES agencies (id),
    username       VARCHAR(50)  NOT NULL UNIQUE,
    display_name   VARCHAR(100) NOT NULL,
    password_hash  VARCHAR(100) NOT NULL,
    role           VARCHAR(20)  NOT NULL CHECK (role IN ('DISPATCHER', 'OFFICER', 'ADMIN')),
    unit_id        BIGINT       REFERENCES units (id),
    created_at     TIMESTAMPTZ  NOT NULL DEFAULT now()
);
CREATE INDEX ix_users_unit ON users (unit_id) WHERE unit_id IS NOT NULL;

CREATE TABLE incidents (
    id           BIGSERIAL PRIMARY KEY,
    agency_id    BIGINT        NOT NULL REFERENCES agencies (id),
    number       VARCHAR(30)   NOT NULL,
    type         VARCHAR(20)   NOT NULL
                 CHECK (type IN ('MEDICAL', 'FIRE', 'TRAFFIC', 'THEFT', 'ASSAULT', 'BURGLARY', 'DISTURBANCE', 'OTHER')),
    priority     VARCHAR(2)    NOT NULL CHECK (priority IN ('P1', 'P2', 'P3', 'P4')),
    status       VARCHAR(20)   NOT NULL CHECK (status IN ('NEW', 'DISPATCHED', 'ON_SCENE', 'CLOSED')),
    address      VARCHAR(200)  NOT NULL CHECK (char_length(address) >= 3),
    description  VARCHAR(2000) NOT NULL DEFAULT '',
    created_at   TIMESTAMPTZ   NOT NULL,
    updated_at   TIMESTAMPTZ   NOT NULL,
    created_by   BIGINT        NOT NULL REFERENCES users (id),
    version      BIGINT        NOT NULL DEFAULT 0,
    CONSTRAINT uq_incidents_agency_number UNIQUE (agency_id, number)
);

-- Default list order: newest first, keyset on (created_at, id).
CREATE INDEX ix_incidents_agency_created ON incidents (agency_id, created_at DESC, id DESC);
-- Board filters: an equality on status (and optionally priority) still yields rows in list order.
CREATE INDEX ix_incidents_agency_status_created
    ON incidents (agency_id, status, created_at DESC, id DESC);
CREATE INDEX ix_incidents_agency_status_priority_created
    ON incidents (agency_id, status, priority, created_at DESC, id DESC);
CREATE INDEX ix_incidents_agency_priority_created
    ON incidents (agency_id, priority, created_at DESC, id DESC);
-- Case-insensitive "contains" search (q) on address and description.
CREATE INDEX ix_incidents_address_trgm ON incidents USING gin (lower(address) gin_trgm_ops);
CREATE INDEX ix_incidents_description_trgm ON incidents USING gin (lower(description) gin_trgm_ops);

CREATE TABLE incident_assignments (
    id           BIGSERIAL PRIMARY KEY,
    agency_id    BIGINT      NOT NULL REFERENCES agencies (id),
    incident_id  BIGINT      NOT NULL REFERENCES incidents (id),
    unit_id      BIGINT      NOT NULL REFERENCES units (id),
    assigned_at  TIMESTAMPTZ NOT NULL,
    assigned_by  BIGINT      NOT NULL REFERENCES users (id),
    released_at  TIMESTAMPTZ,
    CONSTRAINT ck_assignment_release_after_assign CHECK (released_at IS NULL OR released_at >= assigned_at)
);
-- A unit can be actively assigned to at most one incident: the database enforces it even if
-- application checks race.
CREATE UNIQUE INDEX uq_assignment_active_unit ON incident_assignments (unit_id) WHERE released_at IS NULL;
CREATE INDEX ix_assignment_active_incident ON incident_assignments (incident_id) WHERE released_at IS NULL;

CREATE TABLE audit_entries (
    id           BIGSERIAL PRIMARY KEY,
    agency_id    BIGINT       NOT NULL REFERENCES agencies (id),
    at           TIMESTAMPTZ  NOT NULL,
    actor        VARCHAR(50)  NOT NULL,
    action       VARCHAR(30)  NOT NULL
                 CHECK (action IN ('INCIDENT_CREATED', 'INCIDENT_UPDATED', 'STATUS_CHANGED',
                                   'UNIT_ASSIGNED', 'UNIT_UNASSIGNED', 'UNIT_STATUS_CHANGED')),
    entity_type  VARCHAR(20)  NOT NULL CHECK (entity_type IN ('INCIDENT', 'UNIT')),
    entity_id    BIGINT       NOT NULL,
    details      VARCHAR(1000) NOT NULL DEFAULT ''
);
CREATE INDEX ix_audit_agency_at ON audit_entries (agency_id, at DESC, id DESC);
CREATE INDEX ix_audit_entity ON audit_entries (agency_id, entity_type, entity_id, id);

-- The audit log is append-only. The application has no update/delete path, and the database
-- refuses one too, so a bug or a manual query cannot rewrite history.
CREATE FUNCTION audit_entries_reject_change() RETURNS trigger AS $$
BEGIN
    RAISE EXCEPTION 'audit_entries is append-only (% rejected)', TG_OP;
END;
$$ LANGUAGE plpgsql;

CREATE TRIGGER trg_audit_entries_append_only
    BEFORE UPDATE OR DELETE ON audit_entries
    FOR EACH ROW EXECUTE FUNCTION audit_entries_reject_change();

CREATE TABLE notifications (
    id                 BIGSERIAL PRIMARY KEY,
    agency_id          BIGINT       NOT NULL REFERENCES agencies (id),
    -- NULL: for everyone in the agency; otherwise for one user (e.g. the officer of an assigned unit).
    recipient_user_id  BIGINT       REFERENCES users (id),
    priority           VARCHAR(2)   NOT NULL CHECK (priority IN ('P1', 'P2', 'P3', 'P4')),
    message            VARCHAR(500) NOT NULL,
    incident_id        BIGINT       REFERENCES incidents (id),
    created_at         TIMESTAMPTZ  NOT NULL
);
CREATE INDEX ix_notifications_agency_created ON notifications (agency_id, created_at DESC, id DESC);

-- Read state is per user, so one dispatcher reading an agency-wide notification
-- does not mark it read for everybody else.
CREATE TABLE notification_reads (
    notification_id  BIGINT      NOT NULL REFERENCES notifications (id),
    user_id          BIGINT      NOT NULL REFERENCES users (id),
    read_at          TIMESTAMPTZ NOT NULL,
    PRIMARY KEY (notification_id, user_id)
);
