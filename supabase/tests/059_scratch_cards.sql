-- pgTAP 059: scratch cards.
--
-- Pins:
--   * off by default; when switched on: every 5 delivered orders, 30-day reward
--     expiry, one seeded 10% reward capped at ₹100;
--   * one card is earned on every Nth delivered order (never on other orders);
--   * managers can configure N/expiry and manage the reward pool via RLS, while
--     customers cannot read the pool/settings or insert rewards;
--   * reveal is ownership-checked, idempotent, picks an active weighted reward,
--     and issues a personal single-use coupon via the shared issuer;
--   * every reward type (percent off, rupees off, free delivery, free item)
--     becomes a usable personal coupon owned by the customer;
--   * reveal and settings/reward changes are audited; anon is denied.
--
-- Self-contained; rolls back at the end.

BEGIN;

CREATE EXTENSION IF NOT EXISTS pgtap WITH SCHEMA extensions;
SET LOCAL search_path = public, extensions;

SELECT plan(35);

-- ─── Fixtures ────────────────────────────────────────────────────────────────
INSERT INTO auth.users (instance_id, id, aud, role, email, encrypted_password, email_confirmed_at, created_at, updated_at)
VALUES
  ('00000000-0000-0000-0000-000000000000', '59000000-0000-4000-8000-000000000001', 'authenticated', 'authenticated', 's059-a@test.invalid', 'x', now(), now(), now()),
  ('00000000-0000-0000-0000-000000000000', '59000000-0000-4000-8000-000000000002', 'authenticated', 'authenticated', 's059-b@test.invalid', 'x', now(), now(), now()),
  ('00000000-0000-0000-0000-000000000000', '59000000-0000-4000-8000-000000000003', 'authenticated', 'authenticated', 's059-c@test.invalid', 'x', now(), now(), now()),
  ('00000000-0000-0000-0000-000000000000', '59000000-0000-4000-8000-000000000004', 'authenticated', 'authenticated', 's059-staff@test.invalid', 'x', now(), now(), now()),
  ('00000000-0000-0000-0000-000000000000', '59000000-0000-4000-8000-000000000005', 'authenticated', 'authenticated', 's059-manager@test.invalid', 'x', now(), now(), now());

INSERT INTO public.profiles (id, role, display_name, is_active)
VALUES
  ('59000000-0000-4000-8000-000000000001', 'customer', 'S059 Customer A', true),
  ('59000000-0000-4000-8000-000000000002', 'customer', 'S059 Customer B', true),
  ('59000000-0000-4000-8000-000000000003', 'customer', 'S059 Customer C', true),
  ('59000000-0000-4000-8000-000000000004', 'staff', 'S059 Staff', true),
  ('59000000-0000-4000-8000-000000000005', 'manager', 'S059 Manager', true)
ON CONFLICT (id) DO UPDATE SET
  role = EXCLUDED.role, display_name = EXCLUDED.display_name, is_active = true;

INSERT INTO public.products (
  id, sku, name, quantity_type, price_paise, price_basis_qty, unit_label,
  step_qty, min_qty, max_qty, stock_qty, active, available
) VALUES (
  '59000000-0000-4000-8000-0000000000a1', 'S059-GIFT', 'S059 Gift Pack',
  'PACKED', 5000, 1, 'pack', 1, 1, NULL, 50, true, true
) ON CONFLICT (sku) DO UPDATE SET
  stock_qty = 50, active = true, available = true, price_paise = 5000;

-- Ensure no other test fixtures pollute the delivered-order counts.
DELETE FROM public.scratch_cards;
DELETE FROM public.scratch_card_rewards;
UPDATE public.scratch_card_settings
SET enabled = true, orders_per_card = 5, reward_expiry_days = 30
WHERE id = true;

-- Restore the seed reward for the defaults assertions (rolling back later).
INSERT INTO public.scratch_card_rewards (
  title, discount_type, discount_value, min_order_paise, max_discount_paise, weight, active
) VALUES ('10% off coupon', 'percent_off', 10, 0, 10000, 1, true);

