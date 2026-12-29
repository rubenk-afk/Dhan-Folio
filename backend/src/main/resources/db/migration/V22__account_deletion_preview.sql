CREATE TABLE account_deletion_grants (
    id BIGINT NOT NULL AUTO_INCREMENT PRIMARY KEY,
    user_id BIGINT NOT NULL,
    session_id CHAR(36) NOT NULL,
    token_hash CHAR(64) NOT NULL,
    snapshot_hash CHAR(64) NOT NULL,
    expires_at DATETIME(6) NOT NULL,
    CONSTRAINT fk_account_deletion_user FOREIGN KEY (user_id) REFERENCES users(id) ON DELETE CASCADE,
    CONSTRAINT uk_account_deletion_token UNIQUE (token_hash),
    INDEX idx_account_deletion_user (user_id,expires_at)
);
