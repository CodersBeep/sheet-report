-- Real accounts: password hashes, and workspace foreign keys on everything that is workspace-scoped.
ALTER TABLE users ADD COLUMN password_hash VARCHAR(100);

-- Rows written before accounts existed belong to no workspace; they were development test data and are removed
-- so the foreign keys below can be added.
DELETE FROM exports WHERE report_version_id IN (SELECT id FROM saved_reports WHERE workspace_id NOT IN (SELECT id FROM workspaces));
DELETE FROM saved_reports WHERE workspace_id NOT IN (SELECT id FROM workspaces);
DELETE FROM saved_templates WHERE workspace_id NOT IN (SELECT id FROM workspaces);
DELETE FROM workspace_branding WHERE workspace_id NOT IN (SELECT id FROM workspaces);
DELETE FROM jobs WHERE workspace_id NOT IN (SELECT id FROM workspaces);

ALTER TABLE saved_reports ADD CONSTRAINT saved_reports_workspace_fkey FOREIGN KEY (workspace_id) REFERENCES workspaces(id);
ALTER TABLE saved_templates ADD CONSTRAINT saved_templates_workspace_fkey FOREIGN KEY (workspace_id) REFERENCES workspaces(id);
ALTER TABLE workspace_branding ADD CONSTRAINT workspace_branding_workspace_fkey FOREIGN KEY (workspace_id) REFERENCES workspaces(id);
ALTER TABLE jobs ADD CONSTRAINT jobs_workspace_id_fkey FOREIGN KEY (workspace_id) REFERENCES workspaces(id);
