-- pgTAP 062: coupons stay consistent from quote to order, removal and bill.
BEGIN;
CREATE EXTENSION IF NOT EXISTS pgtap WITH SCHEMA extensions;
SET LOCAL search_path = public, extensions;
SELECT plan(9);

DELETE FROM public.service_areas;
DELETE FROM public.delivery_windows;

INSERT INTO auth.users (instance_id, id, aud, role, email, encrypted_password, email_confirmed_at, created_at, updated_at) VALUES
  ('00000000-0000-0000-0000-000000000000', '62000000-0000-4000-8000-000000000001', 'authenticated', 'authenticated', 'm062-a@test.invalid', 'x', now(), now(), now()),
  ('00000000-0000-0000-0000-000000000000', '62000000-0000-4000-8000-000000000003', 'authenticated', 'authenticated', 'm062-staff@test.invalid', 'x', now(), now(), now());
INSERT INTO public.profiles (id, role, display_name, is_active) VALUES
  ('62000000-0000-4000-8000-000000000001', 'customer', 'Q062 Customer', true),
  ('62000000-0000-4000-8000-000000000003', 'staff', 'Q062 Staff', true)
ON CONFLICT (id) DO UPDATE SET role = EXCLUDED.role, is_active = true;

INSERT INTO public.products (id, sku, name, quantity_type, price_paise, price_basis_qty, unit_label, step_qty, min_qty, stock_qty, active, available) VALUES
  ('62000000-0000-4000-8000-0000000000a1', 'Q062-P1', 'Q062 One', 'PACKED', 10000, 1, 'pack', 1, 1, 50, true, true),
  ('62000000-0000-4000-8000-0000000000a2', 'Q062-P2', 'Q062 Two', 'PACKED', 20000, 1, 'pack', 1, 1, 50, true, true);

INSERT INTO public.service_areas (kind, value, name, active, priority, delivery_fee_paise, delivery_charge_threshold_paise, boundary)
VALUES ('neighbourhood', 'QA062-ZONE', 'QA 062 Zone', true, 10, 5000, 100000,
  extensions.ST_GeomFromGeoJSON('{"type":"Polygon","coordinates":[[[77.0,12.8],[78.0,12.8],[78.0,13.2],[77.0,13.2],[77.0,12.8]]]}'));

UPDATE public.store_settings SET store_open = true, accept_orders_when_closed = true,
  delivery_fee_paise = 3000, delivery_charge_threshold_paise = 100000, free_delivery_threshold_paise = NULL,
  mid_tier_fee_paise = NULL, max_order_paise = NULL, tax_mode = 'none', tax_rate_bps = 0;

INSERT INTO public.coupons (code, description, discount_type, discount_value, min_order_paise, usage_limit, times_used, active, source) VALUES
  ('Q062SHIP', 'free delivery', 'free_delivery', 0, 0, 1, 0, true, 'manual'),
  ('Q062OLD', 'expired', 'rupees_off', 1000, 0, NULL, 0, true, 'manual'),
  ('Q062BIG', 'needs a big basket', 'rupees_off', 1000, 900000, NULL, 0, true, 'manual');
UPDATE public.coupons SET starts_at = now() - interval '2 days', expires_at = now() - interval '1 day' WHERE code = 'Q062OLD';

CREATE FUNCTION pg_temp.place(p_code text, p_key text) RETURNS jsonb LANGUAGE sql AS $$
  SELECT public.place_order(jsonb_build_object(
    'items', '[{"product_id":"62000000-0000-4000-8000-0000000000a1","qty_base":1},
               {"product_id":"62000000-0000-4000-8000-0000000000a2","qty_base":1}]'::jsonb,
    'address', jsonb_build_object('recipient_name','Q062','phone','9999990062','address_lines','1 Test Road',
                                  'postal_code','122062','lat',12.97,'lng',77.59),
    'payment_method','cod', 'coupon_code', p_code,
    'discount_paise', 999999, 'grand_total_paise', 1), p_key)
$$;

SELECT set_config('request.jwt.claims', '{"sub":"62000000-0000-4000-8000-000000000001","role":"authenticated"}', true);

SELECT is(pg_temp.place('Q062OLD', 'Q062-OLD') ->> 'error', 'INVALID_COUPON', 'C62-01 an expired coupon cannot be ordered with');
SELECT is(pg_temp.place('Q062BIG', 'Q062-BIG') ->> 'error', 'INVALID_COUPON', 'C62-02 nor can one below its minimum spend');

SELECT set_config('q.o1', pg_temp.place('Q062SHIP', 'Q062-SHIP') ->> 'order_id', true);
SELECT set_config('q.again', pg_temp.place('Q062SHIP', 'Q062-SHIP') ->> 'order_id', true);
SELECT is(current_setting('q.again'), current_setting('q.o1'), 'C62-03 a retried order returns the same order');
SELECT is((SELECT times_used FROM public.coupons WHERE code = 'Q062SHIP'), 1, 'C62-04 and spends the coupon once');
SELECT is((SELECT grand_total_paise FROM public.orders WHERE id = current_setting('q.o1')::uuid), 30000::bigint,
  'C62-05 totals are the server''s, whatever the client sends');

SELECT set_config('q.o2', pg_temp.place(NULL, 'Q062-PLAIN') ->> 'order_id', true);
SELECT is((SELECT delivery_fee_paise FROM public.orders WHERE id = current_setting('q.o2')::uuid), 5000::bigint,
  'C62-06 the order is priced with its delivery area fee');

SELECT set_config('request.jwt.claims', '{"sub":"62000000-0000-4000-8000-000000000003","role":"authenticated"}', true);
SELECT public.remove_order_item(o.id, i.id, 'Out of stock')
  FROM public.orders o JOIN public.order_items i ON i.order_id = o.id AND i.sku_snapshot = 'Q062-P1'
 WHERE o.id IN (current_setting('q.o1')::uuid, current_setting('q.o2')::uuid);

SELECT is((SELECT delivery_fee_paise FROM public.orders WHERE id = current_setting('q.o1')::uuid), 0::bigint,
  'C62-07 removing an item keeps a free-delivery coupon''s free delivery');
SELECT is((SELECT delivery_fee_paise FROM public.orders WHERE id = current_setting('q.o2')::uuid), 5000::bigint,
  'C62-08 removing an item keeps the delivery area fee');

SELECT set_config('q.bill', public.issue_bill_for_order(current_setting('q.o1')::uuid)::text, true);
SELECT is((current_setting('q.bill')::jsonb->'bill'->>'grand_total_paise')::bigint, 20000::bigint,
  'C62-09 the bill carries the same total as the order');

SELECT * FROM finish();
ROLLBACK;
