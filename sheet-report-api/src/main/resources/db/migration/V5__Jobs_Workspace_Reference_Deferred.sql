-- No workspace rows exist until authentication lands; jobs stay workspace-scoped by id.
-- Re-add the foreign key together with the workspaces table being populated.
ALTER TABLE jobs DROP CONSTRAINT IF EXISTS jobs_workspace_id_fkey;
