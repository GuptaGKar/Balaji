-- pgTAP 064: referrer coupons by referral count, and expiry set per coupon.
BEGIN;
CREATE EXTENSION IF NOT EXISTS pgtap WITH SCHEMA extensions;
SET LOCAL search_path = public, extensions;
SELECT plan(10);

INSERT INTO auth.users (instance_id, id, aud, role, email, encrypted_password, email_confirmed_at, created_at, updated_at) VALUES
  ('00000000-0000-0000-0000-000000000000', '64000000-0000-4000-8000-000000000001', 'authenticated', 'authenticated', 'm064-1@test.invalid', 'x', now(), now(), now()),
  ('00000000-0000-0000-0000-000000000000', '64000000-0000-4000-8000-000000000002', 'authenticated', 'authenticated', 'm064-2@test.invalid', 'x', now(), now(), now()),
  ('00000000-0000-0000-0000-000000000000', '64000000-0000-4000-8000-000000000003', 'authenticated', 'authenticated', 'm064-3@test.invalid', 'x', now(), now(), now()),
  ('00000000-0000-0000-0000-000000000000', '64000000-0000-4000-8000-000000000004', 'authenticated', 'authenticated', 'm064-4@test.invalid', 'x', now(), now(), now()),
  ('00000000-0000-0000-0000-000000000000', '64000000-0000-4000-8000-000000000005', 'authenticated', 'authenticated', 'm064-5@test.invalid', 'x', now(), now(), now());
INSERT INTO public.profiles (id, role, display_name, is_active) VALUES
  ('64000000-0000-4000-8000-000000000001', 'customer', 'M064 1', true),
  ('64000000-0000-4000-8000-000000000002', 'customer', 'M064 2', true),
  ('64000000-0000-4000-8000-000000000003', 'customer', 'M064 3', true),
  ('64000000-0000-4000-8000-000000000004', 'customer', 'M064 4', true),
  ('64000000-0000-4000-8000-000000000005', 'manager', 'M064 5', true)
ON CONFLICT (id) DO UPDATE SET role = EXCLUDED.role, is_active = true;

UPDATE public.referral_settings SET enabled = true, coupon_expiry_days = 30, referee_expiry_days = 7,
  referee_reward_type = 'percent_off', referee_reward_value = 5 WHERE id = true;
DELETE FROM public.referral_tiers;

-- The manager sets the rules, as the web dashboard does.
SET LOCAL ROLE authenticated;
SET LOCAL request.jwt.claims = '{"sub":"64000000-0000-4000-8000-000000000005","role":"authenticated"}';
INSERT INTO public.referral_tiers (referral_count, discount_type, discount_value, expiry_days)
VALUES (1, 'rupees_off', 2000, 10), (3, 'percent_off', 25, 60);
SELECT is((SELECT count(*)::int FROM public.referral_tiers), 2, 'M64-01 a manager can set coupons by referral count');

SET LOCAL request.jwt.claims = '{"sub":"64000000-0000-4000-8000-000000000002","role":"authenticated"}';
SELECT is((SELECT count(*)::int FROM public.referral_tiers), 0, 'M64-02 a customer cannot read them');
SELECT throws_ok($$INSERT INTO public.referral_tiers (referral_count, discount_type, discount_value) VALUES (9, 'percent_off', 90)$$,
  '42501', NULL, 'M64-03 nor add one');
RESET ROLE;
RESET request.jwt.claims;

INSERT INTO public.referral_codes (user_id, code) VALUES ('64000000-0000-4000-8000-000000000001', 'M064CODE');
INSERT INTO public.referral_redemptions (referrer_id, referee_id, code) VALUES
  ('64000000-0000-4000-8000-000000000001', '64000000-0000-4000-8000-000000000002', 'M064CODE'), ('64000000-0000-4000-8000-000000000001', '64000000-0000-4000-8000-000000000003', 'M064CODE'), ('64000000-0000-4000-8000-000000000001', '64000000-0000-4000-8000-000000000004', 'M064CODE');
INSERT INTO public.orders (public_order_number, customer_id, address_snapshot, status)
SELECT 'M064-' || right(id::text, 1), id, '{}'::jsonb, 'pending_review'
  FROM public.profiles WHERE id IN ('64000000-0000-4000-8000-000000000002', '64000000-0000-4000-8000-000000000003', '64000000-0000-4000-8000-000000000004');

CREATE FUNCTION pg_temp.earned() RETURNS text LANGUAGE sql AS $$
  SELECT coalesce(string_agg(concat_ws(':', r.tier_count, c.discount_type, c.discount_value,
                                       round(extract(epoch FROM c.expires_at - now()) / 86400)), ',' ORDER BY r.tier_count), '')
    FROM public.referral_rewards r JOIN public.coupons c ON c.id = r.coupon_id
   WHERE r.user_id = '64000000-0000-4000-8000-000000000001' $$;

SELECT is(pg_temp.earned(), '', 'M64-04 nothing is released before a delivery');
UPDATE public.orders SET status = 'delivered' WHERE public_order_number = 'M064-2';
SELECT is(pg_temp.earned(), '1:rupees_off:2000:10', 'M64-05 the first delivered referral gives the first coupon with its own expiry');
SELECT is((SELECT round(extract(epoch FROM c.expires_at - now()) / 86400)::int || ':' || c.discount_value
             FROM public.referral_rewards r JOIN public.coupons c ON c.id = r.coupon_id
            WHERE r.user_id = '64000000-0000-4000-8000-000000000002'), '7:5', 'M64-06 the new customer gets their coupon with its own expiry');
UPDATE public.orders SET status = 'delivered' WHERE public_order_number = 'M064-3';
SELECT is(pg_temp.earned(), '1:rupees_off:2000:10', 'M64-07 a count with no coupon set gives nothing');
UPDATE public.orders SET status = 'delivered' WHERE public_order_number = 'M064-4';
SELECT is(pg_temp.earned(), '1:rupees_off:2000:10,3:percent_off:25:60', 'M64-08 the third referral gives the third coupon');

-- Scratch card: the reward's own expiry wins over the programme default.
UPDATE public.scratch_card_settings SET enabled = true, orders_per_card = 1, reward_expiry_days = 30 WHERE id = true;
UPDATE public.scratch_card_rewards SET active = false;
INSERT INTO public.scratch_card_rewards (title, discount_type, discount_value, expiry_days) VALUES ('M064', 'percent_off', 15, 3);
INSERT INTO public.orders (public_order_number, customer_id, address_snapshot, status) VALUES ('M064-S', '64000000-0000-4000-8000-000000000002', '{}', 'pending_review');
UPDATE public.orders SET status = 'delivered' WHERE public_order_number = 'M064-S';
SELECT set_config('request.jwt.claims', '{"sub":"64000000-0000-4000-8000-000000000002","role":"authenticated"}', true);
SELECT set_config('q.reveal', public.scratch_my_card((SELECT id FROM public.scratch_cards WHERE user_id = '64000000-0000-4000-8000-000000000002' LIMIT 1))::text, true);
SELECT is(current_setting('q.reveal')::jsonb ->> 'success', 'true', 'M64-09 the card can be scratched');
SELECT is(round(extract(epoch FROM (current_setting('q.reveal')::jsonb ->> 'coupon_expires_at')::timestamptz - now()) / 86400)::int,
  3, 'M64-10 and its coupon expires when the reward says');

SELECT * FROM finish();
ROLLBACK;
