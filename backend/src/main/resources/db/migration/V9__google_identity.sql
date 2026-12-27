ALTER TABLE users
    ADD COLUMN google_subject VARCHAR(255) UNIQUE,
    DROP CHECK ck_users_login_identity,
    ADD CONSTRAINT ck_users_login_identity CHECK (
        (email IS NOT NULL AND verified_phone IS NULL AND (password_hash IS NOT NULL OR google_subject IS NOT NULL))
        OR (email IS NULL AND password_hash IS NULL AND google_subject IS NULL AND verified_phone IS NOT NULL)
    );

CREATE TABLE google_signin_challenges (
    id CHAR(36) PRIMARY KEY,
    expires_at BIGINT NOT NULL,
    INDEX idx_google_challenge_expiry (expires_at)
);
