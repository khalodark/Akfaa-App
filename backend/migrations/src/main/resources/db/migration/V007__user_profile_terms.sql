-- V007: the first-sign-in profile step (name + terms, ADR-009). Additive only: a nullable column and a
-- length check that no existing row can fail (display_name has not been written before this step).
ALTER TABLE users ADD COLUMN terms_accepted_at timestamptz;
ALTER TABLE users ADD CONSTRAINT users_display_name_length
    CHECK (display_name IS NULL OR char_length(display_name) BETWEEN 2 AND 60);
