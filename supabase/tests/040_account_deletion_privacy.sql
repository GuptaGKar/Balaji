-- pgTAP 040: deleting an account leaves nothing personal behind, and touches nobody else.
BEGIN;
CREATE EXTENSION IF NOT EXISTS pgtap WITH SCHEMA extensions;
SET LOCAL search_path = public, extensions;
SELECT plan(33);

-- 1 deletes the account; 2 keeps theirs; 3 is staff; 4 has an order on its way.
INSERT INTO auth.users(id, email, phone, aud, role)
SELECT ('e1000000-0000-4000-8000-00000000000' || n)::uuid, 'del-' || n || '@test.invalid', '99990400' || n, 'authenticated', 'authenticated' FROM generate_series(1, 4) n;
INSERT INTO public.profiles(id, role, display_name, phone, is_active)
SELECT ('e1000000-0000-4000-8000-00000000000' || n)::uuid, (CASE WHEN n = 3 THEN 'staff' ELSE 'customer' END)::public.user_role, 'QA Person ' || n, '99990400' || n, true FROM generate_series(1, 4) n
ON CONFLICT (id) DO UPDATE SET role = EXCLUDED.role, display_name = EXCLUDED.display_name, phone = EXCLUDED.phone, is_active = true;

INSERT INTO public.products(id, sku, name, quantity_type, price_paise, price_basis_qty, unit_label, step_qty, min_qty, stock_qty, active, available)
VALUES ('e2000000-0000-4000-8000-000000000001', 'QA040-P', 'QA 040 item', 'PACKED', 100, 1, 'pack', 1, 1, 0, true, true);

INSERT INTO public.orders(id, public_order_number, customer_id, address_snapshot, customer_note, status, payment_method, payment_status, item_subtotal_paise, delivery_fee_paise, tax_paise, grand_total_paise, image_path)
SELECT ('f1000000-0000-4000-8000-00000000000' || n)::uuid, 'QA-DEL-' || n, ('e1000000-0000-4000-8000-00000000000' || n)::uuid,
       jsonb_build_object('recipient_name', 'QA Person ' || n, 'phone', '99990400' || n), 'Ring twice',
       (CASE WHEN n = 4 THEN 'out_for_delivery' ELSE 'delivered' END)::public.order_status, 'cod', 'paid', 100, 0, 0, 100,
       'e1000000-0000-4000-8000-00000000000' || n || '/order.png'
FROM unnest(ARRAY[1, 2, 4]) n;
INSERT INTO public.order_items(order_id, product_id, sku_snapshot, name_snapshot, quantity_type_snapshot, unit_label_snapshot, price_basis_qty_snapshot, qty_base, unit_price_paise, line_total_paise)
SELECT ('f1000000-0000-4000-8000-00000000000' || n)::uuid, 'e2000000-0000-4000-8000-000000000001', 'QA040-P', 'QA 040 item', 'PACKED', 'pack', 1, 1, 100, 100 FROM unnest(ARRAY[1, 2]) n;

INSERT INTO public.product_requests(customer_id, item_name, note, photo_path)
SELECT ('e1000000-0000-4000-8000-00000000000' || n)::uuid, 'QA request', 'My name is QA', 'e1000000-0000-4000-8000-00000000000' || n || '/request/a.png' FROM generate_series(1, 2) n;
INSERT INTO public.order_reviews(order_id, customer_id, rating, comment)
SELECT ('f1000000-0000-4000-8000-00000000000' || n)::uuid, ('e1000000-0000-4000-8000-00000000000' || n)::uuid, 4, 'QA words' FROM generate_series(1, 2) n;
INSERT INTO public.order_proofs(order_id, stage, kind, path, uploaded_by)
SELECT ('f1000000-0000-4000-8000-00000000000' || n)::uuid, 'delivery', 'image', 'e1000000-0000-4000-8000-000000000003/door-' || n || '.png', 'e1000000-0000-4000-8000-000000000003' FROM generate_series(1, 2) n;
INSERT INTO storage.objects(bucket_id, name) VALUES
  ('order-images', 'e1000000-0000-4000-8000-000000000001/order.png'),
  ('order-images', 'e1000000-0000-4000-8000-000000000001/never-attached.png'),
  ('order-images', 'e1000000-0000-4000-8000-000000000002/order.png');