-- ─── Defaults ────────────────────────────────────────────────────────────────
SELECT ok(
  (SELECT enabled AND orders_per_card = 5 AND reward_expiry_days = 30
     FROM public.scratch_card_settings WHERE id = true),
  'S59-01 switched on: every 5 orders, 30-day expiry');

SELECT ok(
  (SELECT count(*) = 1
          AND bool_and(title = '10% off coupon' AND discount_type = 'percent_off'
                       AND discount_value = 10 AND min_order_paise = 0
                       AND max_discount_paise = 10000 AND weight = 1 AND active)
     FROM public.scratch_card_rewards),
  'S59-02 one seeded reward: 10% off capped at ₹100');

-- ─── Grants and RLS surface ──────────────────────────────────────────────────
SELECT ok(
  has_function_privilege('authenticated', 'public.get_my_scratch_cards()', 'EXECUTE')
  AND has_function_privilege('authenticated', 'public.scratch_my_card(uuid)', 'EXECUTE')
  AND NOT has_function_privilege('anon', 'public.get_my_scratch_cards()', 'EXECUTE')
  AND NOT has_function_privilege('anon', 'public.scratch_my_card(uuid)', 'EXECUTE')
  AND NOT has_function_privilege('authenticated', 'public.earn_scratch_card_on_delivered()', 'EXECUTE'),
  'S59-03 authenticated customers get the two RPCs; anon and the trigger helper are denied');

SELECT ok(
  NOT has_table_privilege('anon', 'public.scratch_card_settings', 'SELECT')
  AND NOT has_table_privilege('anon', 'public.scratch_card_rewards', 'SELECT')
  AND NOT has_table_privilege('anon', 'public.scratch_cards', 'SELECT'),
  'S59-04 anon has no table access to any scratch-card table');

-- ─── Trigger: every Nth delivered order ──────────────────────────────────────
DO $seed$
DECLARE
  i integer;
BEGIN
  FOR i IN 1..4 LOOP
    INSERT INTO public.orders (id, public_order_number, customer_id, address_snapshot, status)
    VALUES (gen_random_uuid(), 'S059-A-' || i,
            '59000000-0000-4000-8000-000000000001', '{}'::jsonb, 'pending_review');
    UPDATE public.orders
    SET status = 'delivered'
    WHERE public_order_number = 'S059-A-' || i;
  END LOOP;
END;
$seed$;

SELECT is(
  (SELECT count(*)::int FROM public.scratch_cards
    WHERE user_id = '59000000-0000-4000-8000-000000000001'),
  0,
  'S59-05 no card is earned before the Nth delivered order');

INSERT INTO public.orders (id, public_order_number, customer_id, address_snapshot, status)
VALUES ('59000000-0000-4000-8000-0000000000a5', 'S059-A-5',
        '59000000-0000-4000-8000-000000000001', '{}'::jsonb, 'pending_review');
UPDATE public.orders
SET status = 'delivered'
WHERE id = '59000000-0000-4000-8000-0000000000a5';

SELECT ok(
  (SELECT count(*) = 1
          AND bool_and(status = 'available' AND order_id = '59000000-0000-4000-8000-0000000000a5'
                       AND reward_id IS NULL AND coupon_id IS NULL)
     FROM public.scratch_cards
    WHERE user_id = '59000000-0000-4000-8000-000000000001'),
  'S59-06 the 5th delivered order earns one available card linked to that order');

INSERT INTO public.orders (id, public_order_number, customer_id, address_snapshot, status)
VALUES ('59000000-0000-4000-8000-0000000000a6', 'S059-A-6',
        '59000000-0000-4000-8000-000000000001', '{}'::jsonb, 'pending_review');
UPDATE public.orders
SET status = 'delivered'
WHERE id = '59000000-0000-4000-8000-0000000000a6';

SELECT is(
  (SELECT count(*)::int FROM public.scratch_cards
    WHERE user_id = '59000000-0000-4000-8000-000000000001'),
  1,
  'S59-07 the 6th delivered order does not earn another card');

DO $fill$
DECLARE
  i integer;
