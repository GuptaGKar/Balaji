-- pgTAP 063: a voided order returns its coupon; item removal recalculates the discount.
BEGIN;
CREATE EXTENSION IF NOT EXISTS pgtap WITH SCHEMA extensions;
SET LOCAL search_path = public, extensions;
SELECT plan(16);

DELETE FROM public.service_areas;
DELETE FROM public.delivery_windows;

INSERT INTO auth.users (instance_id, id, aud, role, email, encrypted_password, email_confirmed_at, created_at, updated_at) VALUES
  ('00000000-0000-0000-0000-000000000000', '63000000-0000-4000-8000-000000000001', 'authenticated', 'authenticated', 'm063-a@test.invalid', 'x', now(), now(), now()),
  ('00000000-0000-0000-0000-000000000000', '63000000-0000-4000-8000-000000000003', 'authenticated', 'authenticated', 'm063-staff@test.invalid', 'x', now(), now(), now());
INSERT INTO public.profiles (id, role, display_name, is_active) VALUES
  ('63000000-0000-4000-8000-000000000001', 'customer', 'Q063 Customer', true),
  ('63000000-0000-4000-8000-000000000003', 'staff', 'Q063 Staff', true)
ON CONFLICT (id) DO UPDATE SET role = EXCLUDED.role, is_active = true;

INSERT INTO public.products (id, sku, name, quantity_type, price_paise, price_basis_qty, unit_label, step_qty, min_qty, stock_qty, active, available) VALUES
  ('63000000-0000-4000-8000-0000000000a1', 'Q063-P1', 'Q063 One', 'PACKED', 10000, 1, 'pack', 1, 1, 50, true, true),
  ('63000000-0000-4000-8000-0000000000a2', 'Q063-P2', 'Q063 Two', 'PACKED', 20000, 1, 'pack', 1, 1, 50, true, true);

INSERT INTO public.service_areas (kind, value, name, active, priority, delivery_fee_paise, delivery_charge_threshold_paise, boundary)
VALUES ('neighbourhood', 'QA063-ZONE', 'QA 063 Zone', true, 10, 5000, 100000,
  extensions.ST_GeomFromGeoJSON('{"type":"Polygon","coordinates":[[[77.0,12.8],[78.0,12.8],[78.0,13.2],[77.0,13.2],[77.0,12.8]]]}'));

UPDATE public.store_settings SET store_open = true, accept_orders_when_closed = true,
  delivery_fee_paise = 3000, delivery_charge_threshold_paise = 100000, free_delivery_threshold_paise = NULL,
  mid_tier_fee_paise = NULL, max_order_paise = NULL, tax_mode = 'none', tax_rate_bps = 0;

INSERT INTO public.coupons (code, description, discount_type, discount_value, min_order_paise, max_discount_paise, usage_limit, active, source, free_item_product_ids, free_item_qty) VALUES
  ('Q063CXL', 'single use', 'rupees_off', 1000, 0, NULL, 1, true, 'manual', '{}', 1),
  ('Q063REJ', 'single use', 'rupees_off', 1000, 0, NULL, 1, true, 'manual', '{}', 1),
  ('Q063LAST', 'single use', 'rupees_off', 1000, 0, NULL, 1, true, 'manual', '{}', 1),
  ('Q063PCT', 'ten percent', 'percent_off', 10, 0, NULL, 1, true, 'manual', '{}', 1),
  ('Q063MIN', 'needs both', 'rupees_off', 1000, 25000, NULL, 1, true, 'manual', '{}', 1),
  ('Q063SHIP', 'free delivery, needs both', 'free_delivery', 0, 25000, NULL, 1, true, 'manual', '{}', 1),
  ('Q063GIFT', 'gift, needs both', 'free_item', 0, 25000, NULL, 1, true, 'manual', '{63000000-0000-4000-8000-0000000000a3}', 1),
  ('Q063ONLY', 'gift, no minimum', 'free_item', 0, 0, NULL, 1, true, 'manual', '{63000000-0000-4000-8000-0000000000a3}', 1);
INSERT INTO public.products (id, sku, name, quantity_type, price_paise, price_basis_qty, unit_label, step_qty, min_qty, stock_qty, active, available) VALUES
  ('63000000-0000-4000-8000-0000000000a3', 'Q063-G', 'Q063 Gift', 'PACKED', 500, 1, 'pack', 1, 1, 50, true, true);

CREATE FUNCTION pg_temp.place(p_code text, p_key text, p_items text DEFAULT 'a1,a2') RETURNS uuid LANGUAGE sql AS $$
  SELECT (public.place_order(jsonb_build_object(
    'items', (SELECT jsonb_agg(jsonb_build_object('product_id', '63000000-0000-4000-8000-0000000000' || s, 'qty_base', 1))
                FROM unnest(string_to_array(p_items, ',')) s),
    'address', jsonb_build_object('recipient_name','Q063','phone','9999990063','address_lines','1 Test Road',
                                  'postal_code','122063','lat',12.97,'lng',77.59),
    'payment_method','cod', 'coupon_code', p_code,
    'free_item_product_id', CASE WHEN p_code IN ('Q063GIFT','Q063ONLY') THEN '63000000-0000-4000-8000-0000000000a3' END
  ), p_key) ->> 'order_id')::uuid
