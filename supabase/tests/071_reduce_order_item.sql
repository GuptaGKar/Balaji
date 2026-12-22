-- pgTAP 071: staff send fewer of an item, or none; the bill, stock and coupon follow.
BEGIN;
CREATE EXTENSION IF NOT EXISTS pgtap WITH SCHEMA extensions;
SET LOCAL search_path = public, extensions;
SELECT plan(48);

DELETE FROM public.service_areas;
DELETE FROM public.delivery_windows;

INSERT INTO auth.users (instance_id, id, aud, role, email, encrypted_password, email_confirmed_at, created_at, updated_at)
SELECT '00000000-0000-0000-0000-000000000000', ('71000000-0000-4000-8000-00000000000' || n)::uuid, 'authenticated',
       'authenticated', 'm071-' || n || '@test.invalid', 'x', now(), now(), now() FROM generate_series(1, 4) n;
INSERT INTO public.profiles (id, role, display_name, is_active) VALUES
  ('71000000-0000-4000-8000-000000000001', 'customer', 'Q071 Customer', true),
  ('71000000-0000-4000-8000-000000000002', 'staff', 'Q071 Staff', true),
  ('71000000-0000-4000-8000-000000000003', 'delivery', 'Q071 Rider', true),
  ('71000000-0000-4000-8000-000000000004', 'staff', 'Q071 Left', false)
ON CONFLICT (id) DO UPDATE SET role = EXCLUDED.role, is_active = EXCLUDED.is_active;

INSERT INTO public.products (id, sku, name, quantity_type, price_paise, mrp_paise, price_basis_qty, unit_label, step_qty, min_qty, stock_qty, active, available) VALUES
  ('71000000-0000-4000-8000-0000000000a1', 'Q071-P1', 'Q071 Rusk', 'PACKED', 10000, 12000, 1, 'pack', 1, 2, 50, true, true),
  ('71000000-0000-4000-8000-0000000000a2', 'Q071-W1', 'Q071 Sugar', 'WEIGHTED', 4545, NULL, 1000, 'kg', 50, 50, 50000, true, true),
  ('71000000-0000-4000-8000-0000000000a3', 'Q071-G', 'Q071 Gift', 'PACKED', 500, NULL, 1, 'pack', 1, 1, 50, true, true),
  ('71000000-0000-4000-8000-0000000000a4', 'Q071-L', 'Q071 Last two', 'PACKED', 10000, NULL, 1, 'pack', 1, 1, 2, true, true),
  ('71000000-0000-4000-8000-0000000000a5', 'Q071-M', 'Q071 Plenty', 'PACKED', 10000, NULL, 1, 'pack', 1, 1, 9, true, true);

-- Delivery costs 30 rupees below 150 rupees.
INSERT INTO public.service_areas (kind, value, name, active, priority, delivery_fee_paise, delivery_charge_threshold_paise, boundary)
VALUES ('neighbourhood', 'QA071-ZONE', 'QA 071 Zone', true, 10, 3000, 15000,
  extensions.ST_GeomFromGeoJSON('{"type":"Polygon","coordinates":[[[77.0,12.8],[78.0,12.8],[78.0,13.2],[77.0,13.2],[77.0,12.8]]]}'));
UPDATE public.store_settings SET store_open = true, accept_orders_when_closed = true,
  delivery_fee_paise = 3000, delivery_charge_threshold_paise = 15000, free_delivery_threshold_paise = NULL,
  mid_tier_fee_paise = NULL, max_order_paise = NULL, tax_mode = 'none', tax_rate_bps = 0;

INSERT INTO public.coupons (code, description, discount_type, discount_value, min_order_paise, usage_limit, active, source, free_item_product_ids, free_item_qty) VALUES
  ('Q071PCT', 'ten percent', 'percent_off', 10, 0, 1, true, 'manual', '{}', 1),
  ('Q071MIN', 'needs 300 rupees', 'rupees_off', 1000, 30000, 1, true, 'manual', '{}', 1),
  ('Q071GIFT', 'gift', 'free_item', 0, 0, 1, true, 'manual', '{71000000-0000-4000-8000-0000000000a3}', 1);