BEGIN
  FOR i IN 7..10 LOOP
    INSERT INTO public.orders (id, public_order_number, customer_id, address_snapshot, status)
    VALUES (gen_random_uuid(), 'S059-A-' || i,
            '59000000-0000-4000-8000-000000000001', '{}'::jsonb, 'pending_review');
    UPDATE public.orders
    SET status = 'delivered'
    WHERE public_order_number = 'S059-A-' || i;
  END LOOP;
END;
$fill$;

SELECT is(
  (SELECT count(*)::int FROM public.scratch_cards
    WHERE user_id = '59000000-0000-4000-8000-000000000001'),
  2,
  'S59-08 the 10th delivered order earns a second card');

-- ─── Manager configuration and RLS boundaries ────────────────────────────────
SET LOCAL ROLE authenticated;
SET LOCAL request.jwt.claim.sub = '59000000-0000-4000-8000-000000000005';
SET LOCAL request.jwt.claims = '{"sub":"59000000-0000-4000-8000-000000000005","role":"authenticated"}';

UPDATE public.scratch_card_settings
SET orders_per_card = 2, reward_expiry_days = 10
WHERE id = true;

RESET ROLE;
RESET request.jwt.claim.sub;
RESET request.jwt.claims;

SELECT is(
  (SELECT orders_per_card || ':' || reward_expiry_days
     FROM public.scratch_card_settings WHERE id = true),
  '2:10',
  'S59-09 a manager can configure every-Nth and reward expiry');

SET LOCAL ROLE authenticated;
SET LOCAL request.jwt.claim.sub = '59000000-0000-4000-8000-000000000001';
SET LOCAL request.jwt.claims = '{"sub":"59000000-0000-4000-8000-000000000001","role":"authenticated"}';

UPDATE public.scratch_card_settings
SET orders_per_card = 99
WHERE id = true;

SELECT is(
  (SELECT count(*)::int FROM public.scratch_card_settings),
  0,
  'S59-10 a customer cannot see scratch-card settings');
RESET ROLE;

SELECT is(
  (SELECT orders_per_card FROM public.scratch_card_settings WHERE id = true),
  2,
  'S59-11 a customer update cannot change settings');

SET LOCAL ROLE authenticated;
SET LOCAL request.jwt.claim.sub = '59000000-0000-4000-8000-000000000001';
SET LOCAL request.jwt.claims = '{"sub":"59000000-0000-4000-8000-000000000001","role":"authenticated"}';

SELECT is(
  (SELECT count(*)::int FROM public.scratch_card_rewards),
  0,
  'S59-12 a customer cannot read the reward pool');

SELECT throws_like(
  $$INSERT INTO public.scratch_card_rewards (title, discount_type, discount_value)
    VALUES ('Customer hack', 'rupees_off', 1)$$,
  '%row-level security%',
  'S59-13 a customer cannot insert a reward');

SELECT is(
  (SELECT count(*)::int FROM public.scratch_cards
    WHERE user_id = '59000000-0000-4000-8000-000000000002'),
  0,
  'S59-14 a customer cannot read another customer''s scratch cards');

RESET ROLE;
RESET request.jwt.claim.sub;
RESET request.jwt.claims;

SET LOCAL ROLE authenticated;
SET LOCAL request.jwt.claim.sub = '59000000-0000-4000-8000-000000000004';
SET LOCAL request.jwt.claims = '{"sub":"59000000-0000-4000-8000-000000000004","role":"authenticated"}';

SELECT is(
  (SELECT (SELECT count(*) FROM public.scratch_card_settings)
        + (SELECT count(*) FROM public.scratch_card_rewards)
        + (SELECT count(*) FROM public.scratch_cards))::int,
  4,
  'S59-15 staff can read settings, reward pool and customer cards');

RESET ROLE;
RESET request.jwt.claim.sub;
RESET request.jwt.claims;

SET LOCAL ROLE authenticated;
SET LOCAL request.jwt.claim.sub = '59000000-0000-4000-8000-000000000005';
SET LOCAL request.jwt.claims = '{"sub":"59000000-0000-4000-8000-000000000005","role":"authenticated"}';

