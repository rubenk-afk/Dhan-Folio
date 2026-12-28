ALTER TABLE transactions
    ADD COLUMN revision BIGINT NOT NULL DEFAULT 0,
    ADD COLUMN deleted_at DATETIME(6) NULL,
    ADD COLUMN last_delete_key VARCHAR(36) NULL,
    ADD COLUMN last_restore_key VARCHAR(36) NULL,
    ADD INDEX idx_transactions_trash (user_id, deleted_at);
