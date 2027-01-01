CREATE TABLE statement_relinks (
  id BIGINT NOT NULL AUTO_INCREMENT PRIMARY KEY,
  user_id BIGINT NOT NULL,
  account_id BIGINT NOT NULL,
  row_hash CHAR(64) NOT NULL,
  previous_transaction_id BIGINT NOT NULL,
  transaction_id BIGINT NOT NULL,
  reviewed_revision BIGINT NOT NULL,
  request_id CHAR(36) NOT NULL,
  created_at DATETIME(6) NOT NULL,
  CONSTRAINT fk_statement_relink_row FOREIGN KEY(user_id,account_id,row_hash)
    REFERENCES statement_posted_rows(user_id,account_id,row_hash),
  CONSTRAINT fk_statement_relink_previous FOREIGN KEY(previous_transaction_id) REFERENCES transactions(id),
  CONSTRAINT fk_statement_relink_current FOREIGN KEY(transaction_id) REFERENCES transactions(id),
  CONSTRAINT uk_statement_relink_row UNIQUE(user_id,account_id,row_hash),
  CONSTRAINT uk_statement_relink_request UNIQUE(user_id,request_id),
  CONSTRAINT ck_statement_relink_revision CHECK(reviewed_revision >= 0)
);
