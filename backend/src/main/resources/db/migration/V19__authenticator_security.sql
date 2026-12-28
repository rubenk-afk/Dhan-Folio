ALTER TABLE auth_sessions ADD COLUMN recent_auth_until BIGINT NOT NULL DEFAULT 0;

CREATE TABLE user_authenticators (
  user_id BIGINT PRIMARY KEY,
  secret_cipher VARBINARY(256),
  pending_cipher VARBINARY(256),
  enabled BOOLEAN NOT NULL DEFAULT FALSE,
  last_counter BIGINT NOT NULL DEFAULT -1,
  failed_attempts INT NOT NULL DEFAULT 0,
  blocked_until BIGINT NOT NULL DEFAULT 0,
  CONSTRAINT fk_authenticator_user FOREIGN KEY(user_id) REFERENCES users(id) ON DELETE CASCADE
);

CREATE TABLE authenticator_recovery_codes (
  user_id BIGINT NOT NULL,
  code_hash BINARY(32) NOT NULL,
  used_at DATETIME(6),
  PRIMARY KEY(user_id,code_hash),
  CONSTRAINT fk_recovery_user FOREIGN KEY(user_id) REFERENCES users(id) ON DELETE CASCADE
);

CREATE TABLE security_events (
  id BIGINT NOT NULL AUTO_INCREMENT PRIMARY KEY,
  user_id BIGINT NOT NULL,
  session_id CHAR(36),
  kind VARCHAR(40) NOT NULL,
  created_at DATETIME(6) NOT NULL,
  CONSTRAINT fk_security_event_user FOREIGN KEY(user_id) REFERENCES users(id) ON DELETE CASCADE,
  INDEX idx_security_event_user(user_id,id)
);
