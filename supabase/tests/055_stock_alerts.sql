-- pgTAP test: stock alerts — owner-only rows, duplicate subscribe is a no-op, a
-- customer cannot forge another customer's alert, and the first restock consumes the
-- alert into exactly one push per waiting customer.
BEGIN;
-- pgTAP is not installed on this project; create it inside the transaction so the
-- trailing ROLLBACK leaves the database exactly as it was.
CREATE EXTENSION IF NOT EXISTS pgtap WITH SCHEMA extensions;
SET LOCAL search_path = public, extensions;
SELECT plan(9);

INSERT INTO auth.users (instance_id, id, aud, role, email, encrypted_password, email_confirmed_at, created_at, updated_at)
VALUES ('00000000-0000-0000-0000-000000000000',
        'e1e1e1e1-0000-0000-0000-000000000001',
        'authenticated', 'authenticated', 'stock-a@test.invalid', 'x', now(), now(), now()),
       ('00000000-0000-0000-0000-000000000000',
        'e1e1e1e1-0000-0000-0000-000000000002',
        'authenticated', 'authenticated', 'stock-b@test.invalid', 'x', now(), now(), now());

INSERT INTO public.profiles (id, role, display_name)
VALUES ('e1e1e1e1-0000-0000-0000-000000000001', 'customer', 'Stock A'),
       ('e1e1e1e1-0000-0000-0000-000000000002', 'customer', 'Stock B')
ON CONFLICT (id) DO UPDATE SET role = EXCLUDED.role;

INSERT INTO public.products (
  id, sku, name, quantity_type, price_paise, price_basis_qty, unit_label,
  step_qty, min_qty, stock_qty, active, available
) VALUES (
  'a1a1a1a1-0000-0000-0000-000000000001', 'STOCK-ALERT-TEST-1', 'Alert Test Atta',
  'PACKED', 4000, 1, 'pack', 1, 1, 0, true, true
)
ON CONFLICT (sku) DO UPDATE
  SET stock_qty = 0, min_qty = 1, active = true, available = true;

-- Act as customer A on the authenticated role so RLS applies.
SET LOCAL ROLE authenticated;
SET LOCAL request.jwt.claim.sub = 'e1e1e1e1-0000-0000-0000-000000000001';
SET LOCAL request.jwt.claims = '{"sub":"e1e1e1e1-0000-0000-0000-000000000001","role":"authenticated"}';

-- 1. A can subscribe for themselves.
SELECT lives_ok(
  $sql$INSERT INTO public.stock_alerts (user_id, product_id)
       VALUES ('e1e1e1e1-0000-0000-0000-000000000001', 'a1a1a1a1-0000-0000-0000-000000000001')
       ON CONFLICT DO NOTHING$sql$,
  'customer can ask to be notified');

-- 2. Subscribing twice is a no-op (the app sends resolution=ignore-duplicates).
SELECT lives_ok(
  $sql$INSERT INTO public.stock_alerts (user_id, product_id)
       VALUES ('e1e1e1e1-0000-0000-0000-000000000001', 'a1a1a1a1-0000-0000-0000-000000000001')
       ON CONFLICT DO NOTHING$sql$,
  'asking twice changes nothing');

SELECT is(
  (SELECT count(*) FROM public.stock_alerts
   WHERE user_id = 'e1e1e1e1-0000-0000-0000-000000000001'),
  1::bigint,
  'exactly one alert row exists');

-- 3. Customer B cannot read A's alert.
SET LOCAL request.jwt.claim.sub = 'e1e1e1e1-0000-0000-0000-000000000002';
SET LOCAL request.jwt.claims = '{"sub":"e1e1e1e1-0000-0000-0000-000000000002","role":"authenticated"}';
SELECT is(
  (SELECT count(*) FROM public.stock_alerts),
  0::bigint,
  'another customer cannot see the alert');

-- 4. Customer B cannot insert an alert that belongs to A.
SELECT throws_ok(
  $sql$INSERT INTO public.stock_alerts (user_id, product_id)
       VALUES ('e1e1e1e1-0000-0000-0000-000000000001', 'a1a1a1a1-0000-0000-0000-000000000001')
       ON CONFLICT DO NOTHING$sql$,
  '42501',
  NULL,
  'a customer cannot write an alert for somebody else');

-- 5. Restocking consumes A's alert and queues exactly one customer push.
RESET ROLE;
UPDATE public.products
   SET stock_qty = 5
 WHERE id = 'a1a1a1a1-0000-0000-0000-000000000001';

SELECT is(
  (SELECT count(*) FROM public.stock_alerts
   WHERE product_id = 'a1a1a1a1-0000-0000-0000-000000000001'),
  0::bigint,
  'the answered alert is deleted so a later restock can notify again');

SELECT is(
  (SELECT count(*) FROM public.push_queue
   WHERE user_id = 'e1e1e1e1-0000-0000-0000-000000000001'
     AND data->>'type' = 'stock_alert'
     AND data->>'product_id' = 'a1a1a1a1-0000-0000-0000-000000000001'),
  1::bigint,
  'the waiting customer gets one restock push');

-- 6. A later stock change while already buyable must not notify again.
UPDATE public.products
   SET stock_qty = 6
 WHERE id = 'a1a1a1a1-0000-0000-0000-000000000001';
SELECT is(
  (SELECT count(*) FROM public.push_queue
   WHERE data->>'type' = 'stock_alert'
     AND data->>'product_id' = 'a1a1a1a1-0000-0000-0000-000000000001'),
  1::bigint,
  'a stock change while already buyable adds no second push');

-- 7. A buyable product cannot be subscribed to at all (migration 20261208000002).
SET LOCAL ROLE authenticated;
SET LOCAL request.jwt.claim.sub = 'e1e1e1e1-0000-0000-0000-000000000001';
SET LOCAL request.jwt.claims = '{"sub":"e1e1e1e1-0000-0000-0000-000000000001","role":"authenticated"}';
SELECT throws_ok(
  $sql$INSERT INTO public.stock_alerts (user_id, product_id)
       VALUES ('e1e1e1e1-0000-0000-0000-000000000001', 'a1a1a1a1-0000-0000-0000-000000000001')
       ON CONFLICT DO NOTHING$sql$,
  'P0001',
  'PRODUCT_IN_STOCK',
  'a product already in stock cannot be subscribed to');

SELECT * FROM finish();
ROLLBACK;
