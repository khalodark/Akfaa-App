-- V002: default platform settings (DATABASE.md `platform_settings`, REQUIREMENTS.md §6–7).
-- Admins change them later; every change is audited.
--
-- Not seeded, because no value has been approved yet:
--   * visit_fee_fils: the platform visit fee. An admin must set it before bookings open.
--   * min_app_version per app: set before the first release.
INSERT INTO platform_settings (key, value) VALUES
    ('commission_bp', '2000'),               -- 20% of visit fee + repair amount
    ('cancel_cutoff_min', '120'),            -- no cancellation within 2 hours of the visit
    ('late_threshold_min', '30'),            -- late check and no-show report after 30 minutes
    ('not_home_wait_min', '15'),             -- provider waits 15 minutes before "customer not home"
    ('commission_due_days', '3'),            -- commission due within 3 days, then blocked
    ('no_show_suspend_count', '3'),          -- auto-suspension after 3 provider no-shows ...
    ('no_show_suspend_window_days', '30'),   -- ... within 30 days
    ('search_radius_m', '10000'),            -- default discovery radius
    ('arrival_radius_m', '150');             -- GPS distance that counts as "at the address"