$$;
CREATE FUNCTION pg_temp.used(p_code text) RETURNS integer LANGUAGE sql AS $$
  SELECT times_used FROM public.coupons WHERE code = p_code $$;
CREATE FUNCTION pg_temp.drop_line(p_order text, p_sku text) RETURNS jsonb LANGUAGE sql AS $$
  SELECT public.remove_order_item(order_id, id, 'Out of stock') FROM public.order_items
   WHERE order_id = current_setting(p_order)::uuid AND sku_snapshot = p_sku $$;
CREATE FUNCTION pg_temp.money(p_order text) RETURNS text LANGUAGE sql AS $$
  SELECT concat_ws('/', item_subtotal_paise, discount_paise, delivery_fee_paise, grand_total_paise, coalesce(coupon_code, '-'))
    FROM public.orders WHERE id = current_setting(p_order)::uuid $$;

SELECT set_config('request.jwt.claims', '{"sub":"63000000-0000-4000-8000-000000000001","role":"authenticated"}', true);
SELECT set_config('q.cxl', pg_temp.place('Q063CXL', 'k-cxl')::text, true);
SELECT set_config('q.rej', pg_temp.place('Q063REJ', 'k-rej')::text, true);
SELECT set_config('q.last', pg_temp.place('Q063LAST', 'k-last', 'a1')::text, true);
SELECT set_config('q.pct', pg_temp.place('Q063PCT', 'k-pct')::text, true);
SELECT set_config('q.min', pg_temp.place('Q063MIN', 'k-min')::text, true);
SELECT set_config('q.ship', pg_temp.place('Q063SHIP', 'k-ship')::text, true);
SELECT set_config('q.gift', pg_temp.place('Q063GIFT', 'k-gift')::text, true);
SELECT set_config('q.only', pg_temp.place('Q063ONLY', 'k-only', 'a1')::text, true);

SELECT public.cancel_my_order(current_setting('q.cxl')::uuid, 'changed my mind');
SELECT is(pg_temp.used('Q063CXL'), 0, 'C63-01 a customer cancellation returns the coupon');
SELECT isnt(pg_temp.place('Q063CXL', 'k-cxl2'), NULL, 'C63-02 and it can be used again');
SELECT public.cancel_my_order(current_setting('q.cxl')::uuid, 'again');
SELECT is(pg_temp.used('Q063CXL'), 1, 'C63-03 cancelling twice returns nothing more');

SELECT set_config('request.jwt.claims', '{"sub":"63000000-0000-4000-8000-000000000003","role":"authenticated"}', true);
SELECT public.transition_order(current_setting('q.rej')::uuid, 'rejected', 'cannot deliver');
SELECT is(pg_temp.used('Q063REJ'), 0, 'C63-04 a rejected order returns the coupon');

SELECT pg_temp.drop_line('q.last', 'Q063-P1');
SELECT is(pg_temp.used('Q063LAST'), 0, 'C63-05 removing the last item returns the coupon');

SELECT pg_temp.drop_line('q.pct', 'Q063-P1');
SELECT is(pg_temp.money('q.pct'), '20000/2000/5000/23000/Q063PCT', 'C63-06 a percentage discount is recalculated');

SELECT pg_temp.drop_line('q.min', 'Q063-P1');
SELECT is(pg_temp.money('q.min'), '20000/0/5000/25000/-', 'C63-07 below the minimum the discount goes');
SELECT is(pg_temp.used('Q063MIN'), 0, 'C63-08 and the coupon is returned');

SELECT pg_temp.drop_line('q.ship', 'Q063-P1');
SELECT is(pg_temp.money('q.ship'), '20000/0/5000/25000/-', 'C63-09 below the minimum free delivery goes');
SELECT is(pg_temp.used('Q063SHIP'), 0, 'C63-10 and the coupon is returned');

SELECT pg_temp.drop_line('q.gift', 'Q063-P1');
SELECT is((SELECT count(*) FROM public.order_items WHERE order_id = current_setting('q.gift')::uuid AND is_free_item AND removed_at IS NULL),
  0::bigint, 'C63-11 below the minimum the free gift is taken off');
SELECT is((SELECT stock_qty FROM public.products WHERE sku = 'Q063-G'), 49::bigint, 'C63-12 and goes back to stock');
SELECT is(pg_temp.used('Q063GIFT'), 0, 'C63-13 and the coupon is returned');

SELECT pg_temp.drop_line('q.only', 'Q063-P1');
SELECT is((SELECT status::text FROM public.orders WHERE id = current_setting('q.only')::uuid), 'cancelled',
  'C63-14 an order left with only a gift is cancelled');
SELECT is((SELECT stock_qty FROM public.products WHERE sku = 'Q063-G'), 50::bigint, 'C63-15 the gift goes back to stock');
SELECT is(pg_temp.used('Q063ONLY'), 0, 'C63-16 and the coupon is returned');

SELECT * FROM finish();
ROLLBACK;
