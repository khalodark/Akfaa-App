-- V005: what the OTP rules need (SECURITY.md §2).
-- device_hash: hashed device ID, for the per-device send limit (ip_hash already exists).
-- last_attempt_at: time of the last wrong code; the lockout runs 15 minutes from it.
ALTER TABLE otp_challenges
    ADD COLUMN device_hash     text,
    ADD COLUMN last_attempt_at timestamptz;

-- The per-IP and per-device limits count recent sends.
CREATE INDEX otp_challenges_ip_created_idx ON otp_challenges (ip_hash, created_at) WHERE ip_hash IS NOT NULL;
CREATE INDEX otp_challenges_device_created_idx ON otp_challenges (device_hash, created_at) WHERE device_hash IS NOT NULL;