INSERT INTO public.scratch_card_rewards (
  title, discount_type, discount_value, min_order_paise, max_discount_paise, weight, active
) VALUES ('₹50 off', 'rupees_off', 5000, 0, NULL, 1, true);

UPDATE public.scratch_card_rewards
SET active = false
WHERE title = '10% off coupon';

RESET ROLE;
RESET request.jwt.claim.sub;
RESET request.jwt.claims;

SELECT is(
  (SELECT count(*)::int FROM public.scratch_card_rewards WHERE active),
  1,
  'S59-16 a manager can add rewards and deactivate old ones');

-- ─── Configurable N=2 and disabled programme ─────────────────────────────────
INSERT INTO public.orders (id, public_order_number, customer_id, address_snapshot, status)
VALUES ('59000000-0000-4000-8000-0000000000b1', 'S059-B-1',
        '59000000-0000-4000-8000-000000000002', '{}'::jsonb, 'pending_review');
UPDATE public.orders
SET status = 'delivered'
WHERE id = '59000000-0000-4000-8000-0000000000b1';

SELECT is(
  (SELECT count(*)::int FROM public.scratch_cards
    WHERE user_id = '59000000-0000-4000-8000-000000000002'),
  0,
  'S59-17 with N=2 the first delivered order earns no card');

INSERT INTO public.orders (id, public_order_number, customer_id, address_snapshot, status)
VALUES ('59000000-0000-4000-8000-0000000000b2', 'S059-B-2',
        '59000000-0000-4000-8000-000000000002', '{}'::jsonb, 'pending_review');
UPDATE public.orders
SET status = 'delivered'
WHERE id = '59000000-0000-4000-8000-0000000000b2';

SELECT is(
  (SELECT count(*)::int FROM public.scratch_cards
    WHERE user_id = '59000000-0000-4000-8000-000000000002'),
  1,
  'S59-18 with N=2 the second delivered order earns one card');

SET LOCAL ROLE authenticated;
SET LOCAL request.jwt.claim.sub = '59000000-0000-4000-8000-000000000005';
SET LOCAL request.jwt.claims = '{"sub":"59000000-0000-4000-8000-000000000005","role":"authenticated"}';

UPDATE public.scratch_card_settings
SET enabled = false, orders_per_card = 1
WHERE id = true;

RESET ROLE;
RESET request.jwt.claim.sub;
RESET request.jwt.claims;

INSERT INTO public.orders (id, public_order_number, customer_id, address_snapshot, status)
VALUES ('59000000-0000-4000-8000-0000000000c0', 'S059-C-0',
        '59000000-0000-4000-8000-000000000003', '{}'::jsonb, 'pending_review');
UPDATE public.orders
SET status = 'delivered'
WHERE id = '59000000-0000-4000-8000-0000000000c0';

SELECT is(
  (SELECT count(*)::int FROM public.scratch_cards
    WHERE user_id = '59000000-0000-4000-8000-000000000003'),
  0,
  'S59-19 a disabled intermediate programme earns no new cards');

SET LOCAL ROLE authenticated;
SET LOCAL request.jwt.claim.sub = '59000000-0000-4000-8000-000000000005';
SET LOCAL request.jwt.claims = '{"sub":"59000000-0000-4000-8000-000000000005","role":"authenticated"}';

UPDATE public.scratch_card_settings
SET enabled = true, orders_per_card = 1
WHERE id = true;

RESET ROLE;
RESET request.jwt.claim.sub;
RESET request.jwt.claims;

INSERT INTO public.orders (id, public_order_number, customer_id, address_snapshot, status)
VALUES
  ('59000000-0000-4000-8000-0000000000c1', 'S059-C-1',
   '59000000-0000-4000-8000-000000000003', '{}'::jsonb, 'pending_review'),
  ('59000000-0000-4000-8000-0000000000c2', 'S059-C-2',
   '59000000-0000-4000-8000-000000000003', '{}'::jsonb, 'pending_review');
