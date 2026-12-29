CREATE TABLE statement_reviews (
  id BIGINT NOT NULL AUTO_INCREMENT PRIMARY KEY,
  user_id BIGINT NOT NULL,
  account_id BIGINT NOT NULL,
  token_hash CHAR(64) NOT NULL,
  rows_json MEDIUMTEXT NOT NULL,
  expires_at DATETIME(6) NOT NULL,
  consumed_at DATETIME(6) NULL,
  selection_hash CHAR(64) NULL,
  result_json MEDIUMTEXT NULL,
  CONSTRAINT fk_statement_review_user FOREIGN KEY(user_id) REFERENCES users(id),
  CONSTRAINT fk_statement_review_account FOREIGN KEY(account_id) REFERENCES accounts(id),
  CONSTRAINT uk_statement_review_token UNIQUE(token_hash),
  INDEX idx_statement_review_expiry(expires_at)
);

CREATE TABLE statement_posted_rows (
  user_id BIGINT NOT NULL,
  account_id BIGINT NOT NULL,
  row_hash CHAR(64) NOT NULL,
  transaction_id BIGINT NOT NULL,
  created_at DATETIME(6) NOT NULL,
  PRIMARY KEY(user_id,account_id,row_hash),
  CONSTRAINT fk_statement_post_user FOREIGN KEY(user_id) REFERENCES users(id),
  CONSTRAINT fk_statement_post_account FOREIGN KEY(account_id) REFERENCES accounts(id),
  CONSTRAINT fk_statement_post_transaction FOREIGN KEY(transaction_id) REFERENCES transactions(id)
);
