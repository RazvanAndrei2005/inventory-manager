-- Durable store for revoked JWT access tokens so logout invalidation survives restarts and replicas

CREATE TABLE revoked_access_tokens (
    token_key VARCHAR(128) PRIMARY KEY,
    expires_at TIMESTAMPTZ NOT NULL
);

CREATE INDEX idx_revoked_access_tokens_expires_at ON revoked_access_tokens(expires_at);
