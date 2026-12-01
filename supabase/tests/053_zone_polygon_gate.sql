-- pgTAP 053: the admin-drawn delivery-zone polygons are the ONLY deliverability gate.
--
-- Owner decision 2026-12-01 supersedes the 2026-11-02 decision that kept PIN codes as the
-- gate. The contract pinned here is deliberately narrow - 041 already owns zone geometry,
-- fee precedence and the happy path - and every assertion below is about the ways a store
-- can end up with nowhere to deliver:
--
--   1. an address with no map pin, which no polygon can be tested against;
--   2. a pin that is listed for pricing but sits outside every drawn polygon;
--   3. no active polygon at all, which must mean "nowhere", never "everywhere".
--
-- The third one is the regression that matters most. A `WHERE boundary IS NOT NULL` that
-- quietly degrades to "no zones configured, so let everything through" would reopen the
-- store to the whole country, so S53-20 and S53-21 assert the fail-closed behaviour
-- explicitly rather than trusting it.
--
-- Self-contained: fixtures are created inside this transaction and the trailing ROLLBACK
-- undoes them.

BEGIN;

CREATE EXTENSION IF NOT EXISTS pgtap WITH SCHEMA extensions;
SET LOCAL search_path = public, extensions;

SELECT plan(21);

-- ─── Fixtures ────────────────────────────────────────────────────────────────
DELETE FROM public.service_areas;
DELETE FROM public.delivery_windows;

-- A PIN row that exists purely as pricing/lookup data, and one drawn polygon.
-- Inside the polygon: 12.97 N, 77.59 E.   Outside every polygon: 13.50 N, 78.50 E.
INSERT INTO public.service_areas (kind, value, active, delivery_fee_paise)
VALUES ('pincode', '900001', true, 1500);

INSERT INTO public.service_areas (kind, value, name, active, priority, delivery_fee_paise, boundary)
VALUES ('neighbourhood', 'QA53-ZONE', 'QA53 belt', true, 10, 700,
        extensions.ST_GeomFromText(
          'POLYGON((77.00 12.80, 78.00 12.80, 78.00 13.20, 77.00 13.20, 77.00 12.80))', 4326));

-- A published window far enough out to satisfy the 24-hour lead, so the slot validator can
-- be driven all the way to its area check instead of failing on the calendar first.
UPDATE public.store_settings
SET store_open = true,
    accept_orders_when_closed = true,
    scheduling_min_lead_hours = 24,
    scheduling_max_days_ahead = 7,
    tax_mode = 'none',
    tax_rate_bps = 0,
    online_payment_enabled = false;

INSERT INTO public.delivery_windows (weekday, start_hour, start_minute, duration_minutes, active, note)
VALUES (
  EXTRACT(DOW FROM ((now() AT TIME ZONE 'Asia/Kolkata')::date + 7))::smallint,
  9, 0, 120, true, 'QA53 gate rule'
);

-- The customer, their product, and one address saved before the pin rule existed.
INSERT INTO auth.users (instance_id, id, aud, role, email, encrypted_password, created_at, updated_at)
VALUES ('00000000-0000-0000-0000-000000000000', '05300000-0000-0000-0000-000000000001',
        'authenticated', 'authenticated', 'zone-gate@test.invalid', 'x', now(), now());
INSERT INTO public.profiles (id, role, display_name)
VALUES ('05300000-0000-0000-0000-000000000001', 'customer', 'Zone Gate Test')
ON CONFLICT (id) DO UPDATE SET role = EXCLUDED.role;

INSERT INTO public.products (sku, name, quantity_type, price_paise, price_basis_qty,
                             unit_label, step_qty, min_qty, stock_qty, active, available)
VALUES ('ZONE-GATE-PACK', 'Zone Gate Pack', 'PACKED', 10000, 1, 'pack', 1, 1, 50, true, true)
ON CONFLICT (sku) DO UPDATE SET stock_qty = EXCLUDED.stock_qty;

-- Written straight to the table because it predates the rule: an address the customer never
-- pinned. It is the row S53-19 has to refuse on edit.
INSERT INTO public.addresses (id, customer_id, label, recipient_name, phone, address_lines,
                              city, state, postal_code, lat, lng, is_default)
