ALTER TABLE accounts ADD COLUMN currency VARCHAR(3) NOT NULL DEFAULT 'INR';
UPDATE accounts a JOIN users u ON u.id=a.user_id SET a.currency=u.ledger_currency;

CREATE TABLE fx_transfers (
  id BIGINT NOT NULL AUTO_INCREMENT PRIMARY KEY,
  user_id BIGINT NOT NULL,
  source_account_id BIGINT NOT NULL,
  destination_account_id BIGINT NOT NULL,
  request_id VARCHAR(36) NOT NULL,
  fingerprint CHAR(64) NOT NULL,
  source_currency VARCHAR(3) NOT NULL,
  destination_currency VARCHAR(3) NOT NULL,
  source_amount DECIMAL(19,2) NOT NULL,
  destination_amount DECIMAL(19,2) NOT NULL,
  rate DECIMAL(24,12) NOT NULL,
  source_fee DECIMAL(19,2) NOT NULL,
  rate_source VARCHAR(16) NOT NULL DEFAULT 'MANUAL',
  created_at DATETIME(6) NOT NULL,
  CONSTRAINT fk_fx_user FOREIGN KEY (user_id) REFERENCES users(id),
  CONSTRAINT fk_fx_source FOREIGN KEY (source_account_id) REFERENCES accounts(id),
  CONSTRAINT fk_fx_destination FOREIGN KEY (destination_account_id) REFERENCES accounts(id),
  CONSTRAINT uk_fx_request UNIQUE (user_id,request_id),
  CONSTRAINT ck_fx_amounts CHECK (source_amount>0 AND destination_amount>0 AND rate>0 AND source_fee>=0),
  CONSTRAINT ck_fx_currencies CHECK (source_currency<>destination_currency),
  INDEX idx_fx_user (user_id,id)
);
