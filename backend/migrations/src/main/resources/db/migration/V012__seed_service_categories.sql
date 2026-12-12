-- V012: the launch service categories, home services only (owner decision of 2026-12-05: no car
-- mechanic). Fixed IDs so every environment agrees; admins can rename, reorder or deactivate them later.
INSERT INTO service_categories (id, name_ar, name_en, icon_key, sort_order) VALUES
    ('01938a00-0000-7000-8000-000000000001', 'ثلاجات', 'Fridge', 'fridge', 10),
    ('01938a00-0000-7000-8000-000000000002', 'غسالات', 'Washer', 'washer', 20),
    ('01938a00-0000-7000-8000-000000000003', 'مكيفات', 'AC', 'ac', 30),
    ('01938a00-0000-7000-8000-000000000004', 'سباكة', 'Plumbing', 'plumbing', 40),
    ('01938a00-0000-7000-8000-000000000005', 'كهرباء', 'Electrical', 'electrical', 50);
