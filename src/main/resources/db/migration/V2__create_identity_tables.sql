CREATE TABLE user_account
(
    id            uuid PRIMARY KEY,
    email         varchar(254) NOT NULL,
    password_hash varchar(100) NOT NULL,
    display_name  varchar(100) NOT NULL,
    created_at    timestamptz  NOT NULL,
    version       bigint       NOT NULL,
    CONSTRAINT uk_user_account_email UNIQUE (email),
    -- The application normalizes emails; the database refuses anything that bypasses it,
    -- so "Ana@x.com" and "ana@x.com" can never become two accounts.
    CONSTRAINT ck_user_account_email_lowercase CHECK (email = lower(email))
);

-- Opaque refresh tokens. Only a SHA-256 hash is stored: a database leak does not leak usable
-- tokens. Tokens issued from the same login share a family_id, so reuse of an already-rotated
-- token can revoke the whole family (see ADR-0003).
CREATE TABLE refresh_token
(
    id         uuid PRIMARY KEY,
    user_id    uuid        NOT NULL REFERENCES user_account (id) ON DELETE CASCADE,
    family_id  uuid        NOT NULL,
    token_hash varchar(64) NOT NULL,
    created_at timestamptz NOT NULL,
    expires_at timestamptz NOT NULL,
    revoked_at timestamptz,
    CONSTRAINT uk_refresh_token_hash UNIQUE (token_hash),
    CONSTRAINT ck_refresh_token_expiry CHECK (expires_at > created_at)
);

CREATE INDEX ix_refresh_token_family_id ON refresh_token (family_id);
CREATE INDEX ix_refresh_token_user_id ON refresh_token (user_id);