CREATE FUNCTION pg_temp.place(p_key text, p_items jsonb, p_code text DEFAULT NULL) RETURNS text LANGUAGE sql AS $$
  SELECT set_config('q.' || p_key, public.place_order(jsonb_build_object(
    'items', (SELECT jsonb_agg(jsonb_build_object('product_id', '71000000-0000-4000-8000-0000000000' || k, 'qty_base', v::bigint))
                FROM jsonb_each_text(p_items) AS e(k, v)),
    'address', jsonb_build_object('recipient_name','Q071','phone','9999990071','address_lines','1 Test Road','postal_code','122071','lat',12.97,'lng',77.59),
    'payment_method','cod', 'coupon_code', p_code,
    'free_item_product_id', CASE WHEN p_code = 'Q071GIFT' THEN '71000000-0000-4000-8000-0000000000a3' END
  ), 'k071-' || p_key) ->> 'order_id', true) $$;
CREATE FUNCTION pg_temp.line(p_order text, p_sku text) RETURNS uuid LANGUAGE sql AS $$
  SELECT id FROM public.order_items
   WHERE order_id = current_setting('q.' || p_order)::uuid AND sku_snapshot = p_sku AND removed_at IS NULL $$;
CREATE FUNCTION pg_temp.reduce(p_order text, p_sku text, p_qty bigint, p_reason text DEFAULT 'Not enough in stock') RETURNS jsonb LANGUAGE sql AS $$
  SELECT public.reduce_order_item(current_setting('q.' || p_order)::uuid, pg_temp.line(p_order, p_sku), p_qty, p_reason) $$;
CREATE FUNCTION pg_temp.money(p_order text) RETURNS text LANGUAGE sql AS $$
  SELECT concat_ws('/', item_subtotal_paise, discount_paise, delivery_fee_paise, grand_total_paise, coalesce(coupon_code, '-'))
    FROM public.orders WHERE id = current_setting('q.' || p_order)::uuid $$;
CREATE FUNCTION pg_temp.act_as(p_n integer) RETURNS void LANGUAGE sql AS $$
  SELECT set_config('request.jwt.claims', format('{"sub":"71000000-0000-4000-8000-00000000000%s","role":"authenticated"}', p_n), true) $$;
CREATE FUNCTION pg_temp.stock(p_sku text) RETURNS bigint LANGUAGE sql AS $$
  SELECT stock_qty FROM public.products WHERE sku = p_sku $$;

SELECT pg_temp.act_as(1);
SELECT pg_temp.place('two', '{"a1": 2}');
SELECT pg_temp.place('pack', '{"a1": 4, "a2": 1000}');
SELECT pg_temp.place('pct', '{"a1": 4}', 'Q071PCT');
SELECT pg_temp.place('min', '{"a1": 4}', 'Q071MIN');
SELECT pg_temp.place('gift', '{"a1": 4}', 'Q071GIFT');
SELECT pg_temp.place('bill', '{"a1": 4}');
SELECT pg_temp.place('sent', '{"a1": 4}');
SELECT pg_temp.place('none', '{"a2": 1000, "a3": 2}');
SELECT pg_temp.place('last', '{"a4": 2}');
SELECT pg_temp.place('last2', '{"a5": 1, "a1": 4}');

-- Who may do it.
SELECT is(pg_temp.reduce('two', 'Q071-P1', 1) ->> 'error', 'FORBIDDEN', 'C71-01 the customer cannot');
SELECT pg_temp.act_as(3);
SELECT is(public.reduce_order_item(current_setting('q.two')::uuid, gen_random_uuid(), 1, 'x') ->> 'error', 'FORBIDDEN', 'C71-02 a rider cannot');
SELECT pg_temp.act_as(4);
SELECT is(public.reduce_order_item(current_setting('q.two')::uuid, gen_random_uuid(), 1, 'x') ->> 'error', 'FORBIDDEN', 'C71-03 a deactivated staff member cannot');
SELECT ok(NOT has_function_privilege('anon', 'public.reduce_order_item(uuid,uuid,bigint,text,boolean)', 'EXECUTE')
  AND NOT has_function_privilege('anon', 'public.set_out_of_stock(uuid,text)', 'EXECUTE'), 'C71-04 a signed-out visitor cannot');