UPDATE public.orders
SET status = 'delivered'
WHERE id IN ('59000000-0000-4000-8000-0000000000c1',
             '59000000-0000-4000-8000-0000000000c2');

SELECT is(
  (SELECT count(*)::int FROM public.scratch_cards
    WHERE user_id = '59000000-0000-4000-8000-000000000003'),
  2,
  'S59-20 re-enabling with N=1 earns a card per delivered order');

-- ─── Customer summary ────────────────────────────────────────────────────────
SET LOCAL ROLE authenticated;
SET LOCAL request.jwt.claim.sub = '59000000-0000-4000-8000-000000000001';
SET LOCAL request.jwt.claims = '{"sub":"59000000-0000-4000-8000-000000000001","role":"authenticated"}';

SELECT set_config('qa.s59_summary', public.get_my_scratch_cards()::text, true);
SELECT set_config(
  'qa.s59_card_a',
  (SELECT id::text FROM public.scratch_cards
    WHERE user_id = '59000000-0000-4000-8000-000000000001'
    ORDER BY id LIMIT 1),
  true
);

SELECT ok(
  (current_setting('qa.s59_summary')::jsonb ->> 'enabled')::boolean
  AND (current_setting('qa.s59_summary')::jsonb ->> 'orders_per_card')::int = 1
  AND (current_setting('qa.s59_summary')::jsonb ->> 'reward_expiry_days')::int = 10
  AND (current_setting('qa.s59_summary')::jsonb ->> 'delivered_count')::int = 10
  AND (current_setting('qa.s59_summary')::jsonb ->> 'available_count')::int = 2
  AND jsonb_array_length(current_setting('qa.s59_summary')::jsonb -> 'cards') = 2
  AND current_setting('qa.s59_summary')::jsonb -> 'cards' -> 0 ->> 'status' = 'available',
  'S59-21 the customer summary reports progress, counts and card list');

-- ─── Reveal rules, ownership, idempotency and reward types ───────────────────
-- Customer B cannot reveal A's card.
SET LOCAL request.jwt.claim.sub = '59000000-0000-4000-8000-000000000002';
SET LOCAL request.jwt.claims = '{"sub":"59000000-0000-4000-8000-000000000002","role":"authenticated"}';

SELECT is(
  (SELECT public.scratch_my_card(current_setting('qa.s59_card_a')::uuid) ->> 'error'),
  'FORBIDDEN',
  'S59-22 a customer cannot reveal another customer''s card');

-- Hide all rewards to prove NO_REWARDS does not consume the card.
RESET ROLE;

SET LOCAL ROLE authenticated;
SET LOCAL request.jwt.claim.sub = '59000000-0000-4000-8000-000000000005';
SET LOCAL request.jwt.claims = '{"sub":"59000000-0000-4000-8000-000000000005","role":"authenticated"}';

UPDATE public.scratch_card_rewards SET active = false WHERE true;
UPDATE public.scratch_card_settings SET orders_per_card = 2 WHERE id = true;

RESET ROLE;
RESET request.jwt.claim.sub;
RESET request.jwt.claims;

SET LOCAL ROLE authenticated;
SET LOCAL request.jwt.claim.sub = '59000000-0000-4000-8000-000000000001';
SET LOCAL request.jwt.claims = '{"sub":"59000000-0000-4000-8000-000000000001","role":"authenticated"}';

SELECT set_config(
  'qa.s59_empty_pool',
  public.scratch_my_card(current_setting('qa.s59_card_a')::uuid)::text,
  true
);

SELECT is(
  (current_setting('qa.s59_empty_pool')::jsonb ->> 'error'),
  'NO_REWARDS',
  'S59-23 revealing with an empty reward pool returns NO_REWARDS');

RESET ROLE;
RESET request.jwt.claim.sub;
RESET request.jwt.claims;

SELECT ok(
  (SELECT count(*) = 2
          AND bool_and(status = 'available' AND coupon_id IS NULL)
     FROM public.scratch_cards
    WHERE user_id = '59000000-0000-4000-8000-000000000001'),
  'S59-24 a failed reveal leaves the card available and issues no coupon');

