CREATE TABLE receipt_attachments (
    id BIGINT NOT NULL AUTO_INCREMENT PRIMARY KEY,
    transaction_id BIGINT UNIQUE,
    shared_expense_id BIGINT UNIQUE,
    upi_capture_id BIGINT UNIQUE,
    media_type VARCHAR(16) NOT NULL,
    image MEDIUMBLOB NOT NULL,
    CONSTRAINT fk_receipt_transaction FOREIGN KEY (transaction_id) REFERENCES transactions (id) ON DELETE CASCADE,
    CONSTRAINT fk_receipt_expense FOREIGN KEY (shared_expense_id) REFERENCES shared_expenses (id) ON DELETE CASCADE,
    CONSTRAINT fk_receipt_capture FOREIGN KEY (upi_capture_id) REFERENCES upi_captures (id) ON DELETE CASCADE,
    CONSTRAINT ck_receipt_one_target CHECK (
        (transaction_id IS NOT NULL) + (shared_expense_id IS NOT NULL) + (upi_capture_id IS NOT NULL) = 1
    )
);
