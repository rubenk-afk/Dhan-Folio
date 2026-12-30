ALTER TABLE recurring_plans ADD COLUMN replaces_plan_id BIGINT NULL;
ALTER TABLE recurring_plans ADD CONSTRAINT fk_recurring_replaces FOREIGN KEY (replaces_plan_id) REFERENCES recurring_plans(id);
ALTER TABLE recurring_plans ADD CONSTRAINT uq_recurring_successor UNIQUE (replaces_plan_id);
