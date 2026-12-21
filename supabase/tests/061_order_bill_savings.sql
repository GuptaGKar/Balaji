-- pgTAP 061: rupees saved on quotes, order lines and bills.
BEGIN;
CREATE EXTENSION IF NOT EXISTS pgtap WITH SCHEMA extensions;
SET LOCAL search_path = public, extensions;
SELECT plan(16);

INSERT INTO auth.users (instance_id, id, aud, role, email, encrypted_password, email_confirmed_at, created_at, updated_at)
VALUES
  ('00000000-0000-0000-0000-000000000000', '61000000-0000-4000-8000-000000000001', 'authenticated', 'authenticated', 'm061-a@test.invalid', 'x', now(), now(), now()),
  ('00000000-0000-0000-0000-000000000000', '61000000-0000-4000-8000-000000000003', 'authenticated', 'authenticated', 'm061-staff@test.invalid', 'x', now(), now(), now());
INSERT INTO public.profiles (id, role, display_name, is_active) VALUES
  ('61000000-0000-4000-8000-000000000001', 'customer', 'Q061 Customer', true),
  ('61000000-0000-4000-8000-000000000003', 'staff', 'Q061 Staff', true)
ON CONFLICT (id) DO UPDATE SET role = EXCLUDED.role, is_active = true;

INSERT INTO public.products (id, sku, name, quantity_type, price_paise, mrp_paise, price_basis_qty, unit_label, step_qty, min_qty, stock_qty, active, available) VALUES
  ('61000000-0000-4000-8000-0000000000a1', 'Q061-P', 'Q061 Pack', 'PACKED', 8000, 10000, 1, 'pack', 1, 1, 50, true, true),
  ('61000000-0000-4000-8000-0000000000a2', 'Q061-W', 'Q061 Weighed', 'WEIGHTED', 9900, 9999, 1000, 'g', 1, 1, 100000, true, true),
  ('61000000-0000-4000-8000-0000000000a3', 'Q061-N', 'Q061 No MRP', 'PACKED', 500, NULL, 1, 'pack', 1, 1, 50, true, true);

SELECT is(public.mrp_line_savings(9999, 333, 1000, 3297), 33::bigint,
  'S61-01 weighed line: MRP rounds half up (3329.67 to 3330) before the charge is taken off');
SELECT is(public.mrp_line_savings(NULL, 3, 1, 1500), 0::bigint, 'S61-02 no MRP, no saving');
SELECT is(public.mrp_line_savings(900, 1, 1, 1000), 0::bigint, 'S61-03 an MRP below the price is never a negative saving');

SELECT set_config('q.quote', public.quote_cart('[
  {"product_id":"61000000-0000-4000-8000-0000000000a1","qty_base":3},
  {"product_id":"61000000-0000-4000-8000-0000000000a2","qty_base":333},
  {"product_id":"61000000-0000-4000-8000-0000000000a3","qty_base":1}]'::jsonb)::text, true);
SELECT is((current_setting('q.quote')::jsonb->>'mrp_savings_paise')::bigint, 6033::bigint,
  'S61-04 quote totals the MRP saving over packed and weighed lines');
SELECT is((current_setting('q.quote')::jsonb->>'saved_paise')::bigint, 6033::bigint,
  'S61-05 with no coupon, saved equals the MRP saving');
SELECT is((current_setting('q.quote')::jsonb->'lines'->0->>'mrp_savings_paise')::bigint, 6000::bigint,
  'S61-06 quote lines carry their own saving');

INSERT INTO public.orders (id, public_order_number, customer_id, address_snapshot, status, payment_method, item_subtotal_paise, discount_paise, delivery_fee_paise, grand_total_paise)
VALUES ('61000000-0000-4000-8000-0000000000b1', 'Q061-1', '61000000-0000-4000-8000-000000000001', '{}'::jsonb, 'accepted', 'cod', 27797, 500, 0, 27297);
INSERT INTO public.order_items (order_id, product_id, sku_snapshot, name_snapshot, quantity_type_snapshot, unit_label_snapshot, price_basis_qty_snapshot, qty_base, unit_price_paise, line_total_paise) VALUES
  ('61000000-0000-4000-8000-0000000000b1', '61000000-0000-4000-8000-0000000000a1', 'Q061-P', 'Q061 Pack', 'PACKED', 'pack', 1, 3, 8000, 24000),
  ('61000000-0000-4000-8000-0000000000b1', '61000000-0000-4000-8000-0000000000a2', 'Q061-W', 'Q061 Weighed', 'WEIGHTED', 'g', 1000, 333, 9900, 3297);

SELECT is((SELECT sum(mrp_savings_paise) FROM public.order_items WHERE order_id = '61000000-0000-4000-8000-0000000000b1'),
  6033::numeric, 'S61-07 order lines record the saving when written');
SELECT is(public.saved_paise(o), 6533::bigint, 'S61-08 order saved = MRP saving + coupon discount')
  FROM public.orders o WHERE o.id = '61000000-0000-4000-8000-0000000000b1';

UPDATE public.products SET mrp_paise = 20000 WHERE id = '61000000-0000-4000-8000-0000000000a1';

SELECT is(public.saved_paise(o), 6533::bigint, 'S61-09 a later MRP change leaves the order alone')
  FROM public.orders o WHERE o.id = '61000000-0000-4000-8000-0000000000b1';

SELECT set_config('request.jwt.claims', '{"sub":"61000000-0000-4000-8000-000000000003","role":"authenticated"}', true);
SELECT set_config('q.bill', public.issue_bill_for_order('61000000-0000-4000-8000-0000000000b1')::text, true);
SELECT is((current_setting('q.bill')::jsonb->'bill'->>'saved_paise')::bigint, 6533::bigint,
  'S61-10 the bill copies the order line savings, not today''s MRP, and adds the discount');
SELECT is((SELECT sum(mrp_savings_paise) FROM public.bill_items bi JOIN public.bills b ON b.id = bi.bill_id
  WHERE b.order_id = '61000000-0000-4000-8000-0000000000b1'), 6033::numeric, 'S61-11 bill lines persist the saving');

UPDATE public.order_items SET qty_base = 1, line_total_paise = 8000
 WHERE order_id = '61000000-0000-4000-8000-0000000000b1' AND sku_snapshot = 'Q061-P';
SELECT is((SELECT mrp_savings_paise FROM public.order_items WHERE order_id = '61000000-0000-4000-8000-0000000000b1' AND sku_snapshot = 'Q061-P'),
  12000::bigint, 'S61-12 a re-priced line takes the MRP at that moment');

UPDATE public.order_items SET removed_at = now() WHERE order_id = '61000000-0000-4000-8000-0000000000b1' AND sku_snapshot = 'Q061-P';
SELECT is(public.saved_paise(o), 533::bigint, 'S61-13 a removed line stops counting')
  FROM public.orders o WHERE o.id = '61000000-0000-4000-8000-0000000000b1';

SELECT ok(NOT has_function_privilege('anon', 'public.saved_paise(public.orders)', 'EXECUTE'), 'S61-14 anon cannot read order savings');
SELECT ok(has_function_privilege('authenticated', 'public.saved_paise(public.orders)', 'EXECUTE'), 'S61-15 signed-in users can');
SELECT ok(NOT has_function_privilege('authenticated', 'public.set_order_item_savings()', 'EXECUTE'), 'S61-16 the trigger function is not callable');

SELECT * FROM finish();
ROLLBACK;
