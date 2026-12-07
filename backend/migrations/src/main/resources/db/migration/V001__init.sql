-- V001: PostGIS and the core tables (docs/DATABASE.md §3).
--
-- Conventions (DATABASE.md §1):
--   * uuid primary keys, UUIDv7 (PostgreSQL 18 uuidv7()); clients may supply their own for offline records
--   * money in integer fils (bigint), rates in basis points (int)
--   * timestamptz in UTC; enums are text with CHECK constraints
--   * soft delete (deleted_at) only on users, providers and service categories
--
-- Tables for later features (intakes, proposals, quotes, chat, media, notifications, ratings,
-- disputes, ledgers, documents, sanctions, late checks, location tracking) arrive with those
-- features in their own migrations.

CREATE EXTENSION IF NOT EXISTS postgis;

-- ---------------------------------------------------------------------------------------------
-- Identity and auth
-- ---------------------------------------------------------------------------------------------

CREATE TABLE users (
    id           uuid PRIMARY KEY DEFAULT uuidv7(),
    phone_e164   text        NOT NULL UNIQUE CHECK (phone_e164 ~ '^\+[1-9][0-9]{7,14}$'),
    display_name text,
    -- NULL until the user picks a language; the app follows the phone's language until then.
    locale       text CHECK (locale IN ('ar', 'en', 'he')),
    status       text        NOT NULL DEFAULT 'ACTIVE' CHECK (status IN ('ACTIVE', 'SUSPENDED', 'DELETED')),
    roles        text[]      NOT NULL DEFAULT '{}' CHECK (roles <@ ARRAY ['CUSTOMER', 'PROVIDER', 'ADMIN']),
    created_at   timestamptz NOT NULL DEFAULT now(),
    updated_at   timestamptz NOT NULL DEFAULT now(),
    deleted_at   timestamptz
);

CREATE TABLE customer_profiles (
    user_id          uuid PRIMARY KEY REFERENCES users (id),
    default_address  text,
    default_location geography(Point, 4326),
    created_at       timestamptz NOT NULL DEFAULT now(),
    updated_at       timestamptz NOT NULL DEFAULT now()
);

CREATE TABLE admin_allowlist (
    phone_e164 text PRIMARY KEY CHECK (phone_e164 ~ '^\+[1-9][0-9]{7,14}$'),
    added_by   uuid REFERENCES users (id),
    added_at   timestamptz NOT NULL DEFAULT now()
);

-- OTP codes are stored only as hashes (SECURITY.md). Rows are purged after 24 hours.
CREATE TABLE otp_challenges (
    id          uuid PRIMARY KEY DEFAULT uuidv7(),
    phone_e164  text        NOT NULL,
    code_hash   text        NOT NULL,
    expires_at  timestamptz NOT NULL,
    attempts    int         NOT NULL DEFAULT 0 CHECK (attempts >= 0),
    consumed_at timestamptz,
    channel     text        NOT NULL DEFAULT 'SMS' CHECK (channel IN ('SMS', 'WHATSAPP')),
    ip_hash     text,
    created_at  timestamptz NOT NULL DEFAULT now()
);
CREATE INDEX otp_challenges_phone_created_idx ON otp_challenges (phone_e164, created_at);

CREATE TABLE sessions (
    id                 uuid PRIMARY KEY DEFAULT uuidv7(),
    user_id            uuid        NOT NULL REFERENCES users (id),
    refresh_token_hash text        NOT NULL UNIQUE,
    device_id          text        NOT NULL,
    app                text        NOT NULL CHECK (app IN ('CUSTOMER', 'PROVIDER', 'ADMIN')),
    expires_at         timestamptz NOT NULL,
    revoked_at         timestamptz,
    rotated_from       uuid REFERENCES sessions (id),
    created_at         timestamptz NOT NULL DEFAULT now()
);
CREATE INDEX sessions_user_idx ON sessions (user_id);

CREATE TABLE devices (
    id           uuid PRIMARY KEY DEFAULT uuidv7(),
    user_id      uuid        NOT NULL REFERENCES users (id),
    app          text        NOT NULL CHECK (app IN ('CUSTOMER', 'PROVIDER', 'ADMIN')),
    platform     text        NOT NULL CHECK (platform IN ('ANDROID', 'IOS', 'DESKTOP')),
    push_token   text UNIQUE,
    app_version  text,
    last_seen_at timestamptz,
    created_at   timestamptz NOT NULL DEFAULT now(),
    updated_at   timestamptz NOT NULL DEFAULT now()
);
CREATE INDEX devices_user_idx ON devices (user_id);

-- ---------------------------------------------------------------------------------------------
-- Catalog and providers
-- ---------------------------------------------------------------------------------------------

