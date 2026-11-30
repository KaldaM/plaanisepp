CREATE TABLE festivals (
    id TEXT PRIMARY KEY NOT NULL,
    name TEXT NOT NULL,
    drive_folder_id TEXT NOT NULL UNIQUE
);

CREATE TABLE festival_members (
    festival_id TEXT NOT NULL REFERENCES festivals(id),
    google_subject TEXT NOT NULL,
    role TEXT NOT NULL CHECK (role IN ('reader', 'editor')),
    PRIMARY KEY (festival_id, google_subject)
);

CREATE INDEX festival_members_by_subject ON festival_members(google_subject, festival_id);

CREATE TABLE plans (
    id TEXT PRIMARY KEY NOT NULL,
    festival_id TEXT NOT NULL REFERENCES festivals(id),
    name TEXT NOT NULL
);

CREATE INDEX plans_by_festival ON plans(festival_id);

CREATE TABLE plan_revisions (
    plan_id TEXT NOT NULL REFERENCES plans(id),
    drive_file_id TEXT NOT NULL UNIQUE,
    base_file_id TEXT,
    sha256 TEXT NOT NULL,
    PRIMARY KEY (plan_id, drive_file_id),
    FOREIGN KEY (plan_id, base_file_id) REFERENCES plan_revisions(plan_id, drive_file_id),
    CHECK (base_file_id IS NULL OR base_file_id <> drive_file_id)
);

CREATE INDEX revisions_by_base ON plan_revisions(plan_id, base_file_id);
CREATE UNIQUE INDEX single_plan_origin ON plan_revisions(plan_id) WHERE base_file_id IS NULL;
