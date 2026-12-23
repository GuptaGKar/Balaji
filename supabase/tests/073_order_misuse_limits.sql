-- pgTAP 073: repeated lines, very long texts, open orders per customer and verified phone.
BEGIN;
CREATE EXTENSION IF NOT EXISTS pgtap WITH SCHEMA extensions;
SET LOCAL search_path = public, extensions;
SELECT plan(24);

DELETE FROM public.service_areas;
DELETE FROM public.delivery_windows;

INSERT INTO auth.users (instance_id, id, aud, role, email, phone, encrypted_password, email_confirmed_at, phone_confirmed_at, created_at, updated_at) VALUES
  ('00000000-0000-0000-0000-000000000000', '73000000-0000-4000-8000-000000000001', 'authenticated', 'authenticated', 'm073-a@test.invalid', NULL, 'x', now(), NULL, now(), now()),
  ('00000000-0000-0000-0000-000000000000', '73000000-0000-4000-8000-000000000002', 'authenticated', 'authenticated', NULL, '919999990073', 'x', NULL, now(), now(), now()),
  ('00000000-0000-0000-0000-000000000000', '73000000-0000-4000-8000-000000000003', 'authenticated', 'authenticated', 'm073-m@test.invalid', NULL, 'x', now(), NULL, now(), now()),
  ('00000000-0000-0000-0000-000000000000', '73000000-0000-4000-8000-000000000004', 'authenticated', 'authenticated', 'm073-s@test.invalid', NULL, 'x', now(), NULL, now(), now());
INSERT INTO public.profiles (id, role, display_name, is_active) VALUES
  ('73000000-0000-4000-8000-000000000001', 'customer', 'Q073 Email', true),
  ('73000000-0000-4000-8000-000000000002', 'customer', 'Q073 Phone', true),
  ('73000000-0000-4000-8000-000000000003', 'manager', 'Q073 Manager', true),
  ('73000000-0000-4000-8000-000000000004', 'staff', 'Q073 Staff', true)
ON CONFLICT (id) DO UPDATE SET role = EXCLUDED.role, is_active = true;
INSERT INTO public.products (id, sku, name, quantity_type, price_paise, price_basis_qty, unit_label, step_qty, min_qty, max_qty, stock_qty, active, available) VALUES
  ('73000000-0000-4000-8000-0000000000a1', 'Q073-P1', 'Q073 One', 'PACKED', 10000, 1, 'pack', 1, 1, 3, 50, true, true);
INSERT INTO public.service_areas (kind, value, name, active, priority, delivery_fee_paise, delivery_charge_threshold_paise, boundary)
VALUES ('neighbourhood', 'QA073-ZONE', 'QA 073 Zone', true, 10, 5000, 100000,
  extensions.ST_GeomFromGeoJSON('{"type":"Polygon","coordinates":[[[77.0,12.8],[78.0,12.8],[78.0,13.2],[77.0,13.2],[77.0,12.8]]]}'));
SELECT is((SELECT max_open_orders IS NULL AND NOT require_verified_phone FROM public.store_settings), true,
  'M73-01 both order rules are off until a manager turns them on');
UPDATE public.store_settings SET store_open = true, accept_orders_when_closed = true, max_order_paise = NULL;

CREATE FUNCTION pg_temp.place(p_key text, p_lines integer DEFAULT 1, p_note text DEFAULT NULL, p_street text DEFAULT '1 Test Road')
RETURNS jsonb LANGUAGE sql AS $$
  SELECT public.place_order(jsonb_build_object(
    'items', (SELECT jsonb_agg('{"product_id":"73000000-0000-4000-8000-0000000000a1","qty_base":2}'::jsonb) FROM generate_series(1, p_lines)),
    'address', jsonb_build_object('recipient_name','Q073','phone','9999990073','address_lines',p_street,
                                  'postal_code','122073','lat',12.97,'lng',77.59),
    'payment_method','cod', 'customer_note', p_note), p_key)
$$;
CREATE FUNCTION pg_temp.sign_in(p_n integer) RETURNS void LANGUAGE sql AS $$
  SELECT set_config('request.jwt.claims', format('{"sub":"73000000-0000-4000-8000-00000000000%s","role":"authenticated"}', p_n), true)
$$;

