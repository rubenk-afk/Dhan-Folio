ALTER TABLE shared_expenses
    ADD COLUMN category_id BIGINT,
    ADD COLUMN split_mode VARCHAR(12),
    ADD CONSTRAINT fk_shared_expense_category FOREIGN KEY (category_id) REFERENCES categories (id),
    ADD CONSTRAINT ck_shared_expense_split_mode CHECK (split_mode IN ('EQUAL', 'EXACT', 'PERCENTAGE', 'CUSTOM'));
