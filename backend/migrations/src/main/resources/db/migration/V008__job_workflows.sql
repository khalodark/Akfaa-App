-- V008: job workflow tables (REQUIREMENTS.md §6-7, DATABASE.md §3-4). Additive only.

-- PAID needs both confirmations: the provider's "cash received" and the customer's confirmation.
ALTER TABLE jobs
    ADD COLUMN cash_received_at     timestamptz,
    ADD COLUMN payment_confirmed_at timestamptz;

-- A retried status event (offline outbox) is recorded once per job.
CREATE UNIQUE INDEX job_status_history_idempotency_idx
    ON job_status_history (job_id, idempotency_key) WHERE idempotency_key IS NOT NULL;

-- Ledgers and history are never changed or deleted; corrections are new rows (DATABASE.md §1).
CREATE FUNCTION forbid_change() RETURNS trigger LANGUAGE plpgsql AS $$
BEGIN
    RAISE EXCEPTION '% is append-only', TG_TABLE_NAME;
END;
$$;
CREATE TRIGGER job_status_history_append_only
    BEFORE UPDATE OR DELETE ON job_status_history FOR EACH ROW EXECUTE FUNCTION forbid_change();

-- Date proposals and counter-proposals. Expiry: open item O-1 (24 hours, or 2 hours before the visit).
CREATE TABLE job_proposals (
    id             uuid PRIMARY KEY DEFAULT uuidv7(),
    job_id         uuid        NOT NULL REFERENCES jobs (id),
    round          int         NOT NULL CHECK (round >= 1),
    proposed_by    text        NOT NULL CHECK (proposed_by IN ('CUSTOMER', 'PROVIDER')),
    proposed_start timestamptz NOT NULL,
    status         text        NOT NULL CHECK (status IN ('PENDING', 'ACCEPTED', 'COUNTERED', 'EXPIRED', 'WITHDRAWN')),
    expires_at     timestamptz NOT NULL,
    created_by     uuid REFERENCES users (id),
    decided_at     timestamptz,
    created_at     timestamptz NOT NULL DEFAULT now(),
    UNIQUE (job_id, round)
);
CREATE UNIQUE INDEX job_proposals_one_pending_idx ON job_proposals (job_id) WHERE status = 'PENDING';
CREATE INDEX job_proposals_expiry_idx ON job_proposals (expires_at) WHERE status = 'PENDING';

-- Repair quotes. A price increase supersedes the approved quote with a new version.
CREATE TABLE job_quotes (
    id          uuid PRIMARY KEY DEFAULT uuidv7(),
    job_id      uuid        NOT NULL REFERENCES jobs (id),
    version     int         NOT NULL CHECK (version >= 1),
    amount_fils bigint      NOT NULL CHECK (amount_fils >= 0),
    description text,
    lines       jsonb,
    status      text        NOT NULL CHECK (status IN ('PENDING', 'APPROVED', 'REJECTED', 'SUPERSEDED')),
    created_by  uuid REFERENCES users (id),
    decided_at  timestamptz,
    created_at  timestamptz NOT NULL DEFAULT now(),
    UNIQUE (job_id, version)
);
CREATE UNIQUE INDEX job_quotes_one_pending_idx ON job_quotes (job_id) WHERE status = 'PENDING';

-- Admin late checks, opened 30 minutes after the visit start without an arrival.
CREATE TABLE late_checks (
    id         uuid PRIMARY KEY DEFAULT uuidv7(),
    job_id     uuid        NOT NULL REFERENCES jobs (id),
    opened_at  timestamptz NOT NULL,
    admin_id   uuid REFERENCES users (id),
    outcome    text CHECK (outcome IN ('MORE_TIME', 'NO_SHOW', 'ARRIVED')),
    new_eta    timestamptz,
    closed_at  timestamptz,
    created_at timestamptz NOT NULL DEFAULT now(),
    CHECK ((closed_at IS NULL) = (outcome IS NULL))
);
CREATE UNIQUE INDEX late_checks_one_open_idx ON late_checks (job_id) WHERE closed_at IS NULL;

-- Provider ledger (REQUIREMENTS.md §7.2). Signed in the provider's favour. DISCOUNT_REIMBURSEMENT and
-- OWED_FEE_COLLECTED are pending approval (DATABASE.md, proposed ledger rules).
CREATE TABLE provider_ledger_entries (
    id          uuid PRIMARY KEY DEFAULT uuidv7(),
    provider_id uuid        NOT NULL REFERENCES providers (id),
    job_id      uuid REFERENCES jobs (id),
    type        text        NOT NULL CHECK (type IN (
        'COMMISSION_DUE', 'NO_SHOW_CREDIT', 'NO_SHOW_DISCOUNT_CHARGE', 'CLIQ_PAYMENT', 'ADJUSTMENT',
        'DISCOUNT_REIMBURSEMENT', 'OWED_FEE_COLLECTED'
    )),
    amount_fils bigint      NOT NULL,
    due_at      timestamptz,
    reference   text,
    created_by  uuid REFERENCES users (id),
    created_at  timestamptz NOT NULL DEFAULT now()
);
CREATE INDEX provider_ledger_provider_idx ON provider_ledger_entries (provider_id, created_at);
-- A job settles once: a retried transition cannot post its lines twice.
CREATE UNIQUE INDEX provider_ledger_job_type_idx
    ON provider_ledger_entries (job_id, type) WHERE job_id IS NOT NULL AND type <> 'ADJUSTMENT';
