-- pgTAP 065: the store opens and closes itself at the hours set on the web.
BEGIN;
CREATE EXTENSION IF NOT EXISTS pgtap WITH SCHEMA extensions;
SET LOCAL search_path = public, extensions;
SELECT plan(17);

INSERT INTO auth.users (instance_id, id, aud, role, email, encrypted_password, email_confirmed_at, created_at, updated_at) VALUES
  ('00000000-0000-0000-0000-000000000000', '65000000-0000-4000-8000-000000000001', 'authenticated', 'authenticated', 'm065-1@test.invalid', 'x', now(), now(), now()),
  ('00000000-0000-0000-0000-000000000000', '65000000-0000-4000-8000-000000000002', 'authenticated', 'authenticated', 'm065-2@test.invalid', 'x', now(), now(), now()),
  ('00000000-0000-0000-0000-000000000000', '65000000-0000-4000-8000-000000000003', 'authenticated', 'authenticated', 'm065-3@test.invalid', 'x', now(), now(), now());
INSERT INTO public.profiles (id, role, display_name, is_active) VALUES
  ('65000000-0000-4000-8000-000000000001', 'manager', 'M065 manager', true),
  ('65000000-0000-4000-8000-000000000002', 'staff', 'M065 staff', true),
  ('65000000-0000-4000-8000-000000000003', 'customer', 'M065 customer', true)
ON CONFLICT (id) DO UPDATE SET role = EXCLUDED.role, is_active = true;

SELECT is(public.parse_store_time('08:00 PM'), '20:00'::time, 'M65-01 reads 08:00 PM');
SELECT is(public.parse_store_time(' 8 pm '), '20:00'::time, 'M65-02 reads 8 pm without minutes');
SELECT is(public.parse_store_time('soon'), NULL::time, 'M65-03 an unreadable time is NULL, not an error');

SELECT ok(public.store_hours_open_at('{"operating_hours":["08:00 AM","08:00 PM"]}', 'Asia/Kolkata', '2026-12-21 10:00+05:30'),
  'M65-04 open during the day');
SELECT ok(NOT public.store_hours_open_at('{"operating_hours":["08:00 AM","08:00 PM"]}', 'Asia/Kolkata', '2026-12-21 20:00+05:30'),
  'M65-05 closed from the closing time');
SELECT ok(public.store_hours_open_at('{"operating_hours":["06:00 PM","02:00 AM"]}', 'Asia/Kolkata', '2026-12-22 01:00+05:30')
      AND NOT public.store_hours_open_at('{"operating_hours":["06:00 PM","02:00 AM"]}', 'Asia/Kolkata', '2026-12-22 03:00+05:30'),
  'M65-06 hours past midnight work');

UPDATE public.store_settings
   SET weekly_hours = jsonb_set(weekly_hours, '{operating_hours}', '["08:00 AM","08:00 PM"]'),
       timezone = 'Asia/Kolkata', auto_open_close = false, store_open = true;
SELECT is(public.apply_store_hours('2026-12-21 21:00+05:30') ->> 'reason', 'automatic hours are off',
  'M65-07 nothing happens while automatic hours are off');

-- Start from a known schedule state: closed before opening time.
UPDATE public.store_settings SET auto_open_close = true;
UPDATE public.store_settings SET auto_hours_last_state = NULL;
SELECT public.apply_store_hours('2026-12-21 07:59+05:30');
SELECT ok(NOT (SELECT store_open FROM public.store_settings), 'M65-08 closed before the opening time');

UPDATE public.store_settings SET store_open = true;  -- staff open early by hand
SELECT public.apply_store_hours('2026-12-21 07:59:30+05:30');
SELECT ok((SELECT store_open FROM public.store_settings), 'M65-09 a manual change holds until the next opening or closing time');

-- The job runs every minute, so it sees the day open before it sees the evening close.
SELECT public.apply_store_hours('2026-12-21 12:00+05:30');
SELECT public.apply_store_hours('2026-12-21 20:00+05:30');
SELECT ok(NOT (SELECT store_open FROM public.store_settings), 'M65-10 closes at the closing time');

UPDATE public.store_settings SET store_open = true;  -- stay open late by hand
SELECT public.apply_store_hours('2026-12-21 21:00+05:30');
SELECT ok((SELECT store_open FROM public.store_settings), 'M65-11 staying open late by hand is kept');

SELECT public.apply_store_hours('2026-12-22 08:00+05:30');
SELECT ok((SELECT store_open FROM public.store_settings), 'M65-12 opens at the opening time');

-- New hours that are closed right now take effect at once.
UPDATE public.store_settings
   SET weekly_hours = jsonb_set(weekly_hours, '{operating_hours}', jsonb_build_array(
         to_char((now() AT TIME ZONE 'Asia/Kolkata') + interval '2 hours', 'HH24:MI'),
         to_char((now() AT TIME ZONE 'Asia/Kolkata') + interval '3 hours', 'HH24:MI')));
SELECT ok(NOT (SELECT store_open FROM public.store_settings), 'M65-13 saving new hours applies them straight away');

SET LOCAL ROLE authenticated;
SET LOCAL request.jwt.claims = '{"sub":"65000000-0000-4000-8000-000000000003","role":"authenticated"}';
SELECT throws_ok($$SELECT public.set_store_auto_hours(false)$$, '42501', NULL, 'M65-14 a customer cannot change it');
SELECT throws_ok($$SELECT public.apply_store_hours()$$, '42501', NULL, 'M65-15 nor run the schedule');

SET LOCAL request.jwt.claims = '{"sub":"65000000-0000-4000-8000-000000000002","role":"authenticated"}';
SELECT is((public.staff_store_status() ->> 'auto_open_close')::boolean, true, 'M65-16 staff see that hours are automatic');

SET LOCAL request.jwt.claims = '{"sub":"65000000-0000-4000-8000-000000000001","role":"authenticated"}';
SELECT is((public.set_store_auto_hours(false) ->> 'auto_open_close')::boolean, false, 'M65-17 a manager can turn it off');
RESET ROLE;

SELECT * FROM finish();
ROLLBACK;