-- What is refused, with nothing changed.
SELECT pg_temp.act_as(2);
SELECT is(pg_temp.reduce('two', 'Q071-P1', 1, '  ') ->> 'error', 'VALIDATION_FAILED', 'C71-05 a reason is needed');
SELECT is(pg_temp.reduce('two', 'Q071-P1', 2) ->> 'error', 'QTY_INVALID', 'C71-06 the same quantity is refused');
SELECT is(pg_temp.reduce('two', 'Q071-P1', 3) ->> 'error', 'QTY_INVALID', 'C71-07 more is refused');
SELECT is(pg_temp.reduce('two', 'Q071-P1', -1) ->> 'error', 'QTY_INVALID', 'C71-08 less than none is refused');
SELECT is(pg_temp.reduce('two', 'Q071-P1', NULL) ->> 'error', 'QTY_INVALID', 'C71-09 a missing quantity is refused');
SELECT is(pg_temp.reduce('pack', 'Q071-W1', 333) ->> 'error', 'QTY_INVALID', 'C71-10 a weight the shop does not sell is refused');
SELECT is(public.reduce_order_item(current_setting('q.two')::uuid, pg_temp.line('pack', 'Q071-P1'), 1, 'x') ->> 'error', 'NOT_FOUND',
  'C71-11 an item of another order is refused');
SELECT is(pg_temp.reduce('gift', 'Q071-G', 1) ->> 'error', 'FREE_ITEM', 'C71-12 a free gift is refused');
SELECT is(pg_temp.money('two'), '20000/0/0/20000/-', 'C71-13 refusals changed nothing');

-- 2 ordered, 1 on the shelf, before accepting. The shelf price has gone up since the order.
UPDATE public.products SET price_paise = 11000 WHERE sku = 'Q071-P1';
SELECT set_config('q.stock', pg_temp.stock('Q071-P1')::text, true);
SELECT is((pg_temp.reduce('two', 'Q071-P1', 1) ->> 'grand_total_paise')::bigint, 13000::bigint, 'C71-14 the answer carries the new total');
SELECT is(pg_temp.money('two'), '10000/0/3000/13000/-', 'C71-15 at the ordered price, with the delivery rule for the smaller basket');
SELECT is((SELECT concat_ws('/', qty_base, line_total_paise, mrp_savings_paise) FROM public.order_items WHERE id = pg_temp.line('two', 'Q071-P1')),
  '1/10000/2000', 'C71-16 the line keeps what is sent');
SELECT is((SELECT concat_ws('/', qty_base, line_total_paise, removed_reason) FROM public.order_items WHERE order_id = current_setting('q.two')::uuid AND removed_at IS NOT NULL),
  '1/10000/Not enough in stock', 'C71-17 the rest is recorded as removed');
SELECT is(pg_temp.stock('Q071-P1') - current_setting('q.stock')::bigint, 1::bigint, 'C71-18 and goes back to stock');
SELECT is((SELECT status::text FROM public.orders WHERE id = current_setting('q.two')::uuid), 'pending_review', 'C71-19 the order waits as before');
SELECT is((SELECT (before ->> 'qty_base') || '>' || (after ->> 'qty_base') FROM public.audit_logs
  WHERE action = 'REDUCE_ORDER_ITEM' AND entity_id = pg_temp.line('two', 'Q071-P1')::text), '2>1', 'C71-20 the change is in the audit log');
SELECT is(public.transition_order(current_setting('q.two')::uuid, 'accepted', NULL) ->> 'error', NULL, 'C71-21 and it can be accepted');

-- While packing; a loose item, rounded half up.
SELECT public.transition_order(current_setting('q.pack')::uuid, 'accepted', NULL);
SELECT is(pg_temp.reduce('pack', 'Q071-P1', 3) ->> 'error', NULL, 'C71-22 an accepted order can be changed');
SELECT public.transition_order(current_setting('q.pack')::uuid, 'preparing', NULL);
SELECT is((pg_temp.reduce('pack', 'Q071-W1', 500) ->> 'line_total_paise')::bigint, 2273::bigint, 'C71-23 so can one being packed; 22.725 rounds to 22.73');
SELECT is(pg_temp.money('pack'), '32273/0/0/32273/-', 'C71-24 the total is the sum of the lines sent');
SELECT is(pg_temp.reduce('pack', 'Q071-P1', 2) ->> 'error', NULL, 'C71-25 the same item can be reduced again');

-- Coupons follow the remove-item rules.
SELECT pg_temp.reduce('pct', 'Q071-P1', 2);
SELECT is(pg_temp.money('pct'), '20000/2000/0/18000/Q071PCT', 'C71-26 a percentage is worked out again');
SELECT is(pg_temp.reduce('min', 'Q071-P1', 2) ->> 'coupon_removed', 'true', 'C71-27 below its minimum the coupon goes');
SELECT is(pg_temp.money('min'), '20000/0/0/20000/-', 'C71-28 and so does its discount');
SELECT is((SELECT times_used FROM public.coupons WHERE code = 'Q071MIN'), 0, 'C71-29 the customer gets it back');