VALUES ('05300000-0000-0000-0000-0000000000a1', '05300000-0000-0000-0000-000000000001',
        'Legacy', 'Zone Gate Test', '9000000002', '9 Old Road',
        'Test', 'Test', '900001', NULL, NULL, false);

-- ─── The preview never claims deliverability without a pin ───────────────────
SELECT is(
  (SELECT public.check_delivery_availability('900001', NULL, NULL, 10000)->>'deliverable'),
  'false',
  'S53-1 a listed PIN with no coordinates is not deliverable: the polygon cannot be tested');
SELECT is(
  (SELECT public.check_delivery_availability('900001', NULL, NULL, 10000)->>'message'),
  'Set your delivery location on the map to continue.',
  'S53-2 and it says how to fix it rather than naming a zone that was never checked');
SELECT is(
  (SELECT public.check_delivery_availability('900001', NULL, NULL, 10000)->>'pin_configured'),
  'true',
  'S53-3 the PIN row is still read as pricing data, which is why it cannot be the gate');
SELECT is(
  (SELECT public.check_delivery_availability('900001', 0, 0, 10000)->>'deliverable'),
  'false',
  'S53-4 an exact (0,0) fix is treated as "no location", never as a point in the Gulf of Guinea');

-- ─── The slot validator answers the same way ─────────────────────────────────
SELECT has_function('public', 'validate_delivery_slot',
  array['timestamp with time zone', 'text', 'double precision', 'double precision'],
  'S53-5 the slot validator takes coordinates, so it can apply the zone gate');
SELECT hasnt_function('public', 'validate_delivery_slot',
  array['timestamp with time zone', 'text'],
  'S53-6 and the old two-argument candidate is dropped, so PostgREST never sees two');

SELECT is(
  (SELECT (public.validate_delivery_slot(
     (public.get_next_delivery_window() ->> 'window_start')::timestamptz,
     '900001', 12.97, 77.59) ->> 'ok')::boolean),
  true,
  'S53-7 a published window at an in-zone pin is accepted');
SELECT is(
  (SELECT public.validate_delivery_slot(
     (public.get_next_delivery_window() ->> 'window_start')::timestamptz,
     '900001', NULL, NULL) ->> 'reason'),
  'set your delivery location on the map',
  'S53-8 the same window without a pin is refused on the pin, not praised on the calendar');
SELECT is(
  (SELECT public.validate_delivery_slot(
     (public.get_next_delivery_window() ->> 'window_start')::timestamptz,
     '900001', 13.50, 78.50) ->> 'reason'),
  'delivery is not available at this location',
  'S53-9 a listed PIN outside every drawn zone is refused by the polygon');

-- ─── place_order: the gate runs before the cart is touched ───────────────────
SET LOCAL ROLE authenticated;
SET LOCAL request.jwt.claim.sub = '05300000-0000-0000-0000-000000000001';
SET LOCAL request.jwt.claims =
  '{"sub":"05300000-0000-0000-0000-000000000001","role":"authenticated"}';

SELECT is(
  (SELECT public.place_order(jsonb_build_object(
      'items', jsonb_build_array(jsonb_build_object(
        'product_id', (SELECT id FROM public.products WHERE sku = 'ZONE-GATE-PACK'),
        'qty_base', 1)),
      'address', jsonb_build_object(
        'recipient_name', 'Zone Gate Test', 'phone', '9000000001',
        'address_lines', '1 Test Street', 'city', 'Test', 'state', 'Test',
        'postal_code', '900001'),
      'payment_method', 'cod'),
    'zone-053-no-pin')->>'error'),
  'OUT_OF_AREA',
  'S53-10 an address with no map pin is refused, however complete the text is');
SELECT is(
  (SELECT public.place_order(jsonb_build_object(
      'items', jsonb_build_array(jsonb_build_object(
        'product_id', (SELECT id FROM public.products WHERE sku = 'ZONE-GATE-PACK'),
        'qty_base', 1)),
      'address', jsonb_build_object(
        'recipient_name', 'Zone Gate Test', 'phone', '9000000001',
        'address_lines', '1 Test Street', 'city', 'Test', 'state', 'Test',
        'postal_code', '900001'),
      'payment_method', 'cod'),
    'zone-053-no-pin')->>'message'),
  'Set your delivery location on the map to continue.',
  'S53-11 and the message tells the customer to pin the address');
