-- Serves the scheduled purge of expired refresh tokens (RefreshTokenCleanupJob).
CREATE INDEX ix_refresh_token_expires_at ON refresh_token (expires_at);
