ALTER TABLE users ADD COLUMN totp_secret_encrypted VARCHAR(255);
ALTER TABLE users ADD COLUMN totp_enabled BOOLEAN NOT NULL DEFAULT FALSE;
ALTER TABLE users ADD COLUMN totp_last_step BIGINT;

CREATE TABLE totp_recovery_codes (
    id BIGSERIAL PRIMARY KEY,
    user_id BIGINT NOT NULL REFERENCES users(id) ON DELETE CASCADE,
    code_hash VARCHAR(100) NOT NULL,
    used_at TIMESTAMP,
    created_at TIMESTAMP NOT NULL
);

CREATE INDEX idx_totp_recovery_user ON totp_recovery_codes(user_id);

CREATE TABLE audit_events (
    id BIGSERIAL PRIMARY KEY,
    occurred_at TIMESTAMP NOT NULL,
    event VARCHAR(80) NOT NULL,
    actor_user_id BIGINT,
    ip VARCHAR(45),
    details VARCHAR(500) NOT NULL
);

CREATE INDEX idx_audit_occurred_at ON audit_events(occurred_at);
CREATE INDEX idx_audit_event ON audit_events(event);
