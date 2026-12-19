-- Local development seed: three demo providers near the customer app's fixed search point in Amman
-- (31.9539, 35.9106), each with an owner who can sign in to the provider app (code 123456 in demo mode).
-- NOT a migration: never run it on staging or production. Safe to run again; it resets only these rows.
-- Run: docker exec -i akfaaapp-postgres psql -U akfaa -d akfaa < docker/dev-seed.sql
-- No jobs or ratings: a rating needs a finished job, and jobs are made by booking in the app.

BEGIN;

-- Owners (provider app sign-in). The numbers are made up for local use.
INSERT INTO users (id, phone_e164, display_name, locale, roles, terms_accepted_at) VALUES
    ('01938a00-0000-7000-8000-00000000d001', '+962790000101', 'Demo Ahmad', 'ar', '{PROVIDER}', now()),
    ('01938a00-0000-7000-8000-00000000d002', '+962790000102', 'Demo Sami', 'ar', '{PROVIDER}', now()),
    ('01938a00-0000-7000-8000-00000000d003', '+962790000103', 'Demo Lina', 'en', '{PROVIDER}', now())
ON CONFLICT (id) DO NOTHING;

-- Providers: active, approved, with a base point and travel radius (ST_MakePoint takes lng, lat).
INSERT INTO providers (id, type, display_name, bio, years_experience, base_location, travel_radius_m, status, verified_badge, online) VALUES
    ('01938a00-0000-7000-8000-00000000e001', 'FREELANCER', 'Demo – Ahmad Fridge Repair',
     'Demo provider for local testing. Fridges and washers, same-day visits.', 8,
     ST_SetSRID(ST_MakePoint(35.9180, 31.9610), 4326)::geography, 15000, 'ACTIVE', true, true),
    ('01938a00-0000-7000-8000-00000000e002', 'SHOP', 'Demo – Sami Cooling Shop',
     'Demo provider for local testing. Air conditioners and fridges.', 12,
     ST_SetSRID(ST_MakePoint(35.8890, 31.9620), 4326)::geography, 20000, 'ACTIVE', false, false),
    ('01938a00-0000-7000-8000-00000000e003', 'COMPANY', 'Demo – Lina Home Services Co.',
     'Demo provider for local testing. Plumbing, electrical and washers.', 5,
     ST_SetSRID(ST_MakePoint(35.9300, 31.9400), 4326)::geography, 25000, 'ACTIVE', true, true)
ON CONFLICT (id) DO NOTHING;

INSERT INTO provider_members (provider_id, user_id, role) VALUES
    ('01938a00-0000-7000-8000-00000000e001', '01938a00-0000-7000-8000-00000000d001', 'OWNER'),
    ('01938a00-0000-7000-8000-00000000e002', '01938a00-0000-7000-8000-00000000d002', 'OWNER'),
    ('01938a00-0000-7000-8000-00000000e003', '01938a00-0000-7000-8000-00000000d003', 'OWNER')
ON CONFLICT DO NOTHING;

-- Services (V012 category IDs: 1 Fridge, 2 Washer, 3 AC, 4 Plumbing, 5 Electrical).
DELETE FROM provider_services WHERE provider_id IN
    ('01938a00-0000-7000-8000-00000000e001', '01938a00-0000-7000-8000-00000000e002', '01938a00-0000-7000-8000-00000000e003');
INSERT INTO provider_services (provider_id, category_id) VALUES
    ('01938a00-0000-7000-8000-00000000e001', '01938a00-0000-7000-8000-000000000001'),
    ('01938a00-0000-7000-8000-00000000e001', '01938a00-0000-7000-8000-000000000002'),
    ('01938a00-0000-7000-8000-00000000e002', '01938a00-0000-7000-8000-000000000003'),
    ('01938a00-0000-7000-8000-00000000e002', '01938a00-0000-7000-8000-000000000001'),
    ('01938a00-0000-7000-8000-00000000e003', '01938a00-0000-7000-8000-000000000004'),
    ('01938a00-0000-7000-8000-00000000e003', '01938a00-0000-7000-8000-000000000005'),
    ('01938a00-0000-7000-8000-00000000e003', '01938a00-0000-7000-8000-000000000002');

-- Working hours, ISO weekdays (1 = Monday … 6 = Saturday, 7 = Sunday), Jordan time.
DELETE FROM provider_working_hours WHERE provider_id IN
    ('01938a00-0000-7000-8000-00000000e001', '01938a00-0000-7000-8000-00000000e002', '01938a00-0000-7000-8000-00000000e003');
-- Ahmad: Saturday to Thursday, 09:00–18:00.
INSERT INTO provider_working_hours (provider_id, weekday, opens_at, closes_at)
SELECT '01938a00-0000-7000-8000-00000000e001', d, '09:00', '18:00' FROM unnest(ARRAY[1, 2, 3, 4, 6, 7]) AS d;
-- Sami's shop: every day, 10:00–22:00.
INSERT INTO provider_working_hours (provider_id, weekday, opens_at, closes_at)
SELECT '01938a00-0000-7000-8000-00000000e002', d, '10:00', '22:00' FROM generate_series(1, 7) AS d;
-- Lina's company: Sunday to Thursday, 08:00–16:00.
INSERT INTO provider_working_hours (provider_id, weekday, opens_at, closes_at)
SELECT '01938a00-0000-7000-8000-00000000e003', d, '08:00', '16:00' FROM unnest(ARRAY[1, 2, 3, 4, 7]) AS d;

COMMIT;
