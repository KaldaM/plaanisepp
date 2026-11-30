CREATE TABLE plan_retired_heads (
    plan_id TEXT NOT NULL,
    retired_file_id TEXT NOT NULL,
    chosen_file_id TEXT NOT NULL,
    resolved_at TEXT NOT NULL,
    PRIMARY KEY (plan_id, retired_file_id),
    FOREIGN KEY (plan_id, retired_file_id) REFERENCES plan_revisions(plan_id, drive_file_id),
    FOREIGN KEY (plan_id, chosen_file_id) REFERENCES plan_revisions(plan_id, drive_file_id),
    CHECK (retired_file_id <> chosen_file_id)
);

CREATE VIEW catalog_active_heads AS
SELECT r.plan_id, r.drive_file_id
  FROM plan_revisions r
 WHERE NOT EXISTS (SELECT 1 FROM plan_revisions child
                    WHERE child.plan_id = r.plan_id AND child.base_file_id = r.drive_file_id)
   AND NOT EXISTS (SELECT 1 FROM plan_retired_heads archived
                    WHERE archived.plan_id = r.plan_id AND archived.retired_file_id = r.drive_file_id);
