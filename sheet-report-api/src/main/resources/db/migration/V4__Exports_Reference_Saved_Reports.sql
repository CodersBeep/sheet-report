-- Exports now point at saved_reports (the table reports are actually stored in) and record why a render failed.
ALTER TABLE exports DROP CONSTRAINT IF EXISTS exports_report_version_id_fkey;
ALTER TABLE exports ADD CONSTRAINT exports_report_id_fkey FOREIGN KEY (report_version_id) REFERENCES saved_reports(id);
ALTER TABLE exports ADD COLUMN error_message TEXT;
