ALTER TABLE refunds
  ADD COLUMN native_amount DECIMAL(19,2) NULL,
  ADD CONSTRAINT ck_refunds_native_amount CHECK (native_amount IS NULL OR native_amount > 0);