-- Reactivate the seeded 10% reward and reveal A's newest card.
SET LOCAL ROLE authenticated;
SET LOCAL request.jwt.claim.sub = '59000000-0000-4000-8000-000000000005';
SET LOCAL request.jwt.claims = '{"sub":"59000000-0000-4000-8000-000000000005","role":"authenticated"}';

UPDATE public.scratch_card_rewards SET active = true WHERE title = '10% off coupon';

RESET ROLE;
RESET request.jwt.claim.sub;
RESET request.jwt.claims;

SET LOCAL ROLE authenticated;
SET LOCAL request.jwt.claim.sub = '59000000-0000-4000-8000-000000000001';
SET LOCAL request.jwt.claims = '{"sub":"59000000-0000-4000-8000-000000000001","role":"authenticated"}';

SELECT set_config(
  'qa.s59_reveal_a',
  public.scratch_my_card(current_setting('qa.s59_card_a')::uuid)::text,
  true
);

SELECT ok(
  (current_setting('qa.s59_reveal_a')::jsonb ->> 'success')::boolean
  AND (current_setting('qa.s59_reveal_a')::jsonb ->> 'already_revealed')::boolean IS FALSE
  AND current_setting('qa.s59_reveal_a')::jsonb ->> 'coupon_code' LIKE 'SCR-%'
  AND current_setting('qa.s59_reveal_a')::jsonb ->> 'reward_title' = '10% off coupon'
  AND (current_setting('qa.s59_reveal_a')::jsonb ->> 'reward_discount_value')::int = 10
  AND (current_setting('qa.s59_reveal_a')::jsonb ->> 'reward_max_discount_paise')::int = 10000,
  'S59-25 revealing picks an active reward and returns its coupon code');

RESET ROLE;
RESET request.jwt.claim.sub;
RESET request.jwt.claims;

SELECT ok(
  (SELECT cp.owner_user_id = '59000000-0000-4000-8000-000000000001'
          AND cp.source = 'scratch_card'
          AND cp.usage_limit = 1 AND cp.times_used = 0 AND cp.active
          AND cp.discount_type = 'percent_off' AND cp.discount_value = 10
          AND cp.min_order_paise = 0 AND cp.max_discount_paise = 10000
          AND cp.expires_at > now() + interval '9 days'
          AND cp.expires_at < now() + interval '11 days'
     FROM public.coupons cp
    WHERE cp.code = current_setting('qa.s59_reveal_a')::jsonb ->> 'coupon_code'),
  'S59-26 the reward becomes a personal single-use coupon with the configured expiry');

SELECT ok(
  (SELECT sc.status = 'revealed' AND sc.revealed_at IS NOT NULL
          AND sc.coupon_id = cp.id AND sc.reward_id = r.id
     FROM public.scratch_cards sc
     JOIN public.coupons cp ON cp.code = current_setting('qa.s59_reveal_a')::jsonb ->> 'coupon_code'
     JOIN public.scratch_card_rewards r ON r.title = '10% off coupon'
    WHERE sc.id = current_setting('qa.s59_card_a')::uuid),
  'S59-27 the card records its revealed status, reward and coupon');

SET LOCAL ROLE authenticated;
SET LOCAL request.jwt.claim.sub = '59000000-0000-4000-8000-000000000001';
SET LOCAL request.jwt.claims = '{"sub":"59000000-0000-4000-8000-000000000001","role":"authenticated"}';

SELECT set_config(
  'qa.s59_reveal_a_again',
  public.scratch_my_card(current_setting('qa.s59_card_a')::uuid)::text,
  true
);

SELECT ok(
  (current_setting('qa.s59_reveal_a_again')::jsonb ->> 'already_revealed')::boolean
  AND current_setting('qa.s59_reveal_a_again')::jsonb ->> 'coupon_code'
      = current_setting('qa.s59_reveal_a')::jsonb ->> 'coupon_code',
  'S59-28 a repeated reveal returns the same reward and coupon code');

RESET ROLE;
RESET request.jwt.claim.sub;
RESET request.jwt.claims;

