-- The original snapshot is stored under the public ID until the first update.
ALTER TABLE publications ADD COLUMN revision_id TEXT;
ALTER TABLE publications ADD COLUMN updated_at TEXT;
ALTER TABLE publications ADD COLUMN updated_by TEXT;
