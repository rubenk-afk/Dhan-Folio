ALTER TABLE accounts
    ADD COLUMN provider VARCHAR(120),
    ADD COLUMN opening_balance DECIMAL(19,2),
    ADD COLUMN created_at DATETIME(6);

CREATE TABLE account_reconciliations (
    id BIGINT NOT NULL AUTO_INCREMENT PRIMARY KEY,
    account_id BIGINT NOT NULL,
    request_id CHAR(36) NOT NULL,
    before_balance DECIMAL(19,2) NOT NULL,
    after_balance DECIMAL(19,2) NOT NULL,
    note VARCHAR(255),
    created_at DATETIME(6) NOT NULL,
    CONSTRAINT fk_reconciliation_account FOREIGN KEY (account_id) REFERENCES accounts (id),
    CONSTRAINT uk_reconciliation_request UNIQUE (account_id, request_id),
    INDEX idx_reconciliation_history (account_id, created_at)
);