-- Always on
SELECT pg_temp.sign_in(1);
SELECT is(pg_temp.place('K73-dup', 2) ->> 'error', 'DUPLICATE_ITEM', 'M73-02 the same product twice is refused');
SELECT is((SELECT stock_qty FROM public.products WHERE sku = 'Q073-P1'), 50::bigint, 'M73-03 and no stock is taken');
SELECT is(pg_temp.place('K73-note', 1, repeat('x', 1001)) ->> 'error', 'VALIDATION_FAILED', 'M73-04 a note over 1,000 letters is refused');
SELECT is(pg_temp.place('K73-addr', 1, NULL, repeat('x', 5000)) ->> 'error', 'VALIDATION_FAILED', 'M73-05 so is a huge address');
SELECT ok(pg_temp.place('K73-1', 1, repeat('x', 1000)) ? 'order_id', 'M73-06 a note of exactly 1,000 letters is fine');
SELECT throws_ok($$ SELECT public.create_product_request('Q073', NULL, repeat('x', 1001), NULL) $$, '23514', NULL, 'M73-07 a request note has a limit');
SELECT throws_ok($$ UPDATE public.profiles SET display_name = repeat('x', 201) WHERE id = '73000000-0000-4000-8000-000000000001' $$, '23514', NULL, 'M73-08 so does a name');
SELECT ok(public.create_product_request('Q073', '2 packs', repeat('x', 500), NULL) ? 'request_id', 'M73-09 the longest note the app allows is fine');

-- Off: any number of open orders, no phone needed
SELECT ok(pg_temp.place('K73-2') ? 'order_id' AND pg_temp.place('K73-3') ? 'order_id' AND pg_temp.place('K73-4') ? 'order_id',
  'M73-10 with the rules off nothing changes');

-- Who may change the rules
SELECT is(public.save_order_rules(3, true) ->> 'error', 'FORBIDDEN', 'M73-11 a customer cannot change the rules');
SELECT pg_temp.sign_in(4);
SELECT is(public.save_order_rules(3, true) ->> 'error', 'FORBIDDEN', 'M73-12 nor can staff');
SELECT pg_temp.sign_in(3);
SELECT is(public.save_order_rules(0, true) ->> 'error', 'VALIDATION_FAILED', 'M73-13 a limit of 0 is refused');
SELECT is(public.save_order_rules(3, false) ->> 'success', 'true', 'M73-14 a manager sets 3 open orders');
SELECT ok(NOT has_function_privilege('anon', 'public.save_order_rules(integer,boolean)', 'EXECUTE'), 'M73-15 strangers cannot call it');

-- Open orders
SELECT pg_temp.sign_in(1);
SELECT is(pg_temp.place('K73-5') ->> 'error', 'TOO_MANY_OPEN_ORDERS', 'M73-16 a customer with 4 open orders cannot place a fifth');
SELECT is(pg_temp.place('K73-4') ->> 'order_id', (SELECT id::text FROM public.orders WHERE idempotency_key = 'K73-4'),
  'M73-17 a retry of an accepted order still returns that order');
SELECT public.cancel_my_order(id, NULL) FROM public.orders WHERE idempotency_key IN ('K73-3', 'K73-4');
SELECT ok(pg_temp.place('K73-6') ? 'order_id', 'M73-18 after two are cancelled the customer can order again');
SELECT is(pg_temp.place('K73-7') ->> 'error', 'TOO_MANY_OPEN_ORDERS', 'M73-19 up to the limit');
SELECT pg_temp.sign_in(2);
SELECT ok(pg_temp.place('K73-8') ? 'order_id', 'M73-20 another customer is not affected');

-- Verified phone
SELECT pg_temp.sign_in(3);
SELECT is(public.save_order_rules(NULL, true) ->> 'success', 'true', 'M73-21 a manager removes the limit and asks for a verified phone');
SELECT pg_temp.sign_in(1);
SELECT is(pg_temp.place('K73-9') ->> 'error', 'PHONE_NOT_VERIFIED', 'M73-22 an email-only account cannot order');
SELECT pg_temp.sign_in(2);
SELECT ok(pg_temp.place('K73-10') ? 'order_id', 'M73-23 a customer with a verified phone can');
SELECT is((SELECT count(*) FROM public.orders WHERE customer_id = '73000000-0000-4000-8000-000000000002'), 2::bigint, 'M73-24 and both orders are there');

SELECT * FROM finish();
ROLLBACK;
