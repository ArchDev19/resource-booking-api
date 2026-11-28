-- Lets a booking reference (resource_id, organization_id) as a pair, so the database itself
-- guarantees that a booking and its resource belong to the same tenant.
ALTER TABLE bookable_resource
    ADD CONSTRAINT uk_bookable_resource_id_organization UNIQUE (id, organization_id);

CREATE TABLE booking
(
    id              uuid PRIMARY KEY,
    organization_id uuid        NOT NULL REFERENCES organization (id) ON DELETE CASCADE,
    resource_id     uuid        NOT NULL,
    booked_by       uuid        NOT NULL REFERENCES user_account (id),
    starts_at       timestamptz NOT NULL,
    ends_at         timestamptz NOT NULL,
    status          varchar(20) NOT NULL,
    purpose         varchar(200),
    decided_by      uuid REFERENCES user_account (id),
    decided_at      timestamptz,
    decision_note   varchar(500),
    cancelled_by    uuid REFERENCES user_account (id),
    cancelled_at    timestamptz,
    created_at      timestamptz NOT NULL,
    updated_at      timestamptz NOT NULL,
    version         bigint      NOT NULL,
    CONSTRAINT fk_booking_resource_same_organization
        FOREIGN KEY (resource_id, organization_id)
            REFERENCES bookable_resource (id, organization_id) ON DELETE CASCADE,
    CONSTRAINT ck_booking_period CHECK (ends_at > starts_at),
    CONSTRAINT ck_booking_status CHECK (status IN ('PENDING', 'CONFIRMED', 'REJECTED', 'CANCELLED')),
    -- THE core rule (ADR-0002, ADR-0006): two bookings that hold a resource can never overlap.
    -- Half-open ranges '[)', so 10:00-11:00 and 11:00-12:00 are adjacent, not overlapping.
    -- Enforced atomically by PostgreSQL, also for concurrent transactions; no application lock.
    CONSTRAINT ex_booking_no_overlap EXCLUDE USING gist (
        resource_id WITH =,
        tstzrange(starts_at, ends_at, '[)') WITH &&
        ) WHERE (status IN ('PENDING', 'CONFIRMED'))
);

-- "My bookings" and "bookings in the organization", both ordered by start time.
CREATE INDEX ix_booking_booked_by_starts_at ON booking (booked_by, starts_at);
CREATE INDEX ix_booking_organization_starts_at ON booking (organization_id, starts_at);
