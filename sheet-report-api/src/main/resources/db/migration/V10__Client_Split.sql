-- One file, one report per client: a recurring report can split each upload by a column (e.g. Customer)
-- and build one report per value, each sent to that client's own recipients.
ALTER TABLE recurring_reports ADD COLUMN split_column VARCHAR(255);
-- JSON object: client value -> array of email addresses.
ALTER TABLE recurring_reports ADD COLUMN client_recipients_json JSONB NOT NULL DEFAULT '{}';

-- A client report points at the run's overall report. Client reports don't count against the plan's allowance.
ALTER TABLE saved_reports ADD COLUMN parent_report_id UUID REFERENCES saved_reports(id) ON DELETE CASCADE;
ALTER TABLE saved_reports ADD COLUMN client_name VARCHAR(255);
CREATE INDEX idx_saved_reports_parent ON saved_reports(parent_report_id) WHERE parent_report_id IS NOT NULL;
