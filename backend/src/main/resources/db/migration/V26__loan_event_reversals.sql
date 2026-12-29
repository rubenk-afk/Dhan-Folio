ALTER TABLE loan_events ADD COLUMN reverses_event_id BIGINT NULL;
ALTER TABLE loan_events ADD CONSTRAINT fk_loan_event_reversal FOREIGN KEY (reverses_event_id) REFERENCES loan_events(id);
ALTER TABLE loan_events ADD CONSTRAINT uk_loan_event_reversal UNIQUE (reverses_event_id);
ALTER TABLE loan_events DROP CHECK ck_loan_events_kind;
ALTER TABLE loan_events ADD CONSTRAINT ck_loan_events_kind CHECK (kind IN ('OPEN','REPAY','INTEREST','REVERSAL'));
ALTER TABLE loan_events ADD CONSTRAINT ck_loan_event_reversal_kind CHECK ((kind='REVERSAL' AND reverses_event_id IS NOT NULL) OR (kind<>'REVERSAL' AND reverses_event_id IS NULL));
