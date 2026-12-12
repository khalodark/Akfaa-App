-- V011: job chat and uploaded media (DATABASE.md §3, Phase 7 M5).
-- chat_messages.id is the client's UUID, so a resent message is stored once. sender_role records
-- the sender's role on the job when sent (customer, provider owner or worker).
CREATE TABLE media_objects (
    blob_key      text PRIMARY KEY,
    owner_user_id uuid        NOT NULL REFERENCES users (id),
    purpose       text        NOT NULL CHECK (purpose IN ('CHAT_IMAGE', 'CHAT_VOICE')),
    mime          text        NOT NULL,
    bytes         bigint      NOT NULL CHECK (bytes > 0),
    delete_after  timestamptz,
    created_at    timestamptz NOT NULL
);

CREATE TABLE chat_messages (
    id          uuid PRIMARY KEY,
    job_id      uuid        NOT NULL REFERENCES jobs (id),
    sender_id   uuid        NOT NULL REFERENCES users (id),
    sender_role text        NOT NULL CHECK (sender_role IN ('CUSTOMER', 'PROVIDER_OWNER', 'PROVIDER_WORKER', 'ADMIN', 'SYSTEM')),
    kind        text        NOT NULL CHECK (kind IN ('TEXT', 'IMAGE', 'VOICE', 'SYSTEM')),
    body        text,
    blob_key    text REFERENCES media_objects (blob_key),
    sent_at     timestamptz NOT NULL,
    received_at timestamptz NOT NULL,
    read_at     timestamptz,
    CHECK (body IS NOT NULL OR blob_key IS NOT NULL)
);
CREATE INDEX chat_messages_job_received_idx ON chat_messages (job_id, received_at, id);
