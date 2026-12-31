ALTER TABLE statement_posted_rows
  ADD COLUMN unlinked_at DATETIME(6) NULL,
  ADD COLUMN unlink_revision BIGINT NULL,
  ADD COLUMN unlink_request_id CHAR(36) NULL,
  ADD COLUMN unlink_note VARCHAR(255) NULL,
  ADD CONSTRAINT chk_statement_match_kind CHECK (match_kind IN ('POSTED','MATCHED','UNLINKED'));