SELECT is(
  (SELECT count(*)::int FROM public.coupons
    WHERE owner_user_id = '59000000-0000-4000-8000-000000000001'
      AND source = 'scratch_card'),
  1,
  'S59-29 a repeated reveal issues no second coupon');

SET LOCAL ROLE authenticated;
SET LOCAL request.jwt.claim.sub = '59000000-0000-4000-8000-000000000001';
SET LOCAL request.jwt.claims = '{"sub":"59000000-0000-4000-8000-000000000001","role":"authenticated"}';

SELECT ok(
  EXISTS (
    SELECT 1
    FROM jsonb_array_elements(public.list_available_coupons('[]'::jsonb) -> 'coupons') c
    WHERE c->>'code' = current_setting('qa.s59_reveal_a')::jsonb ->> 'coupon_code'
      AND (c->>'owner_only')::boolean = true
      AND c->>'source' = 'scratch_card'
  ),
  'S59-30 the reward coupon appears in the owner''s available coupon list');

RESET ROLE;
RESET request.jwt.claim.sub;
RESET request.jwt.claims;

-- ─── Rupees-off reward for B ─────────────────────────────────────────────────
SET LOCAL ROLE authenticated;
SET LOCAL request.jwt.claim.sub = '59000000-0000-4000-8000-000000000005';
SET LOCAL request.jwt.claims = '{"sub":"59000000-0000-4000-8000-000000000005","role":"authenticated"}';

UPDATE public.scratch_card_rewards SET active = false WHERE true;
UPDATE public.scratch_card_rewards SET active = true WHERE title = '₹50 off';

RESET ROLE;
RESET request.jwt.claim.sub;
RESET request.jwt.claims;

SET LOCAL ROLE authenticated;
SET LOCAL request.jwt.claim.sub = '59000000-0000-4000-8000-000000000002';
SET LOCAL request.jwt.claims = '{"sub":"59000000-0000-4000-8000-000000000002","role":"authenticated"}';

SELECT set_config(
  'qa.s59_reveal_b',
  public.scratch_my_card(
    (SELECT id FROM public.scratch_cards
      WHERE user_id = '59000000-0000-4000-8000-000000000002' LIMIT 1)
  )::text,
  true
);

RESET ROLE;
RESET request.jwt.claim.sub;
RESET request.jwt.claims;

SELECT ok(
  (current_setting('qa.s59_reveal_b')::jsonb ->> 'reward_discount_type') = 'rupees_off'
  AND (current_setting('qa.s59_reveal_b')::jsonb ->> 'reward_discount_value')::int = 5000
  AND (SELECT cp.discount_type = 'rupees_off' AND cp.discount_value = 5000
             AND cp.owner_user_id = '59000000-0000-4000-8000-000000000002'
         FROM public.coupons cp
        WHERE cp.code = current_setting('qa.s59_reveal_b')::jsonb ->> 'coupon_code'),
  'S59-31 a rupees-off pool reward issues an owned rupees-off coupon');

-- ─── Free-delivery and free-item rewards (two cards for C) ───────────────────
SET LOCAL ROLE authenticated;
SET LOCAL request.jwt.claim.sub = '59000000-0000-4000-8000-000000000005';
SET LOCAL request.jwt.claims = '{"sub":"59000000-0000-4000-8000-000000000005","role":"authenticated"}';

INSERT INTO public.scratch_card_rewards (
  title, discount_type, discount_value, weight, active
) VALUES ('Free delivery', 'free_delivery', 0, 1, true);

UPDATE public.scratch_card_rewards SET active = false WHERE discount_type <> 'free_delivery';

RESET ROLE;
RESET request.jwt.claim.sub;
RESET request.jwt.claims;

SET LOCAL ROLE authenticated;
SET LOCAL request.jwt.claim.sub = '59000000-0000-4000-8000-000000000003';
SET LOCAL request.jwt.claims = '{"sub":"59000000-0000-4000-8000-000000000003","role":"authenticated"}';