CREATE TABLE service_categories (
    id         uuid PRIMARY KEY DEFAULT uuidv7(),
    name_ar    text        NOT NULL,
    name_en    text        NOT NULL,
    name_he    text,
    icon_key   text        NOT NULL,
    sort_order int         NOT NULL DEFAULT 0,
    active     boolean     NOT NULL DEFAULT true,
    created_at timestamptz NOT NULL DEFAULT now(),
    updated_at timestamptz NOT NULL DEFAULT now(),
    deleted_at timestamptz
);

CREATE TABLE providers (
    id                uuid PRIMARY KEY DEFAULT uuidv7(),
    type              text         NOT NULL CHECK (type IN ('FREELANCER', 'SHOP', 'COMPANY')),
    display_name      text         NOT NULL,
    bio               text,
    years_experience  int CHECK (years_experience >= 0),
    base_location     geography(Point, 4326),
    travel_radius_m   int CHECK (travel_radius_m > 0),
    accepts_emergency boolean      NOT NULL DEFAULT false,
    -- Set explicitly by registration and admin actions: when a provider goes live is a business rule.
    status            text         NOT NULL CHECK (status IN ('ACTIVE', 'BLOCKED', 'SUSPENDED', 'DISABLED')),
    verified_badge    boolean      NOT NULL DEFAULT false,
    rating_avg        numeric(3, 2) CHECK (rating_avg BETWEEN 1 AND 5),
    rating_count      int          NOT NULL DEFAULT 0 CHECK (rating_count >= 0),
    online            boolean      NOT NULL DEFAULT false,
    version           int          NOT NULL DEFAULT 0,
    created_at        timestamptz  NOT NULL DEFAULT now(),
    updated_at        timestamptz  NOT NULL DEFAULT now(),
    deleted_at        timestamptz
);
CREATE INDEX providers_base_location_gist ON providers USING gist (base_location);
CREATE INDEX providers_status_idx ON providers (status);

-- UNIQUE(user_id): a user belongs to at most one provider.
CREATE TABLE provider_members (
    provider_id uuid        NOT NULL REFERENCES providers (id),
    user_id     uuid        NOT NULL UNIQUE REFERENCES users (id),
    role        text        NOT NULL CHECK (role IN ('OWNER', 'WORKER')),
    active      boolean     NOT NULL DEFAULT true,
    created_at  timestamptz NOT NULL DEFAULT now(),
    PRIMARY KEY (provider_id, user_id)
);

CREATE TABLE provider_services (
    provider_id uuid        NOT NULL REFERENCES providers (id),
    category_id uuid        NOT NULL REFERENCES service_categories (id),
    created_at  timestamptz NOT NULL DEFAULT now(),
    PRIMARY KEY (provider_id, category_id)
);

-- weekday: ISO 8601, 1 = Monday ... 7 = Sunday. Times are local (Asia/Amman).
CREATE TABLE provider_working_hours (
    id          uuid PRIMARY KEY DEFAULT uuidv7(),
    provider_id uuid        NOT NULL REFERENCES providers (id),
    weekday     smallint    NOT NULL CHECK (weekday BETWEEN 1 AND 7),
    opens_at    time        NOT NULL,
    closes_at   time        NOT NULL,
    created_at  timestamptz NOT NULL DEFAULT now(),
    CHECK (closes_at > opens_at)
);
CREATE INDEX provider_working_hours_provider_idx ON provider_working_hours (provider_id, weekday);

CREATE TABLE provider_time_off (
    id          uuid PRIMARY KEY DEFAULT uuidv7(),
    provider_id uuid        NOT NULL REFERENCES providers (id),
    starts_at   timestamptz NOT NULL,
    ends_at     timestamptz NOT NULL,
    reason      text,
    created_at  timestamptz NOT NULL DEFAULT now(),
    CHECK (ends_at > starts_at)
);
CREATE INDEX provider_time_off_provider_idx ON provider_time_off (provider_id, starts_at);

-- ---------------------------------------------------------------------------------------------
-- Jobs (REQUIREMENTS.md §6). Jobs and their history are never deleted.
-- ---------------------------------------------------------------------------------------------

