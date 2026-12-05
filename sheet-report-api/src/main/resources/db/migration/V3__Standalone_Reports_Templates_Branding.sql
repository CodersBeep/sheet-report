-- Workspace-scoped storage that does not require the full dataset/version chain.
-- Foreign keys to users/workspaces are added once authentication creates real workspaces.
CREATE TABLE saved_reports (
    id UUID PRIMARY KEY,
    workspace_id UUID NOT NULL,
    title VARCHAR(255) NOT NULL,
    content_json JSONB NOT NULL,
    created_at TIMESTAMP WITH TIME ZONE NOT NULL DEFAULT CURRENT_TIMESTAMP
);
CREATE INDEX idx_saved_reports_workspace ON saved_reports(workspace_id, created_at DESC);

CREATE TABLE saved_templates (
    id UUID PRIMARY KEY,
    workspace_id UUID NOT NULL,
    name VARCHAR(255) NOT NULL,
    layout_json JSONB NOT NULL,
    created_at TIMESTAMP WITH TIME ZONE NOT NULL DEFAULT CURRENT_TIMESTAMP
);
CREATE INDEX idx_saved_templates_workspace ON saved_templates(workspace_id, created_at DESC);

CREATE TABLE workspace_branding (
    workspace_id UUID PRIMARY KEY,
    config_json JSONB NOT NULL,
    updated_at TIMESTAMP WITH TIME ZONE NOT NULL DEFAULT CURRENT_TIMESTAMP
);
