ALTER TABLE users
    ADD COLUMN onboarded BOOLEAN NOT NULL DEFAULT FALSE,
    ADD COLUMN ledger_currency VARCHAR(3) NOT NULL DEFAULT 'INR',
    ADD COLUMN reimbursement_mode VARCHAR(16) NOT NULL DEFAULT 'CASH_BASED',
    ADD COLUMN hide_balances BOOLEAN NOT NULL DEFAULT FALSE,
    ADD CONSTRAINT ck_ledger_currency CHECK (ledger_currency IN ('INR','USD','EUR','GBP','AED')),
    ADD CONSTRAINT ck_reimbursement_mode CHECK (reimbursement_mode IN ('CASH_BASED','PERSONAL_SHARE'));

-- Keep every existing ledger intact, including users with only archived accounts.
UPDATE users SET onboarded = TRUE WHERE EXISTS (SELECT 1 FROM accounts WHERE accounts.user_id = users.id);

ALTER TABLE auth_sessions
    ADD COLUMN refresh_hash BINARY(32) UNIQUE,
    ADD COLUMN device_label VARCHAR(32) NOT NULL DEFAULT 'Earlier session',
    ADD COLUMN refreshed_at BIGINT;

CREATE TABLE spent_refresh_tokens (
    token_hash BINARY(32) PRIMARY KEY,
    session_id CHAR(36) NOT NULL,
    CONSTRAINT fk_spent_session FOREIGN KEY (session_id) REFERENCES auth_sessions(id) ON DELETE CASCADE
);
