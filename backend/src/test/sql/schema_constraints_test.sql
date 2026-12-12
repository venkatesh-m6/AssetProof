-- Database constraint tests (Phase 2). Run against a freshly migrated database:
--   psql -d assetproof_test -v ON_ERROR_STOP=1 -f schema_constraints_test.sql
-- Each negative case must raise an error; the DO blocks turn "no error" into a failure.
BEGIN;

INSERT INTO organisations (id, name, country, timezone) VALUES
  ('00000000-0000-0000-0000-0000000000a1', 'Org A', 'India', 'Asia/Kolkata'),
  ('00000000-0000-0000-0000-0000000000b1', 'Org B', 'India', 'Asia/Kolkata');
INSERT INTO locations (id, organisation_id, name, country) VALUES
  ('00000000-0000-0000-0000-0000000000a2', '00000000-0000-0000-0000-0000000000a1', 'Campus A', 'India'),
  ('00000000-0000-0000-0000-0000000000b2', '00000000-0000-0000-0000-0000000000b1', 'Campus B', 'India');
INSERT INTO users (id, organisation_id, full_name, email, password_hash, role, status) VALUES
  ('00000000-0000-0000-0000-0000000000a3', '00000000-0000-0000-0000-0000000000a1', 'Admin A', 'a@x.com', 'h', 'ADMIN', 'ACTIVE'),
  ('00000000-0000-0000-0000-0000000000b3', '00000000-0000-0000-0000-0000000000b1', 'Admin B', 'b@x.com', 'h', 'ADMIN', 'ACTIVE');
INSERT INTO assets (id, organisation_id, location_id, asset_code, name, category) VALUES
  ('00000000-0000-0000-0000-0000000000a4', '00000000-0000-0000-0000-0000000000a1', '00000000-0000-0000-0000-0000000000a2', 'GEN-001', 'Generator', 'Power');
-- Same asset code in another organisation is allowed (BR-004 is per organisation)
INSERT INTO assets (id, organisation_id, location_id, asset_code, name, category) VALUES
  ('00000000-0000-0000-0000-0000000000b4', '00000000-0000-0000-0000-0000000000b1', '00000000-0000-0000-0000-0000000000b2', 'GEN-001', 'Generator', 'Power');

CREATE FUNCTION expect_error(sql text, label text) RETURNS void AS $$
BEGIN
  BEGIN
    EXECUTE sql;
  EXCEPTION WHEN others THEN
    RAISE NOTICE 'PASS: % (%)', label, SQLERRM;
    RETURN;
  END;
  RAISE EXCEPTION 'FAIL: % was accepted', label;
END;
$$ LANGUAGE plpgsql;

SELECT expect_error($$INSERT INTO assets (id, organisation_id, location_id, asset_code, name, category)
  VALUES (gen_random_uuid(), '00000000-0000-0000-0000-0000000000a1', '00000000-0000-0000-0000-0000000000a2', 'GEN-001', 'Dup', 'Power')$$,
  'duplicate asset code within organisation');
SELECT expect_error($$INSERT INTO assets (id, organisation_id, location_id, asset_code, name, category)
  VALUES (gen_random_uuid(), '00000000-0000-0000-0000-0000000000a1', '00000000-0000-0000-0000-0000000000b2', 'X-1', 'Cross', 'Power')$$,
  'asset in another organisation''s location');
SELECT expect_error($$INSERT INTO users (id, organisation_id, full_name, email, role, status)
  VALUES (gen_random_uuid(), '00000000-0000-0000-0000-0000000000a1', 'Dup', 'A@X.COM', 'VIEWER', 'INVITED')$$,
  'duplicate email (case-insensitive)');
SELECT expect_error($$INSERT INTO user_locations (user_id, location_id, organisation_id)
  VALUES ('00000000-0000-0000-0000-0000000000a3', '00000000-0000-0000-0000-0000000000b2', '00000000-0000-0000-0000-0000000000a1')$$,
  'user assigned to another organisation''s location');
