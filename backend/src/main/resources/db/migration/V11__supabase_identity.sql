-- Existing local passwords, Google subjects and verified phones are left intact.
ALTER TABLE users
    ADD COLUMN supabase_issuer VARCHAR(255) CHARACTER SET ascii COLLATE ascii_bin NULL,
    ADD COLUMN supabase_subject VARCHAR(36) CHARACTER SET ascii COLLATE ascii_bin NULL,
    ADD CONSTRAINT uq_users_supabase UNIQUE (supabase_issuer, supabase_subject),
    DROP CHECK ck_users_login_identity,
    ADD CONSTRAINT ck_supabase_pair CHECK (
        (supabase_issuer IS NULL AND supabase_subject IS NULL) OR
        (supabase_issuer IS NOT NULL AND supabase_subject IS NOT NULL)
    ),
    ADD CONSTRAINT ck_users_login_identity CHECK (
        (email IS NOT NULL AND verified_phone IS NULL AND
            (password_hash IS NOT NULL OR google_subject IS NOT NULL OR supabase_subject IS NOT NULL))
        OR (email IS NULL AND password_hash IS NULL AND google_subject IS NULL
            AND supabase_subject IS NULL AND verified_phone IS NOT NULL)
    );
