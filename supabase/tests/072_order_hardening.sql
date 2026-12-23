-- pgTAP 072: order photos are private, riders see only their own orders' proofs, and orders change only
-- through the order functions.
BEGIN;
CREATE EXTENSION IF NOT EXISTS pgtap WITH SCHEMA extensions;
SET LOCAL search_path = public, extensions;
SELECT plan(19);

INSERT INTO auth.users(id, email, aud, role)
SELECT ('72000000-0000-4000-8000-00000000000' || n)::uuid, 'h072-' || n || '@test.invalid', 'authenticated', 'authenticated' FROM generate_series(1, 5) n;
INSERT INTO public.profiles(id, role, display_name, is_active)
SELECT ('72000000-0000-4000-8000-00000000000' || n)::uuid, (ARRAY['customer', 'customer', 'staff', 'delivery', 'delivery'])[n]::public.user_role, 'H072', true FROM generate_series(1, 5) n
ON CONFLICT (id) DO UPDATE SET role = EXCLUDED.role, is_active = true;
INSERT INTO public.orders(id, public_order_number, customer_id, address_snapshot, status, payment_method, payment_status, item_subtotal_paise, delivery_fee_paise, tax_paise, grand_total_paise)
VALUES ('72100000-0000-4000-8000-000000000001', 'H072-1', '72000000-0000-4000-8000-000000000001', '{}', 'out_for_delivery', 'cod', 'unpaid', 100, 0, 0, 100);
INSERT INTO public.order_assignments(order_id, delivery_user_id, assigned_by) VALUES ('72100000-0000-4000-8000-000000000001', '72000000-0000-4000-8000-000000000004', '72000000-0000-4000-8000-000000000003');
INSERT INTO storage.objects(bucket_id, name) VALUES ('order-proofs', '72000000-0000-4000-8000-000000000003/packed.png');
INSERT INTO public.order_proofs(order_id, stage, kind, path, uploaded_by) VALUES ('72100000-0000-4000-8000-000000000001', 'dispatch', 'image', '72000000-0000-4000-8000-000000000003/packed.png', '72000000-0000-4000-8000-000000000003');

CREATE FUNCTION pg_temp.sees(n integer) RETURNS text LANGUAGE plpgsql AS $$
DECLARE r text;
BEGIN
  PERFORM set_config('request.jwt.claims', format('{"sub":"72000000-0000-4000-8000-00000000000%s","role":"authenticated"}', n), true);
  SET LOCAL ROLE authenticated;
  SELECT (SELECT count(*) FROM public.order_proofs WHERE order_id = '72100000-0000-4000-8000-000000000001') || '/' ||
         (SELECT count(*) FROM storage.objects WHERE name = '72000000-0000-4000-8000-000000000003/packed.png') INTO r;
  RESET ROLE;
  RETURN r;
END $$;

SELECT is((SELECT count(*) FROM storage.buckets WHERE id IN ('order-images', 'order-proofs') AND public), 0::bigint, 'C72-01 both photo folders are private');
SELECT is(pg_temp.sees(1), '1/1', 'C72-02 the customer sees the photo of their order');
SELECT is(pg_temp.sees(2), '0/0', 'C72-03 another customer does not');
SELECT is(pg_temp.sees(3), '1/1', 'C72-04 staff do');
SELECT is(pg_temp.sees(4), '1/1', 'C72-05 the rider of this order does');
SELECT is(pg_temp.sees(5), '0/0', 'C72-06 another rider does not');
SET LOCAL ROLE anon;
SELECT is((SELECT count(*) FROM storage.objects WHERE bucket_id IN ('order-images', 'order-proofs')), 0::bigint, 'C72-07 a signed-out visitor sees no photos');
RESET ROLE;

SELECT set_config('request.jwt.claims', '{"sub":"72000000-0000-4000-8000-000000000003","role":"authenticated"}', true);
SET LOCAL ROLE authenticated;
SELECT throws_ok($$UPDATE public.orders SET grand_total_paise = 1 WHERE public_order_number = 'H072-1'$$, '42501', NULL, 'C72-08 staff cannot rewrite an order''s total');
SELECT throws_ok($$UPDATE public.orders SET status = 'delivered' WHERE public_order_number = 'H072-1'$$, '42501', NULL, 'C72-09 or skip its steps');
SELECT throws_ok($$DELETE FROM public.orders WHERE public_order_number = 'H072-1'$$, '42501', NULL, 'C72-10 or delete it');
SELECT throws_ok($$SELECT public.update_product_price((SELECT id FROM public.products LIMIT 1), 0, NULL)$$, 'P0001', 'Selling price must be greater than zero.', 'C72-11 a price cannot be zero');
SELECT lives_ok($$SELECT mrp_paise FROM public.get_low_stock_products()$$, 'C72-12 the low stock list carries the MRP');

SELECT set_config('request.jwt.claims', '{"sub":"72000000-0000-4000-8000-000000000005","role":"authenticated"}', true);
SELECT is(public.attach_order_proof('72100000-0000-4000-8000-000000000001', 'delivery', 'image', '72000000-0000-4000-8000-000000000005/x.png') ->> 'error', 'FORBIDDEN', 'C72-13 a rider cannot add a photo to another rider''s order');
SELECT set_config('request.jwt.claims', '{"sub":"72000000-0000-4000-8000-000000000004","role":"authenticated"}', true);
SELECT is(public.attach_order_proof('72100000-0000-4000-8000-000000000001', 'delivery', 'image', '72000000-0000-4000-8000-000000000004/x.png') ->> 'message', 'Upload the proof file before attaching it', 'C72-14 a photo has to be really uploaded');
RESET ROLE;
INSERT INTO storage.objects(bucket_id, name) VALUES ('order-proofs', '72000000-0000-4000-8000-000000000004/x.png');
SET LOCAL ROLE authenticated;
SELECT is(public.attach_order_proof('72100000-0000-4000-8000-000000000001', 'delivery', 'image', '72000000-0000-4000-8000-000000000004/x.png') ->> 'stage', 'delivery', 'C72-15 and then it is accepted');
RESET ROLE;

SELECT ok(NOT has_function_privilege('anon', 'public.save_settings(jsonb)', 'EXECUTE') AND NOT has_function_privilege('anon', 'public.update_product_price(uuid,bigint,bigint)', 'EXECUTE')
  AND NOT has_function_privilege('anon', 'public.attach_order_proof(uuid,text,text,text)', 'EXECUTE'), 'C72-16 signed-out visitors cannot call the staff functions');
SELECT ok(NOT has_table_privilege('anon', 'public.orders', 'INSERT, UPDATE, DELETE') AND NOT has_table_privilege('authenticated', 'public.orders', 'INSERT, UPDATE, DELETE'), 'C72-17 no app role can write orders');
SELECT ok(NOT has_table_privilege('anon', 'public.app_releases', 'INSERT, UPDATE, DELETE'), 'C72-18 signed-out visitors cannot publish an app update');
SELECT is((SELECT count(*) FROM pg_policies WHERE policyname IN ('orders_update_status_staff', 'order_images_public_read', 'order_proofs_public_read')), 0::bigint, 'C72-19 the old loose rules are gone');

SELECT * FROM finish();
ROLLBACK;
