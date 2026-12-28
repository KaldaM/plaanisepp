CREATE TABLE publications (
    id TEXT PRIMARY KEY NOT NULL,
    festival_id TEXT NOT NULL REFERENCES festivals(id),
    plan_name TEXT NOT NULL,
    published_at TEXT NOT NULL,
    published_by TEXT NOT NULL,
    revoked_at TEXT
);

CREATE INDEX publications_by_festival ON publications(festival_id, published_at DESC);
