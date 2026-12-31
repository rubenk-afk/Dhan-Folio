ALTER TABLE loan_events DROP CHECK ck_loan_events_kind;
ALTER TABLE loan_events ADD CONSTRAINT ck_loan_events_kind CHECK (kind IN ('OPEN','REPAY','INTEREST','REVERSAL','ADJUST'));
