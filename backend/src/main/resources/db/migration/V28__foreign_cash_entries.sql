ALTER TABLE transactions
  ADD COLUMN native_amount DECIMAL(19,2) NULL,
  ADD COLUMN native_currency CHAR(3) NULL,
  ADD COLUMN ledger_per_native DECIMAL(24,12) NULL,
  ADD COLUMN conversion_date DATE NULL,
  ADD CONSTRAINT ck_transaction_foreign_snapshot CHECK (
    (native_amount IS NULL AND native_currency IS NULL AND ledger_per_native IS NULL AND conversion_date IS NULL)
    OR (native_amount > 0 AND native_currency IS NOT NULL AND ledger_per_native > 0 AND conversion_date IS NOT NULL
        AND type IN ('INCOME','EXPENSE'))
  );
