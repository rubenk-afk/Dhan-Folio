CREATE TABLE backup_restore_grants (
    id BIGINT NOT NULL AUTO_INCREMENT PRIMARY KEY,
    user_id BIGINT NOT NULL,
    session_id CHAR(36) NOT NULL,
    token_hash CHAR(64) NOT NULL,
    backup_hash CHAR(64) NOT NULL,
    expires_at DATETIME(6) NOT NULL,
    consumed_at DATETIME(6) NULL,
    CONSTRAINT fk_restore_grant_user FOREIGN KEY (user_id) REFERENCES users(id),
    CONSTRAINT uk_restore_grant_token UNIQUE (token_hash),
    INDEX idx_restore_grant_user (user_id,expires_at)
);