CREATE TRIGGER provider_ledger_append_only
    BEFORE UPDATE OR DELETE ON provider_ledger_entries FOR EACH ROW EXECUTE FUNCTION forbid_change();

-- Customer ledger: positive when the customer owes, negative for a credit. Consumed on the next booking.
CREATE TABLE customer_ledger_entries (
    id          uuid PRIMARY KEY DEFAULT uuidv7(),
    customer_id uuid        NOT NULL REFERENCES users (id),
    job_id      uuid REFERENCES jobs (id),
    type        text        NOT NULL CHECK (type IN (
        'NOT_HOME_FEE_OWED', 'NOT_HOME_FEE_SETTLED', 'PROVIDER_NO_SHOW_DISCOUNT', 'DISCOUNT_APPLIED', 'ADJUSTMENT'
    )),
    amount_fils bigint      NOT NULL,
    created_by  uuid REFERENCES users (id),
    created_at  timestamptz NOT NULL DEFAULT now()
);
CREATE INDEX customer_ledger_customer_idx ON customer_ledger_entries (customer_id, created_at);
CREATE UNIQUE INDEX customer_ledger_job_type_idx
    ON customer_ledger_entries (job_id, type) WHERE job_id IS NOT NULL AND type <> 'ADJUSTMENT';
CREATE TRIGGER customer_ledger_append_only
    BEFORE UPDATE OR DELETE ON customer_ledger_entries FOR EACH ROW EXECUTE FUNCTION forbid_change();

-- Disputes freeze a job; previous_job_status is where "resolve to previous" returns.
CREATE TABLE disputes (
    id                  uuid PRIMARY KEY DEFAULT uuidv7(),
    job_id              uuid        NOT NULL REFERENCES jobs (id),
    opened_by           uuid        NOT NULL REFERENCES users (id),
    reason              text        NOT NULL,
    status              text        NOT NULL CHECK (status IN ('OPEN', 'RESOLVED', 'CLOSED')),
    previous_job_status text        NOT NULL,
    resolution          jsonb,
    resolved_by         uuid REFERENCES users (id),
    resolved_at         timestamptz,
    created_at          timestamptz NOT NULL DEFAULT now()
);
CREATE UNIQUE INDEX disputes_one_open_idx ON disputes (job_id) WHERE status = 'OPEN';

-- Two-way ratings, once per rater and job.
CREATE TABLE ratings (
    id            uuid PRIMARY KEY DEFAULT uuidv7(),
    job_id        uuid        NOT NULL REFERENCES jobs (id),
    rater_user_id uuid        NOT NULL REFERENCES users (id),
    ratee_kind    text        NOT NULL CHECK (ratee_kind IN ('PROVIDER', 'CUSTOMER')),
    ratee_id      uuid        NOT NULL,
    stars         smallint    NOT NULL CHECK (stars BETWEEN 1 AND 5),
    tags          text[]      NOT NULL DEFAULT '{}',
    comment       text,
    created_at    timestamptz NOT NULL DEFAULT now(),
    UNIQUE (job_id, rater_user_id)
);

-- Warnings, suspensions (admin or automatic after 3 no-shows in 30 days) and blocks.
CREATE TABLE provider_sanctions (
    id          uuid PRIMARY KEY DEFAULT uuidv7(),
    provider_id uuid        NOT NULL REFERENCES providers (id),
    kind        text        NOT NULL CHECK (kind IN ('WARNING', 'SUSPENSION', 'BLOCK')),
    reason      text        NOT NULL,
    source      text        NOT NULL CHECK (source IN ('AUTO', 'ADMIN')),
    starts_at   timestamptz NOT NULL,
    ends_at     timestamptz,
    lifted_by   uuid REFERENCES users (id),
    lifted_at   timestamptz,
    created_at  timestamptz NOT NULL DEFAULT now()
);
CREATE INDEX provider_sanctions_provider_idx ON provider_sanctions (provider_id, starts_at);

-- Open item O-1 default: a proposal lives 24 hours (it also ends 2 hours before the visit).
INSERT INTO platform_settings (key, value) VALUES ('proposal_ttl_min', '1440');