SELECT expect_error($$UPDATE assets SET status = 'BROKEN' WHERE asset_code = 'GEN-001'$$,
  'invalid asset status value');

INSERT INTO maintenance_schedules (id, organisation_id, asset_id, name, frequency_type, interval_value, start_date, next_due_date, timezone, created_by)
VALUES ('00000000-0000-0000-0000-0000000000a5', '00000000-0000-0000-0000-0000000000a1', '00000000-0000-0000-0000-0000000000a4',
        'Monthly service', 'MONTHLY', 1, '2026-01-01', '2026-01-01', 'Asia/Kolkata', '00000000-0000-0000-0000-0000000000a3');

INSERT INTO work_orders (id, organisation_id, location_id, asset_id, schedule_id, scheduled_occurrence_date, source, work_type, title, priority, due_date, status)
VALUES (gen_random_uuid(), '00000000-0000-0000-0000-0000000000a1', '00000000-0000-0000-0000-0000000000a2', '00000000-0000-0000-0000-0000000000a4',
        '00000000-0000-0000-0000-0000000000a5', '2026-01-01', 'SCHEDULED', 'PREVENTIVE_MAINTENANCE', 'Service', 'MEDIUM', '2026-01-01', 'OPEN');

SELECT expect_error($$INSERT INTO work_orders (id, organisation_id, location_id, asset_id, schedule_id, scheduled_occurrence_date, source, work_type, title, priority, due_date, status)
  VALUES (gen_random_uuid(), '00000000-0000-0000-0000-0000000000a1', '00000000-0000-0000-0000-0000000000a2', '00000000-0000-0000-0000-0000000000a4',
          '00000000-0000-0000-0000-0000000000a5', '2026-01-01', 'SCHEDULED', 'PREVENTIVE_MAINTENANCE', 'Service', 'MEDIUM', '2026-01-01', 'OPEN')$$,
  'duplicate work order for the same scheduled occurrence');
SELECT expect_error($$INSERT INTO work_orders (id, organisation_id, location_id, asset_id, source, work_type, title, priority, due_date, status)
  VALUES (gen_random_uuid(), '00000000-0000-0000-0000-0000000000b1', '00000000-0000-0000-0000-0000000000b2', '00000000-0000-0000-0000-0000000000a4',
          'MANUAL', 'REPAIR', 'Cross', 'LOW', '2026-01-01', 'OPEN')$$,
  'work order referencing another organisation''s asset');
SELECT expect_error($$INSERT INTO work_orders (id, organisation_id, location_id, asset_id, source, work_type, title, priority, due_date, status)
  VALUES (gen_random_uuid(), '00000000-0000-0000-0000-0000000000a1', '00000000-0000-0000-0000-0000000000a2', '00000000-0000-0000-0000-0000000000a4',
          'MANUAL', 'REPAIR', 'Bad', 'URGENT', '2026-01-01', 'OPEN')$$,
  'invalid work order priority');
SELECT expect_error($$INSERT INTO work_order_reviews (id, organisation_id, work_order_id, reviewer_id, decision)
  SELECT gen_random_uuid(), organisation_id, id, '00000000-0000-0000-0000-0000000000a3', 'RETURNED' FROM work_orders LIMIT 1$$,
  'returned review without a reason');

INSERT INTO audit_logs (id, organisation_id, actor_user_id, action, entity_type, entity_id)
VALUES (gen_random_uuid(), '00000000-0000-0000-0000-0000000000a1', '00000000-0000-0000-0000-0000000000a3', 'TEST', 'ASSET', '00000000-0000-0000-0000-0000000000a4');
SELECT expect_error($$UPDATE audit_logs SET action = 'EDITED'$$, 'editing an audit record');
SELECT expect_error($$DELETE FROM audit_logs$$, 'deleting an audit record');

ROLLBACK;
