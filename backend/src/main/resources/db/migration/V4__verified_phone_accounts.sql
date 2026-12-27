ALTER TABLE users
    MODIFY COLUMN email VARCHAR(255) NULL,
    MODIFY COLUMN password_hash VARCHAR(255) NULL,
    ADD COLUMN verified_phone VARCHAR(16) NULL,
    ADD CONSTRAINT uq_users_verified_phone UNIQUE (verified_phone),
    ADD CONSTRAINT ck_users_login_identity CHECK (
        (email IS NOT NULL AND password_hash IS NOT NULL AND verified_phone IS NULL)
        OR (email IS NULL AND password_hash IS NULL AND verified_phone IS NOT NULL)
    );
