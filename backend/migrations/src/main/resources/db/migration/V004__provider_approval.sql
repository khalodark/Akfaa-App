-- V004: providers need admin approval before going live (approved by the owner on 2026-12-07,
-- superseding "live immediately"). A new provider is PENDING_APPROVAL; an admin approves (ACTIVE) or
-- rejects (REJECTED, with a reason). Admins can still suspend or block an active provider later.
ALTER TABLE providers DROP CONSTRAINT providers_status_check;
ALTER TABLE providers
    ADD CONSTRAINT providers_status_check
        CHECK (status IN ('PENDING_APPROVAL', 'ACTIVE', 'REJECTED', 'SUSPENDED', 'BLOCKED', 'DISABLED')),
    ALTER COLUMN status SET DEFAULT 'PENDING_APPROVAL';

-- The reason shown to the provider for a rejection, suspension or block. The full history, with the
-- admin who acted, is in audit_log.
ALTER TABLE providers ADD COLUMN status_reason text;
