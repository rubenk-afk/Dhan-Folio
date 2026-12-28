CREATE TABLE loans (
  id BIGINT NOT NULL AUTO_INCREMENT PRIMARY KEY,
  user_id BIGINT NOT NULL,
  opening_account_id BIGINT NOT NULL,
  direction VARCHAR(8) NOT NULL,
  party VARCHAR(120) NOT NULL,
  principal DECIMAL(19,2) NOT NULL,
  outstanding DECIMAL(19,2) NOT NULL,
  currency VARCHAR(3) NOT NULL,
  created_at DATETIME(6) NOT NULL,
  CONSTRAINT fk_loans_user FOREIGN KEY (user_id) REFERENCES users(id),
  CONSTRAINT fk_loans_opening_account FOREIGN KEY (opening_account_id) REFERENCES accounts(id),
  CONSTRAINT ck_loans_direction CHECK (direction IN ('LENT','BORROWED')),
  CONSTRAINT ck_loans_principal CHECK (principal > 0),
  CONSTRAINT ck_loans_outstanding CHECK (outstanding >= 0 AND outstanding <= principal),
  INDEX idx_loans_user (user_id,id)
);

CREATE TABLE loan_events (
  id BIGINT NOT NULL AUTO_INCREMENT PRIMARY KEY,
  loan_id BIGINT NOT NULL,
  user_id BIGINT NOT NULL,
  account_id BIGINT NOT NULL,
  request_id VARCHAR(36) NOT NULL,
  request_fingerprint CHAR(64) NOT NULL,
  kind VARCHAR(8) NOT NULL,
  amount DECIMAL(19,2) NOT NULL,
  account_delta DECIMAL(19,2) NOT NULL,
  balance_after DECIMAL(19,2) NOT NULL,
  created_at DATETIME(6) NOT NULL,
  CONSTRAINT fk_loan_events_loan FOREIGN KEY (loan_id) REFERENCES loans(id),
  CONSTRAINT fk_loan_events_user FOREIGN KEY (user_id) REFERENCES users(id),
  CONSTRAINT fk_loan_events_account FOREIGN KEY (account_id) REFERENCES accounts(id),
  CONSTRAINT uk_loan_events_request UNIQUE (user_id,request_id),
  CONSTRAINT ck_loan_events_kind CHECK (kind IN ('OPEN','REPAY')),
  CONSTRAINT ck_loan_events_amount CHECK (amount > 0),
  INDEX idx_loan_events_loan (loan_id,id)
);

CREATE TABLE savings_goals (
  id BIGINT NOT NULL AUTO_INCREMENT PRIMARY KEY,
  user_id BIGINT NOT NULL,
  account_id BIGINT NOT NULL,
  name VARCHAR(120) NOT NULL,
  target_amount DECIMAL(19,2) NOT NULL,
  archived BOOLEAN NOT NULL DEFAULT FALSE,
  created_at DATETIME(6) NOT NULL,
  CONSTRAINT fk_savings_goals_user FOREIGN KEY (user_id) REFERENCES users(id),
  CONSTRAINT fk_savings_goals_account FOREIGN KEY (account_id) REFERENCES accounts(id),
  CONSTRAINT uk_savings_goal_account UNIQUE (user_id,account_id),
  CONSTRAINT ck_savings_goal_target CHECK (target_amount > 0)
);
