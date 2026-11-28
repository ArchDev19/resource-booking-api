-- Trigram index support for case-insensitive "name contains" search (see ix_bookable_resource_name_trgm).
CREATE EXTENSION IF NOT EXISTS pg_trgm;

-- Something that can be booked: a room, a piece of equipment, a vehicle. Resources are archived
-- (soft-deleted) rather than deleted, because past and future bookings keep referring to them.
CREATE TABLE bookable_resource
(
    id                uuid PRIMARY KEY,
    organization_id   uuid         NOT NULL REFERENCES organization (id) ON DELETE CASCADE,
    name              varchar(100) NOT NULL,
    type              varchar(20)  NOT NULL,
    description       varchar(500),
    location          varchar(200),
    capacity          integer,
    requires_approval boolean      NOT NULL,
    archived_at       timestamptz,
    created_at        timestamptz  NOT NULL,
    updated_at        timestamptz  NOT NULL,
    version           bigint       NOT NULL,
    CONSTRAINT ck_bookable_resource_type CHECK (type IN ('ROOM', 'EQUIPMENT', 'VEHICLE', 'OTHER')),
    CONSTRAINT ck_bookable_resource_capacity CHECK (capacity IS NULL OR capacity BETWEEN 1 AND 10000),
    CONSTRAINT ck_bookable_resource_name_not_blank CHECK (btrim(name) <> '')
);

-- Names are unique per organization, case-insensitively, among active resources only: an archived
-- "Room A" does not block creating a new "Room A". The index also serves the default listing
-- (active resources of one organization).
CREATE UNIQUE INDEX uk_bookable_resource_active_name
    ON bookable_resource (organization_id, lower(name))
    WHERE archived_at IS NULL;

-- Listing filtered by type within an organization.
CREATE INDEX ix_bookable_resource_organization_type ON bookable_resource (organization_id, type);

-- "lower(name) LIKE '%term%'" cannot use a B-tree index; a trigram GIN index can.
CREATE INDEX ix_bookable_resource_name_trgm
    ON bookable_resource USING gin (lower(name) gin_trgm_ops);