SELECT is(
  (SELECT count(*) FROM public.orders WHERE idempotency_key = 'zone-053-no-pin'),
  0::bigint,
  'S53-12 no order row exists behind the refusal, so nothing half-happens');

SELECT is(
  (SELECT public.place_order(jsonb_build_object(
      'items', jsonb_build_array(jsonb_build_object(
        'product_id', (SELECT id FROM public.products WHERE sku = 'ZONE-GATE-PACK'),
        'qty_base', 1)),
      'address', jsonb_build_object(
        'recipient_name', 'Zone Gate Test', 'phone', '9000000001',
        'address_lines', '1 Test Street', 'city', 'Test', 'state', 'Test',
        'postal_code', '900009', 'lat', 12.97, 'lng', 77.59),
      'payment_method', 'cod'),
    'zone-053-in-zone')->>'error'),
  NULL,
  'S53-13 the same order with a pin inside the drawn polygon is accepted');
SELECT is(
  (SELECT o.address_snapshot->>'lat' FROM public.orders o
    WHERE o.idempotency_key = 'zone-053-in-zone'),
  '12.97',
  'S53-14 and the coordinate that passed the gate is what gets stored on the order');

-- ─── save_my_address: a saved address must carry a pin ───────────────────────
SELECT is(
  (SELECT public.save_my_address(
     NULL, 'Home', 'Zone Gate Test', '9000000001', '1 Test Street', NULL,
     NULL, 'Test', 'Test', '900077', true, NULL, NULL)->>'error'),
  'VALIDATION_FAILED',
  'S53-15 a brand-new address with no map pin is refused');
SELECT is(
  (SELECT public.save_my_address(
     NULL, 'Home', 'Zone Gate Test', '9000000001', '1 Test Street', NULL,
     NULL, 'Test', 'Test', '900077', true, NULL, NULL)->>'message'),
  'Set the exact location on the map to continue.',
  'S53-16 with the wording that tells them to open the map');
SELECT is(
  (SELECT count(*) FROM public.addresses
    WHERE customer_id = '05300000-0000-0000-0000-000000000001' AND postal_code = '900077'),
  0::bigint,
  'S53-17 and no address row is written behind that refusal');

SELECT is(
  (SELECT public.save_my_address(
     NULL, 'Home', 'Zone Gate Test', '9000000001', '1 Test Street', NULL,
     NULL, 'Test', 'Test', '900077', true, 12.97, 77.59)->>'error'),
  NULL,
  'S53-18 the same address once it carries a pin is saved');

SELECT is(
  (SELECT public.save_my_address(
     '05300000-0000-0000-0000-0000000000a1', 'Legacy', 'Zone Gate Test', '9000000001',
     '9 Old Road', NULL, NULL, 'Test', 'Test', '900001', false, NULL, NULL)->>'error'),
  'VALIDATION_FAILED',
  'S53-19 editing an address that never had a pin cannot save it either - it is pinned or it is not');

RESET ROLE;

-- ─── Fail closed: no active polygon means nowhere, not everywhere ────────────
UPDATE public.service_areas SET active = false;

SELECT is(
  (SELECT public.check_delivery_availability('900001', 12.97, 77.59, 10000)->>'deliverable'),
  'false',
  'S53-20 with every zone deactivated an in-zone pin is no longer deliverable');

SET LOCAL ROLE authenticated;
SET LOCAL request.jwt.claim.sub = '05300000-0000-0000-0000-000000000001';
SET LOCAL request.jwt.claims =
  '{"sub":"05300000-0000-0000-0000-000000000001","role":"authenticated"}';

SELECT is(
  (SELECT public.place_order(jsonb_build_object(
      'items', jsonb_build_array(jsonb_build_object(
        'product_id', (SELECT id FROM public.products WHERE sku = 'ZONE-GATE-PACK'),
        'qty_base', 1)),
      'address', jsonb_build_object(
        'recipient_name', 'Zone Gate Test', 'phone', '9000000001',
        'address_lines', '1 Test Street', 'city', 'Test', 'state', 'Test',
        'postal_code', '900001', 'lat', 12.97, 'lng', 77.59),
      'payment_method', 'cod'),
    'zone-053-no-zones')->>'error'),
  'OUT_OF_AREA',
  'S53-21 and so does place_order: a store with no active zone delivers nowhere');

RESET ROLE;

SELECT * FROM finish();

ROLLBACK;
