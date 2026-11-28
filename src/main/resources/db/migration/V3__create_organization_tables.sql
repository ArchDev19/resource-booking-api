-- An organization is a tenant: resources and bookings belong to exactly one. Its booking policy
-- is stored inline because it is a 1:1 value object, always read together with the organization.
CREATE TABLE organization
(
    id                          uuid PRIMARY KEY,
    name                        varchar(100) NOT NULL,
    slug                        varchar(50)  NOT NULL,
    max_booking_minutes         integer      NOT NULL,
    min_notice_minutes          integer      NOT NULL,
    max_advance_days            integer      NOT NULL,
    cancellation_notice_minutes integer      NOT NULL,
    created_at                  timestamptz  NOT NULL,
    version                     bigint       NOT NULL,
    CONSTRAINT uk_organization_slug UNIQUE (slug),
    CONSTRAINT ck_organization_slug_format CHECK (slug ~ '^[a-z0-9][a-z0-9-]{1,48}[a-z0-9]$'),
    -- Same bounds as BookingPolicy; the database rejects values that bypass the application.
    CONSTRAINT ck_organization_max_booking CHECK (max_booking_minutes BETWEEN 15 AND 10080),
    CONSTRAINT ck_organization_min_notice CHECK (min_notice_minutes BETWEEN 0 AND 10080),
    CONSTRAINT ck_organization_max_advance CHECK (max_advance_days BETWEEN 1 AND 730),
    CONSTRAINT ck_organization_cancellation_notice CHECK (cancellation_notice_minutes BETWEEN 0 AND 10080)
);

-- A user's role inside one organization. The unique constraint makes "already a member" a
-- database guarantee and also serves lookups by organization (its leading column).
CREATE TABLE membership
(
    id              uuid PRIMARY KEY,
    organization_id uuid        NOT NULL REFERENCES organization (id) ON DELETE CASCADE,
    user_id         uuid        NOT NULL REFERENCES user_account (id) ON DELETE CASCADE,
    role            varchar(20) NOT NULL,
    created_at      timestamptz NOT NULL,
    version         bigint      NOT NULL,
    CONSTRAINT uk_membership_organization_user UNIQUE (organization_id, user_id),
    CONSTRAINT ck_membership_role CHECK (role IN ('ADMIN', 'MANAGER', 'MEMBER'))
);

-- "Which organizations do I belong to?" is asked on every listing.
CREATE INDEX ix_membership_user_id ON membership (user_id);
