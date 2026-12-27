ALTER TABLE transactions
    ADD COLUMN occurred_at DATETIME(6),
    ADD COLUMN merchant VARCHAR(120),
    ADD COLUMN note VARCHAR(500),
    ADD COLUMN payment_source VARCHAR(12) NOT NULL DEFAULT 'MANUAL';

UPDATE transactions SET occurred_at = created_at;
UPDATE transactions t JOIN upi_captures u ON u.linked_transaction_id = t.id
    SET t.payment_source = 'UPI';

ALTER TABLE transactions
    MODIFY occurred_at DATETIME(6) NOT NULL,
    ADD INDEX idx_transactions_user_occurred (user_id, occurred_at),
    ADD CONSTRAINT ck_transaction_payment_source CHECK (payment_source IN ('MANUAL', 'UPI'));
