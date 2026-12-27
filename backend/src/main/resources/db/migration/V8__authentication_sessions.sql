CREATE TABLE auth_sessions (
    id CHAR(36) PRIMARY KEY,
    user_id BIGINT NOT NULL,
    issued_at BIGINT NOT NULL,
    expires_at BIGINT NOT NULL,
    CONSTRAINT fk_auth_session_user FOREIGN KEY (user_id) REFERENCES users (id) ON DELETE CASCADE,
    INDEX idx_auth_session_user_expiry (user_id, expires_at),
    INDEX idx_auth_session_expiry (expires_at)
);
