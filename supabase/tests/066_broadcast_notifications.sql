-- pgTAP 066: store announcements typed on the web reach every customer device.
BEGIN;
CREATE EXTENSION IF NOT EXISTS pgtap WITH SCHEMA extensions;
SET LOCAL search_path = public, extensions;
SELECT plan(13);

INSERT INTO auth.users (instance_id, id, aud, role, email, encrypted_password, email_confirmed_at, created_at, updated_at) VALUES
  ('00000000-0000-0000-0000-000000000000', '66000000-0000-4000-8000-000000000001', 'authenticated', 'authenticated', 'm066-1@test.invalid', 'x', now(), now(), now()),
  ('00000000-0000-0000-0000-000000000000', '66000000-0000-4000-8000-000000000002', 'authenticated', 'authenticated', 'm066-2@test.invalid', 'x', now(), now(), now()),
  ('00000000-0000-0000-0000-000000000000', '66000000-0000-4000-8000-000000000003', 'authenticated', 'authenticated', 'm066-3@test.invalid', 'x', now(), now(), now()),
  ('00000000-0000-0000-0000-000000000000', '66000000-0000-4000-8000-000000000004', 'authenticated', 'authenticated', 'm066-4@test.invalid', 'x', now(), now(), now());
INSERT INTO public.profiles (id, role, display_name, is_active) VALUES
  ('66000000-0000-4000-8000-000000000001', 'manager', 'M066 manager', true),
  ('66000000-0000-4000-8000-000000000002', 'customer', 'M066 customer', true),
  ('66000000-0000-4000-8000-000000000003', 'staff', 'M066 staff', true),
  ('66000000-0000-4000-8000-000000000004', 'delivery', 'M066 rider', true)
ON CONFLICT (id) DO UPDATE SET role = EXCLUDED.role, is_active = true;
DELETE FROM public.broadcast_notifications;

SET LOCAL ROLE authenticated;
SET LOCAL request.jwt.claims = '{"sub":"66000000-0000-4000-8000-000000000002","role":"authenticated"}';
SELECT throws_ok($$SELECT public.send_broadcast_notification('Hi', 'Sale today')$$, '42501', NULL,
  'M66-01 a customer cannot send an announcement');

SET LOCAL request.jwt.claims = '{"sub":"66000000-0000-4000-8000-000000000001","role":"authenticated"}';
SELECT is(public.send_broadcast_notification('  ', 'Sale today') ->> 'error', 'INVALID_TITLE', 'M66-02 a title is required');
SELECT is(public.send_broadcast_notification('Diwali sale', repeat('x', 241)) ->> 'error', 'INVALID_BODY', 'M66-03 the message is limited to 240 characters');
SELECT is(public.send_broadcast_notification(' Diwali sale ', 'Sweets 10% off today') ->> 'success', 'true', 'M66-04 a manager can send one');
SELECT is(public.send_broadcast_notification('Again', 'Twice') ->> 'error', 'TOO_SOON', 'M66-05 a second one within 2 minutes is refused');
SELECT is(jsonb_array_length(public.list_broadcast_notifications() -> 'items'), 1, 'M66-06 the manager sees the history');

SET LOCAL request.jwt.claims = '{"sub":"66000000-0000-4000-8000-000000000002","role":"authenticated"}';
SELECT is((SELECT count(*)::int FROM public.broadcast_notifications), 0, 'M66-07 a customer cannot read the history');
RESET ROLE;

SELECT is((SELECT concat_ws('|', q.audience, q.user_id IS NULL, q.title, q.data ->> 'channel')
             FROM public.push_queue q JOIN public.broadcast_notifications b ON b.push_queue_id = q.id),
  'customer|t|Diwali sale|announcements', 'M66-08 it is queued once for every customer device, trimmed');
SELECT is((SELECT count(*)::int FROM public.broadcast_notifications), 1, 'M66-09 refused attempts leave no history');

-- Store staff may send as well; riders may not.
UPDATE public.broadcast_notifications SET created_at = now() - interval '3 minutes';
SET LOCAL ROLE authenticated;
SET LOCAL request.jwt.claims = '{"sub":"66000000-0000-4000-8000-000000000004","role":"authenticated"}';
SELECT throws_ok($$SELECT public.send_broadcast_notification('Hi', 'Sale today')$$, '42501', NULL,
  'M66-10 a rider cannot send an announcement');
SELECT throws_ok($$SELECT public.list_broadcast_notifications()$$, '42501', NULL, 'M66-11 a rider cannot read the history');
SET LOCAL request.jwt.claims = '{"sub":"66000000-0000-4000-8000-000000000003","role":"authenticated"}';
SELECT is(public.send_broadcast_notification('Fresh stock', 'New vegetables today') ->> 'success', 'true', 'M66-12 store staff can send one');
SELECT is(jsonb_array_length(public.list_broadcast_notifications() -> 'items'), 2, 'M66-13 store staff see the history');
RESET ROLE;

SELECT * FROM finish();
ROLLBACK;
