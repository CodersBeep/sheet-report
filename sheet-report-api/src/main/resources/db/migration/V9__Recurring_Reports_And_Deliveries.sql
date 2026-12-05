-- A recurring report: a report's saved setup (layout, period and currency settings, never computed numbers),
-- who receives it, and on which day of the month the owner is reminded to upload new data.
CREATE TABLE recurring_reports (
    id UUID PRIMARY KEY,
    workspace_id UUID NOT NULL REFERENCES workspaces(id),
    name VARCHAR(255) NOT NULL,
    layout_json JSONB NOT NULL,
    recipients_json JSONB NOT NULL DEFAULT '[]',
    reminder_day SMALLINT CHECK (reminder_day BETWEEN 1 AND 28),
    last_reminded_on DATE,
    created_at TIMESTAMP WITH TIME ZONE NOT NULL DEFAULT CURRENT_TIMESTAMP,
    updated_at TIMESTAMP WITH TIME ZONE NOT NULL DEFAULT CURRENT_TIMESTAMP
);
CREATE INDEX idx_recurring_reports_workspace ON recurring_reports(workspace_id);
CREATE INDEX idx_recurring_reports_reminder ON recurring_reports(reminder_day) WHERE reminder_day IS NOT NULL;

-- Each generated report can belong to one recurring report (its history).
ALTER TABLE saved_reports ADD COLUMN recurring_report_id UUID REFERENCES recurring_reports(id) ON DELETE SET NULL;
CREATE INDEX idx_saved_reports_recurring ON saved_reports(recurring_report_id, created_at DESC);

-- One row per "send to client": the PDF is rendered by the export worker, then emailed.
CREATE TABLE report_deliveries (
    id UUID PRIMARY KEY,
    workspace_id UUID NOT NULL REFERENCES workspaces(id),
    saved_report_id UUID NOT NULL REFERENCES saved_reports(id) ON DELETE CASCADE,
    export_id UUID,
    recipients_json JSONB NOT NULL,
    message TEXT,
    status VARCHAR(20) NOT NULL DEFAULT 'PENDING', -- PENDING, SENT, FAILED
    error_message TEXT,
    created_at TIMESTAMP WITH TIME ZONE NOT NULL DEFAULT CURRENT_TIMESTAMP,
    sent_at TIMESTAMP WITH TIME ZONE
);
CREATE INDEX idx_report_deliveries_report ON report_deliveries(saved_report_id, created_at DESC);