INSERT INTO public.favourites(customer_id, product_id) SELECT ('e1000000-0000-4000-8000-00000000000' || n)::uuid, 'e2000000-0000-4000-8000-000000000001' FROM generate_series(1, 2) n;
INSERT INTO public.stock_alerts(user_id, product_id) SELECT ('e1000000-0000-4000-8000-00000000000' || n)::uuid, 'e2000000-0000-4000-8000-000000000001' FROM generate_series(1, 2) n;
INSERT INTO public.device_tokens(user_id, token, platform, app_flavour) SELECT ('e1000000-0000-4000-8000-00000000000' || n)::uuid, 'qa040-synthetic-device-token-' || n || repeat('x', 40), 'android', 'customer' FROM generate_series(1, 2) n;
INSERT INTO public.push_queue(audience, user_id, order_id, title, body)
SELECT 'customer', ('e1000000-0000-4000-8000-00000000000' || n)::uuid, NULL, 'QA040', 'Hello QA' FROM generate_series(1, 2) n
UNION ALL SELECT 'staff', NULL, ('f1000000-0000-4000-8000-00000000000' || n)::uuid, 'QA040', 'New order' FROM generate_series(1, 2) n;
DELETE FROM public.referral_codes WHERE user_id IN ('e1000000-0000-4000-8000-000000000001', 'e1000000-0000-4000-8000-000000000002');
INSERT INTO public.referral_codes(user_id, code) VALUES ('e1000000-0000-4000-8000-000000000001', 'QA040ONE'), ('e1000000-0000-4000-8000-000000000002', 'QA040TWO');
INSERT INTO public.coupons(code, description, discount_type, discount_value, min_order_paise, active, source, owner_user_id) VALUES
  ('QA040C1', 'personal', 'rupees_off', 100, 0, true, 'manual', 'e1000000-0000-4000-8000-000000000001'),
  ('QA040C2', 'personal', 'rupees_off', 100, 0, true, 'manual', 'e1000000-0000-4000-8000-000000000002');

CREATE FUNCTION pg_temp.act_as(n integer) RETURNS void LANGUAGE sql AS $$
  SELECT set_config('request.jwt.claims', format('{"sub":"e1000000-0000-4000-8000-00000000000%s","role":"authenticated"}', n), true),
         set_config('request.jwt.claim.sub', 'e1000000-0000-4000-8000-00000000000' || n, true) $$;
CREATE FUNCTION pg_temp.left_behind(n integer) RETURNS text LANGUAGE sql AS $$
  SELECT concat_ws(' ',
    (SELECT count(*) FROM public.product_requests WHERE customer_id = u), (SELECT count(*) FROM public.order_reviews WHERE customer_id = u),
    (SELECT count(*) FROM public.order_proofs WHERE order_id = o), (SELECT count(*) FROM public.orders WHERE id = o AND image_path IS NOT NULL),
    (SELECT count(*) FROM public.favourites WHERE customer_id = u), (SELECT count(*) FROM public.stock_alerts WHERE user_id = u),
    (SELECT count(*) FROM public.device_tokens WHERE user_id = u), (SELECT count(*) FROM public.push_queue WHERE title = 'QA040' AND (user_id = u OR order_id = o)),
    (SELECT count(*) FROM public.referral_codes WHERE user_id = u), (SELECT count(*) FROM public.coupons WHERE owner_user_id = u AND active))
  FROM (SELECT ('e1000000-0000-4000-8000-00000000000' || n)::uuid AS u, ('f1000000-0000-4000-8000-00000000000' || n)::uuid AS o) x $$;

SELECT is(pg_temp.left_behind(1), '1 1 1 1 1 1 1 2 1 1', 'C40-01 (the customer has one of everything)');

-- Who may not, and what stops it.
SET LOCAL ROLE anon;
SELECT throws_ok($$SELECT public.delete_my_account('DELETE')$$, '42501', NULL, 'C40-02 a signed-out visitor cannot call it');
SELECT throws_ok($$SELECT * FROM public.media_deletions$$, '42501', NULL, 'C40-03 or see the photos waiting to be deleted');
RESET ROLE;
SELECT pg_temp.act_as(1);
SET LOCAL ROLE authenticated;
SELECT is(public.delete_my_account('yes') ->> 'error', 'CONFIRMATION_REQUIRED', 'C40-04 it has to be confirmed');
SELECT throws_ok($$SELECT public.purge_customer_data('e1000000-0000-4000-8000-000000000002')$$, '42501', NULL, 'C40-05 one customer cannot wipe another');
SELECT throws_ok($$SELECT public.trigger_media_cleanup()$$, '42501', NULL, 'C40-06 or start the clean-up');
SELECT throws_ok($$SELECT * FROM public.media_deletions$$, '42501', NULL, 'C40-07 or read its list');
SELECT throws_ok($$INSERT INTO public.media_deletions(bucket, path) VALUES ('order-proofs', 'x')$$, '42501', NULL, 'C40-08 or add someone''s photo to it');
RESET ROLE;
SELECT pg_temp.act_as(3);
SELECT is(public.delete_my_account('DELETE') ->> 'error', 'FORBIDDEN', 'C40-09 staff accounts are removed by the manager');
SELECT pg_temp.act_as(4);
SELECT is(public.delete_my_account('DELETE') ->> 'error', 'ACTIVE_ORDERS', 'C40-10 not while an order is on its way');
SELECT is((SELECT count(*) FROM public.media_deletions WHERE path LIKE 'e1000000-0000-4000-8000-000000000004/%'), 0::bigint, 'C40-11 and nothing of theirs was queued');

