-- pgTAP 069: what the app is told about referral rewards, coupon notifications, retry, and codes.
BEGIN;
CREATE EXTENSION IF NOT EXISTS pgtap WITH SCHEMA extensions;
SET LOCAL search_path = public, extensions;
SELECT plan(14);

INSERT INTO auth.users (instance_id, id, aud, role, email, encrypted_password, email_confirmed_at, created_at, updated_at)
SELECT '00000000-0000-0000-0000-000000000000', ('69000000-0000-4000-8000-00000000000' || n)::uuid,
       'authenticated', 'authenticated', 'm069-' || n || '@test.invalid', 'x', now(), now(), now() FROM generate_series(1, 3) n;
INSERT INTO public.profiles (id, role, display_name, is_active)
SELECT ('69000000-0000-4000-8000-00000000000' || n)::uuid, 'customer', 'M069 ' || n, true FROM generate_series(1, 3) n
ON CONFLICT (id) DO UPDATE SET role = EXCLUDED.role, is_active = true;
INSERT INTO public.products (id, sku, name, quantity_type, price_paise, price_basis_qty, unit_label, step_qty, min_qty, stock_qty)
VALUES ('69000000-0000-4000-8000-0000000000a1', 'M069-1', 'M069 Gift', 'PACKED', 5000, 1, 'pack', 1, 1, 10);
INSERT INTO public.referral_codes (user_id, code) VALUES
  ('69000000-0000-4000-8000-000000000001', 'BPSM69ONE'), ('69000000-0000-4000-8000-000000000002', 'BPSM69TWO');

UPDATE public.referral_settings SET enabled = false, referee_reward_type = 'rupees_off', referee_reward_value = 3000,
  referee_min_order_paise = 20000, referee_max_discount_paise = NULL, referee_free_item_product_ids = '{}' WHERE id = true;
DELETE FROM public.referral_tiers;
INSERT INTO public.referral_tiers (referral_count, discount_type, discount_value, max_discount_paise, free_item_product_ids, active) VALUES
  (3, 'free_item', 0, NULL, ARRAY['69000000-0000-4000-8000-0000000000a1'::uuid], true),
  (1, 'percent_off', 10, 10000, '{}', true),
  (5, 'percent_off', 50, NULL, '{}', false);

CREATE FUNCTION pg_temp.me(n int) RETURNS void LANGUAGE sql AS $$
  SELECT set_config('request.jwt.claims', json_build_object('sub', '69000000-0000-4000-8000-00000000000' || n, 'role', 'authenticated')::text, true) $$;
CREATE FUNCTION pg_temp.deliver(n int, k text) RETURNS void LANGUAGE sql AS $$
  SELECT set_config('request.jwt.claims', '', true);
  INSERT INTO public.orders (public_order_number, customer_id, address_snapshot, status)
  VALUES (k, ('69000000-0000-4000-8000-00000000000' || n)::uuid, '{}', 'pending_review');
  UPDATE public.orders SET status = 'delivered' WHERE public_order_number = k $$;

SELECT pg_temp.me(1);
SELECT is(public.get_my_referral_summary() -> 'offers', '[]'::jsonb, 'M69-01 nothing is promised while referrals are off');
UPDATE public.referral_settings SET enabled = true WHERE id = true;
SELECT is(public.get_my_referral_summary() -> 'friend_offer' ->> 'discount_value', '3000', 'M69-02 the summary says what a friend gets');
SELECT is((SELECT string_agg(o ->> 'referral_count', ',') FROM jsonb_array_elements(public.get_my_referral_summary() -> 'offers') o),
  '1,3', 'M69-03 and what each number of friends earns, without the switched-off ones');
SELECT is(public.get_my_referral_summary() #>> '{offers,1,free_item_names,0}', 'M069 Gift', 'M69-04 a free item is named');

SELECT pg_temp.me(2);
SELECT is(public.enter_referral_code(' bps-m69 one ') ->> 'success', 'true', 'M69-05 a code copied with spaces or a dash works');
SELECT pg_temp.me(1);
SELECT is(public.enter_referral_code('BPSM69TWO') ->> 'error', 'FRIEND_USED_YOURS', 'M69-06 two customers cannot refer each other');
SELECT is((SELECT count(*)::int FROM public.push_queue WHERE data ->> 'type' = 'referral_reward' AND user_id::text LIKE '69000000-%'), 0,
  'M69-07 no coupon notification before the delivery');

SELECT pg_temp.deliver(2, 'M069-A');
SELECT is((SELECT count(DISTINCT user_id)::int FROM public.push_queue WHERE data ->> 'type' = 'referral_reward' AND user_id::text LIKE '69000000-%'), 2,
  'M69-08 both customers are told about their coupon');
SELECT ok((SELECT bool_and(q.body LIKE '%' || c.code || '%') FROM public.push_queue q
   JOIN public.coupons c ON c.owner_user_id = q.user_id
  WHERE q.data ->> 'type' = 'referral_reward' AND q.user_id::text LIKE '69000000-%'), 'M69-09 each with their own code');
SELECT pg_temp.deliver(2, 'M069-B');
SELECT is((SELECT count(*)::int FROM public.push_queue WHERE data ->> 'type' = 'referral_reward' AND user_id::text LIKE '69000000-%'), 2,
  'M69-10 and only once');

-- The first delivery cannot issue the coupon; the order must still be delivered.
SELECT pg_temp.me(3);
SELECT is(public.enter_referral_code('BPSM69ONE') ->> 'success', 'true', 'M69-11 another friend joins');
ALTER TABLE public.referral_rewards ADD CONSTRAINT m069_break CHECK (user_id <> '69000000-0000-4000-8000-000000000003') NOT VALID;
SELECT pg_temp.deliver(3, 'M069-C');
SELECT is((SELECT o.status::text || ':' || r.status FROM public.orders o JOIN public.referral_redemptions r ON r.referee_id = o.customer_id
            WHERE o.public_order_number = 'M069-C'), 'delivered:pending', 'M69-12 a failed reward does not stop the delivery');
ALTER TABLE public.referral_rewards DROP CONSTRAINT m069_break;
SELECT pg_temp.deliver(3, 'M069-D');
SELECT is((SELECT r.status || ':' || (SELECT count(*) FROM public.referral_rewards w WHERE w.user_id = r.referee_id)
             FROM public.referral_redemptions r WHERE r.referee_id = '69000000-0000-4000-8000-000000000003'), 'rewarded:1',
  'M69-13 and is given at the next one');
SELECT ok(NOT has_function_privilege('authenticated', 'public.grant_referral_reward(uuid,text,uuid,text,bigint,bigint,bigint,uuid[],bigint,integer,integer)', 'EXECUTE')
  AND NOT has_function_privilege('anon', 'public.get_my_referral_summary()', 'EXECUTE'), 'M69-14 permissions are unchanged');
SELECT * FROM finish();
ROLLBACK;
