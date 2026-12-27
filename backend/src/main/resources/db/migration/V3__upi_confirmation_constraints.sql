-- A reference can be confirmed at most once per owner, even outside the service lock.
ALTER TABLE upi_captures
    ADD COLUMN confirmed_reference_id varchar(80)
        GENERATED ALWAYS AS (CASE WHEN status = 'CONFIRMED' THEN reference_id ELSE NULL END) STORED,
    ADD CONSTRAINT uk_upi_confirmed_reference UNIQUE (user_id, confirmed_reference_id),
    ADD CONSTRAINT ck_upi_review_link CHECK (
        (status = 'CONFIRMED' AND linked_transaction_id IS NOT NULL AND reviewed_at IS NOT NULL) OR
        (status <> 'CONFIRMED' AND linked_transaction_id IS NULL));
