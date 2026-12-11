-- V006: session families (SECURITY.md §2). Each refresh rotates the token into a new session row with
-- the same family_id; reusing an old token revokes the whole family in one statement.
ALTER TABLE sessions ADD COLUMN family_id uuid;
UPDATE sessions SET family_id = id;
ALTER TABLE sessions ALTER COLUMN family_id SET NOT NULL;
CREATE INDEX sessions_family_idx ON sessions (family_id);
-- hasSuccessor looks sessions up by the one they were rotated from.
CREATE INDEX sessions_rotated_from_idx ON sessions (rotated_from) WHERE rotated_from IS NOT NULL;