-- The deletion.
SELECT pg_temp.act_as(1);
SET LOCAL ROLE authenticated;
SELECT is(public.delete_my_account('DELETE') ->> 'success', 'true', 'C40-12 a customer with photos can delete their account');
RESET ROLE;
SELECT is(pg_temp.left_behind(1), '0 0 0 0 0 0 0 0 0 0', 'C40-13 none of it is left');
SELECT is((SELECT string_agg(bucket || ':' || path, ' ' ORDER BY path) FROM public.media_deletions WHERE path LIKE 'e1000000%'),
  'order-images:e1000000-0000-4000-8000-000000000001/never-attached.png order-images:e1000000-0000-4000-8000-000000000001/order.png '
  || 'order-images:e1000000-0000-4000-8000-000000000001/request/a.png order-proofs:e1000000-0000-4000-8000-000000000003/door-1.png',
  'C40-14 every photo is queued once: order, request, delivery, and one never attached');
SELECT is((SELECT concat_ws('/', display_name, phone, login_id, is_active) FROM public.profiles WHERE id = 'e1000000-0000-4000-8000-000000000001'), 'Deleted customer/f', 'C40-15 no name or number');
SELECT is((SELECT concat_ws('/', email, phone, encrypted_password) FROM auth.users WHERE id = 'e1000000-0000-4000-8000-000000000001'), '', 'C40-16 no sign-in details');
SELECT is((SELECT address_snapshot::text || coalesce(customer_note, '') FROM public.orders WHERE id = 'f1000000-0000-4000-8000-000000000001'), '{"deleted": true}', 'C40-17 no address or note on the order');
SELECT is((SELECT grand_total_paise FROM public.orders WHERE id = 'f1000000-0000-4000-8000-000000000001'), 100::bigint, 'C40-18 the amount stays for the accounts');
SELECT is((SELECT count(*) FROM public.order_items WHERE order_id = 'f1000000-0000-4000-8000-000000000001'), 1::bigint, 'C40-19 and so do the items');
SELECT is((SELECT count(*) FROM public.audit_logs WHERE (before::text || after::text) LIKE '%999904001%' OR (before::text || after::text) LIKE '%QA Person 1%'), 0::bigint, 'C40-20 the audit log has no name or number');
SELECT is(public.delete_my_account('DELETE') ->> 'error', 'NOT_ACTIVE', 'C40-21 a second time does nothing');

-- Nobody else.
SELECT is(pg_temp.left_behind(2), '1 1 1 1 1 1 1 2 1 1', 'C40-22 another customer keeps everything');
SELECT is((SELECT display_name || '/' || phone FROM public.profiles WHERE id = 'e1000000-0000-4000-8000-000000000002'), 'QA Person 2/999904002', 'C40-23 and their name and number');
SELECT is((SELECT count(*) FROM public.media_deletions WHERE path LIKE '%000000000002/%' OR path LIKE '%door-2%'), 0::bigint, 'C40-24 none of their photos is queued');
SELECT is((SELECT count(*) FROM storage.objects WHERE name LIKE 'e1000000%'), 3::bigint, 'C40-25 files are left to the Storage API');

-- The clean-up worker.
SET LOCAL ROLE service_role;
SELECT is((SELECT count(*) FROM public.media_deletions WHERE path LIKE 'e1000000%'), 4::bigint, 'C40-26 the worker reads the list');
SELECT lives_ok($$UPDATE public.media_deletions SET attempts = attempts + 1 WHERE path LIKE 'e1000000%'$$, 'C40-27 counts a failed try');
SELECT lives_ok($$DELETE FROM public.media_deletions WHERE path LIKE 'e1000000%'$$, 'C40-28 and clears what is done');
SELECT throws_ok($$INSERT INTO public.media_deletions(bucket, path) VALUES ('order-proofs', 'x')$$, '42501', NULL, 'C40-29 but cannot add to it');
RESET ROLE;
SELECT throws_ok($$INSERT INTO public.media_deletions(bucket, path) VALUES ('product-images', 'x')$$, '23514', NULL, 'C40-30 shop pictures can never be queued');
SELECT lives_ok($$SELECT public.trigger_media_cleanup()$$, 'C40-31 with nothing waiting the clean-up does nothing');
SELECT is((SELECT count(*) FROM cron.job WHERE jobname = 'cleanup-media-every-5-minutes'), 1::bigint, 'C40-32 it is scheduled');

-- The same number can start again.
INSERT INTO auth.users(id, phone, aud, role) VALUES ('e1000000-0000-4000-8000-000000000009', '999904001', 'authenticated', 'authenticated');
SELECT is((SELECT count(*) FROM auth.users WHERE phone = '999904001'), 1::bigint, 'C40-33 the same number can sign up afresh');

SELECT * FROM finish();
ROLLBACK;
