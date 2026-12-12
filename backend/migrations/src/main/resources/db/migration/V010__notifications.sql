-- V010: the notification inbox (DATABASE.md §3, Phase 7 M4). Scheduler reminders and notices are
-- stored here before they are pushed. dedupe_key makes a repeated scheduler tick a no-op.
-- payload holds IDs only (job ID, public code): no phone numbers, codes or locations.
CREATE TABLE notifications (
    id         uuid PRIMARY KEY DEFAULT uuidv7(),
    user_id    uuid        NOT NULL REFERENCES users (id),
    type       text        NOT NULL,
    dedupe_key text        NOT NULL,
    payload    jsonb       NOT NULL DEFAULT '{}',
    created_at timestamptz NOT NULL,
    read_at    timestamptz,
    UNIQUE (user_id, dedupe_key)
);
CREATE INDEX notifications_user_created_idx ON notifications (user_id, created_at DESC);
