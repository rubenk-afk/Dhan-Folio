CREATE TABLE fx_valuation_rates (
  id BIGINT NOT NULL AUTO_INCREMENT PRIMARY KEY,
  user_id BIGINT NOT NULL,
  currency CHAR(3) NOT NULL,
  ledger_currency CHAR(3) NOT NULL,
  ledger_per_unit DECIMAL(24,12) NOT NULL,
  rate_date DATE NOT NULL,
  request_id CHAR(36) NOT NULL,
  fingerprint CHAR(64) NOT NULL,
  created_at DATETIME(6) NOT NULL,
  CONSTRAINT fk_valuation_rate_user FOREIGN KEY (user_id) REFERENCES users(id),
  CONSTRAINT uk_valuation_rate_request UNIQUE (user_id,request_id),
  CONSTRAINT ck_valuation_rate_positive CHECK (ledger_per_unit > 0),
  CONSTRAINT ck_valuation_rate_pair CHECK (currency <> ledger_currency),
  INDEX idx_valuation_rate_latest (user_id,currency,rate_date,id)
);
