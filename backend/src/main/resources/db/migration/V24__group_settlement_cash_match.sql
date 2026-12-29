ALTER TABLE group_settlements
    ADD COLUMN linked_transaction_id BIGINT NULL,
    ADD CONSTRAINT uk_group_settlement_cash_transaction UNIQUE (linked_transaction_id),
    ADD CONSTRAINT fk_group_settlement_cash_transaction
        FOREIGN KEY (linked_transaction_id) REFERENCES transactions(id);
