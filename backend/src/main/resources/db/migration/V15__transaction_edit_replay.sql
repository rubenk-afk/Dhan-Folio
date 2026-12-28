ALTER TABLE transactions
    ADD COLUMN last_edit_key VARCHAR(36) NULL,
    ADD COLUMN last_edit_fingerprint VARCHAR(64) NULL;