CREATE TABLE jobs (
    id                         uuid PRIMARY KEY DEFAULT uuidv7(),
    public_code                text        NOT NULL UNIQUE,
    customer_id                uuid        NOT NULL REFERENCES users (id),
    provider_id                uuid REFERENCES providers (id),
    assigned_worker_id         uuid REFERENCES users (id),
    category_id                uuid        NOT NULL REFERENCES service_categories (id),
    -- References intakes(id) once the intake feature adds that table.
    intake_id                  uuid,
    address_text               text,
    location                   geography(Point, 4326),
    description                text,
    status                     text        NOT NULL CHECK (status IN (
        'AI_INTAKE', 'REQUESTED', 'NEGOTIATING', 'SCHEDULED', 'WORKER_ASSIGNED', 'ON_THE_WAY', 'ARRIVED',
        'QUOTE_SENT', 'IN_PROGRESS', 'COMPLETED', 'PAID', 'DECLINED', 'EXPIRED', 'CANCELLED_BY_CUSTOMER',
        'CANCELLED_BY_PROVIDER', 'CUSTOMER_NOT_HOME', 'PROVIDER_NO_SHOW', 'QUOTE_REJECTED', 'DISPUTED'
    )),
    scheduled_start            timestamptz,
    visit_fee_fils             bigint CHECK (visit_fee_fils >= 0),
    repair_fils                bigint CHECK (repair_fils >= 0),
    total_fils                 bigint CHECK (total_fils >= 0),
    commission_bp              int CHECK (commission_bp BETWEEN 0 AND 10000),
    commission_fils            bigint CHECK (commission_fils >= 0),
    discount_fils              bigint      NOT NULL DEFAULT 0 CHECK (discount_fils >= 0),
    customer_owed_fils_applied bigint      NOT NULL DEFAULT 0 CHECK (customer_owed_fils_applied >= 0),
    arrived_at                 timestamptz,
    version                    int         NOT NULL DEFAULT 0,
    created_at                 timestamptz NOT NULL DEFAULT now(),
    updated_at                 timestamptz NOT NULL DEFAULT now()
);
CREATE INDEX jobs_provider_status_idx ON jobs (provider_id, status);
CREATE INDEX jobs_customer_status_idx ON jobs (customer_id, status);
CREATE INDEX jobs_status_scheduled_idx ON jobs (status, scheduled_start);

-- Append-only. occurred_at is the client's time, received_at the server's.
CREATE TABLE job_status_history (
    id              uuid PRIMARY KEY DEFAULT uuidv7(),
    job_id          uuid        NOT NULL REFERENCES jobs (id),
    from_status     text,
    to_status       text        NOT NULL,
    actor_user_id   uuid REFERENCES users (id),
    actor_role      text        NOT NULL CHECK (actor_role IN ('CUSTOMER', 'PROVIDER', 'ADMIN', 'SYSTEM')),
    occurred_at     timestamptz NOT NULL,
    received_at     timestamptz NOT NULL DEFAULT now(),
    location        geography(Point, 4326),
    reason          text,
    idempotency_key text
);
CREATE INDEX job_status_history_job_idx ON job_status_history (job_id, received_at);

-- ---------------------------------------------------------------------------------------------
-- Platform
-- ---------------------------------------------------------------------------------------------

CREATE TABLE platform_settings (
    key        text PRIMARY KEY,
    value      jsonb       NOT NULL,
    updated_by uuid REFERENCES users (id),
    updated_at timestamptz NOT NULL DEFAULT now()
);

-- Every admin action and every money change, with its before and after state.
CREATE TABLE audit_log (
    id            uuid PRIMARY KEY DEFAULT uuidv7(),
    actor_user_id uuid REFERENCES users (id),
    actor_role    text        NOT NULL,
    action        text        NOT NULL,
    entity        text        NOT NULL,
    entity_id     text,
    before        jsonb,
    after         jsonb,
    ip_hash       text,
    at            timestamptz NOT NULL DEFAULT now()
);
CREATE INDEX audit_log_entity_idx ON audit_log (entity, entity_id);
CREATE INDEX audit_log_at_idx ON audit_log (at);

-- Stored responses for Idempotency-Key replays (API.md §1). status_code is NULL while the first
-- request is still running. Purged after 7 days.
CREATE TABLE idempotency_keys (
    user_id       uuid        NOT NULL,
    key           uuid        NOT NULL,
    request_hash  text        NOT NULL,
    status_code   int,
    content_type  text,
    response_body bytea,
    created_at    timestamptz NOT NULL DEFAULT now(),
    PRIMARY KEY (user_id, key)
);
CREATE INDEX idempotency_keys_created_idx ON idempotency_keys (created_at);

-- Work for the in-backend scheduler.
CREATE TABLE scheduled_tasks (
    id           uuid PRIMARY KEY DEFAULT uuidv7(),
    kind         text        NOT NULL,
    run_at       timestamptz NOT NULL,
    payload      jsonb       NOT NULL DEFAULT '{}',
    locked_until timestamptz,
    done_at      timestamptz,
    created_at   timestamptz NOT NULL DEFAULT now()
);
CREATE INDEX scheduled_tasks_due_idx ON scheduled_tasks (run_at) WHERE done_at IS NULL;
