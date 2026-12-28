CREATE TABLE login_mfa_challenges (
  token_hash BINARY(32) PRIMARY KEY,
  user_id BIGINT NOT NULL,
  client VARCHAR(10) NOT NULL,
  expires_at BIGINT NOT NULL,
  CONSTRAINT fk_login_mfa_user FOREIGN KEY(user_id) REFERENCES users(id) ON DELETE CASCADE,
  INDEX idx_login_mfa_user(user_id, expires_at)
);