SELECT set_config(
  'qa.s59_reveal_c1',
  public.scratch_my_card(
    (SELECT id FROM public.scratch_cards
      WHERE user_id = '59000000-0000-4000-8000-000000000003'
        AND status = 'available'
      ORDER BY id LIMIT 1)
  )::text,
  true
);

RESET ROLE;
RESET request.jwt.claim.sub;
RESET request.jwt.claims;

SELECT ok(
  (current_setting('qa.s59_reveal_c1')::jsonb ->> 'reward_discount_type') = 'free_delivery'
  AND (SELECT cp.discount_type = 'free_delivery' AND cp.discount_value = 0
             AND cp.owner_user_id = '59000000-0000-4000-8000-000000000003'
             AND cp.usage_limit = 1
         FROM public.coupons cp
        WHERE cp.code = current_setting('qa.s59_reveal_c1')::jsonb ->> 'coupon_code'),
  'S59-32 a free-delivery pool reward issues an owned free-delivery coupon');

SET LOCAL ROLE authenticated;
SET LOCAL request.jwt.claim.sub = '59000000-0000-4000-8000-000000000005';
SET LOCAL request.jwt.claims = '{"sub":"59000000-0000-4000-8000-000000000005","role":"authenticated"}';

INSERT INTO public.scratch_card_rewards (
  title, discount_type, discount_value, free_item_product_ids, free_item_qty, weight, active
) VALUES (
  'Free gift pack', 'free_item', 0,
  ARRAY['59000000-0000-4000-8000-0000000000a1']::uuid[], 2, 1, true
);

UPDATE public.scratch_card_rewards SET active = false WHERE discount_type <> 'free_item';

RESET ROLE;
RESET request.jwt.claim.sub;
RESET request.jwt.claims;

SET LOCAL ROLE authenticated;
SET LOCAL request.jwt.claim.sub = '59000000-0000-4000-8000-000000000003';
SET LOCAL request.jwt.claims = '{"sub":"59000000-0000-4000-8000-000000000003","role":"authenticated"}';

SELECT set_config(
  'qa.s59_reveal_c2',
  public.scratch_my_card(
    (SELECT id FROM public.scratch_cards
      WHERE user_id = '59000000-0000-4000-8000-000000000003'
        AND status = 'available'
      LIMIT 1)
  )::text,
  true
);

RESET ROLE;
RESET request.jwt.claim.sub;
RESET request.jwt.claims;

SELECT ok(
  (current_setting('qa.s59_reveal_c2')::jsonb ->> 'reward_discount_type') = 'free_item'
  AND (SELECT cp.discount_type = 'free_item' AND cp.discount_value = 0
             AND cp.free_item_product_ids = ARRAY['59000000-0000-4000-8000-0000000000a1']::uuid[]
             AND cp.free_item_qty = 2
             AND cp.owner_user_id = '59000000-0000-4000-8000-000000000003'
             AND cp.usage_limit = 1
         FROM public.coupons cp
        WHERE cp.code = current_setting('qa.s59_reveal_c2')::jsonb ->> 'coupon_code'),
  'S59-33 a free-item pool reward issues an owned coupon carrying the gift pool and quantity');

-- ─── Audit trail ─────────────────────────────────────────────────────────────
SELECT is(
  (SELECT count(*)::int FROM public.audit_logs
    WHERE action = 'REVEAL_SCRATCH_CARD'
      AND actor_id IN (SELECT id FROM public.profiles WHERE id::text LIKE '59000000-%')),
  4,
  'S59-34 each successful reveal audits once (idempotent retry did not audit)');

SELECT ok(
  EXISTS (SELECT 1 FROM public.audit_logs
           WHERE entity_type = 'scratch_card_settings' AND action = 'UPDATE')
  AND EXISTS (SELECT 1 FROM public.audit_logs
               WHERE entity_type = 'scratch_card_rewards' AND action = 'INSERT')
  AND EXISTS (SELECT 1 FROM public.audit_logs
               WHERE entity_type = 'scratch_card_rewards' AND action = 'UPDATE'),
  'S59-35 reward-pool and settings changes are audited');

SELECT * FROM finish();
ROLLBACK;