-- Bills.
SELECT pg_temp.reduce('bill', 'Q071-P1', 2);
SELECT is((public.issue_bill_for_order(current_setting('q.bill')::uuid) -> 'bill' ->> 'grand_total_paise')::bigint
  , (SELECT grand_total_paise FROM public.orders WHERE id = current_setting('q.bill')::uuid), 'C71-30 the bill has the new total');
SELECT is((SELECT string_agg(qty_base::text, ',') FROM public.bill_items bi JOIN public.bills b ON b.id = bi.bill_id WHERE b.order_id = current_setting('q.bill')::uuid),
  '2', 'C71-31 and only what is sent');
SELECT is(pg_temp.reduce('bill', 'Q071-P1', 1) ->> 'error', 'BILL_ISSUED', 'C71-32 after the bill the items are fixed');

UPDATE public.orders SET status = 'ready_for_dispatch' WHERE id = current_setting('q.sent')::uuid;
SELECT is(pg_temp.reduce('sent', 'Q071-P1', 1) ->> 'error', 'INVALID_STATUS', 'C71-33 a packed order is fixed');

-- None at all.
SELECT is(pg_temp.reduce('none', 'Q071-W1', 0, 'Damaged') ->> 'error', NULL, 'C71-34 sending none takes the item off');
SELECT is((SELECT removed_reason || '/' || qty_base FROM public.order_items WHERE order_id = current_setting('q.none')::uuid AND removed_at IS NOT NULL),
  'Damaged/1000', 'C71-35 as one removed line with the reason');
SELECT is(pg_temp.reduce('gift', 'Q071-G', 0) ->> 'error', NULL, 'C71-36 a free gift can be taken off');

-- Out of stock in the same step. Another customer is waiting for the last two.
INSERT INTO public.stock_alerts (user_id, product_id) VALUES ('71000000-0000-4000-8000-000000000003', '71000000-0000-4000-8000-0000000000a4');
SELECT is(pg_temp.stock('Q071-L'), 0::bigint, 'C71-37 (the order took the last two)');
SELECT is(public.reduce_order_item(current_setting('q.last')::uuid, pg_temp.line('last', 'Q071-L'), 1, 'Not enough in stock', true) ->> 'error', NULL,
  'C71-38 one of two is sent and the product set out of stock');
SELECT is(pg_temp.stock('Q071-L'), 0::bigint, 'C71-39 the missing one is not for sale');
SELECT is((SELECT available FROM public.products WHERE sku = 'Q071-L'), true, 'C71-40 it can be sold again once stock is added');
SELECT is((SELECT count(*) FROM public.push_queue WHERE data ->> 'product_id' = '71000000-0000-4000-8000-0000000000a4'), 0::bigint,
  'C71-41 nobody is told it is back');
SELECT is((SELECT count(*) FROM public.stock_alerts WHERE product_id = '71000000-0000-4000-8000-0000000000a4'), 1::bigint, 'C71-42 and the wait goes on');
SELECT public.reduce_order_item(current_setting('q.last2')::uuid, pg_temp.line('last2', 'Q071-M'), 0, 'Damaged', true);
SELECT is(pg_temp.stock('Q071-M'), 0::bigint, 'C71-43 a wrong count of eight is corrected too');

-- Out of stock on its own.
SELECT is((public.set_out_of_stock('71000000-0000-4000-8000-0000000000a2') ->> 'new_stock')::bigint, 0::bigint, 'C71-44 stock goes to zero');
SELECT is((SELECT reason || '/' || note FROM public.inventory_movements WHERE product_id = '71000000-0000-4000-8000-0000000000a2' AND reference_type = 'manual'),
  'correction/Set as out of stock', 'C71-45 and is recorded');
SELECT is(public.set_out_of_stock('71000000-0000-4000-8000-0000000000a2') ->> 'success', 'true', 'C71-46 doing it twice is harmless');
SELECT public.adjust_stock('71000000-0000-4000-8000-0000000000a4', 10, 'manual_adjustment', 'Delivery');
SELECT is((SELECT count(*) FROM public.push_queue WHERE data ->> 'product_id' = '71000000-0000-4000-8000-0000000000a4'), 1::bigint,
  'C71-47 the waiting customer hears once it is really back');
SELECT pg_temp.act_as(1);
SELECT is(public.set_out_of_stock('71000000-0000-4000-8000-0000000000a1') ->> 'error', 'FORBIDDEN', 'C71-48 a customer cannot');

SELECT * FROM finish();
ROLLBACK;
