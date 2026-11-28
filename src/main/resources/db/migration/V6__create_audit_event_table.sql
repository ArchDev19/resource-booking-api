-- Append-only audit trail of every state change in an organization (ADR-0007).
CREATE TABLE audit_event
(
    id              uuid PRIMARY KEY,
    -- No ON DELETE CASCADE: deleting an organization must not silently erase its history.
    organization_id uuid         NOT NULL REFERENCES organization (id),
    actor_id        uuid         NOT NULL,
    action          varchar(50)  NOT NULL,
    entity_type     varchar(30)  NOT NULL,
    entity_id       uuid         NOT NULL,
    occurred_at     timestamptz  NOT NULL,
    request_id      varchar(64),
    details         jsonb        NOT NULL DEFAULT '{}'::jsonb,
    CONSTRAINT ck_audit_event_action_format CHECK (action ~ '^[a-z]+(-[a-z]+)*\.[a-z]+(-[a-z]+)*$')
);

-- Newest first within an organization (the default listing).
CREATE INDEX ix_audit_event_organization_occurred_at ON audit_event (organization_id, occurred_at DESC, id DESC);
-- History of one entity, e.g. everything that happened to a booking.
CREATE INDEX ix_audit_event_entity ON audit_event (organization_id, entity_type, entity_id, occurred_at DESC);

-- Append-only, enforced by the database: rows can be inserted and read, never changed or removed,
-- not even by application code with a bug. (A superuser can still disable the trigger; protecting
-- against the DBA needs shipping events to external WORM storage.)
CREATE FUNCTION reject_audit_event_change() RETURNS trigger
    LANGUAGE plpgsql AS
$$
BEGIN
    RAISE EXCEPTION 'audit_event is append-only (% is not allowed)', TG_OP
        USING ERRCODE = 'insufficient_privilege';
END;
$$;

CREATE TRIGGER trg_audit_event_append_only
    BEFORE UPDATE OR DELETE ON audit_event
    FOR EACH ROW EXECUTE FUNCTION reject_audit_event_change();

CREATE TRIGGER trg_audit_event_no_truncate
    BEFORE TRUNCATE ON audit_event
    FOR EACH STATEMENT EXECUTE FUNCTION reject_audit_event_change();
