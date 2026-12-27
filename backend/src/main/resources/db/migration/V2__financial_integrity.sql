-- Existing deployments must pass data validation before these constraints can be applied.
ALTER TABLE transactions
    ADD COLUMN client_request_id varchar(36) NULL,
    ADD COLUMN request_fingerprint varchar(64) NULL,
    ADD CONSTRAINT uk_transactions_user_request UNIQUE (user_id, client_request_id),
    ADD CONSTRAINT ck_transactions_amount CHECK (amount > 0),
    ADD CONSTRAINT ck_transactions_accounts CHECK (
        (type = 'INCOME' AND source_account_id IS NULL AND destination_account_id IS NOT NULL) OR
        (type = 'EXPENSE' AND source_account_id IS NOT NULL AND destination_account_id IS NULL) OR
        (type = 'TRANSFER' AND source_account_id IS NOT NULL AND destination_account_id IS NOT NULL
            AND source_account_id <> destination_account_id AND category_id IS NULL)),
    ADD INDEX idx_transactions_user_created (user_id, created_at);
ALTER TABLE refunds
    ADD COLUMN client_request_id varchar(36) NULL,
    ADD CONSTRAINT uk_refunds_user_request UNIQUE (user_id, client_request_id),
    ADD CONSTRAINT ck_refunds_amount CHECK (amount > 0),
    ADD INDEX idx_refunds_user_created (user_id, created_at);
ALTER TABLE accounts ADD CONSTRAINT ck_accounts_balance CHECK (balance >= 0);
ALTER TABLE group_settlements ADD CONSTRAINT ck_settlements_amount CHECK (amount > 0),
    ADD CONSTRAINT ck_settlements_participants CHECK (NOT (from_friend_id <=> to_friend_id));
ALTER TABLE shared_expenses ADD CONSTRAINT ck_expenses_amount CHECK (amount > 0);
ALTER TABLE shared_expense_splits ADD CONSTRAINT ck_splits_amount CHECK (amount > 0);
ALTER TABLE upi_captures ADD CONSTRAINT ck_captures_amount CHECK (amount > 0),
    ADD INDEX idx_captures_duplicate_hint (user_id, direction, amount, occurred_at);
ALTER TABLE budgets ADD CONSTRAINT ck_budgets_limit CHECK (limit_amount > 0),
    ADD CONSTRAINT ck_budgets_month CHECK (budget_month BETWEEN 1 AND 12);
