-- pgTAP 058: referral codes, entry rules and both-sided rewards.
--
-- Pins:
--   * every customer can load a share code (created on first summary load);
--   * self-referral, invalid codes, double entry and entry after a delivered
--     order are refused;
--   * both sides receive one personal single-use coupon after the referee's first
--     delivered order, issued via issue_personal_coupon and visible in the
--     customer's coupon list;
--   * a user receives at most one referrer reward and one referee reward (max 2);
--   * a second delivered order does not re-trigger rewards;
--   * referral settings/tables are RLS-protected and the internal grant helper is
--     not executable by clients.
--
-- Self-contained; rolls back at the end.

BEGIN;

CREATE EXTENSION IF NOT EXISTS pgtap WITH SCHEMA extensions;
SET LOCAL search_path = public, extensions;

SELECT plan(33);

-- ─── Fixtures ────────────────────────────────────────────────────────────────
INSERT INTO auth.users (instance_id, id, aud, role, email, encrypted_password, email_confirmed_at, created_at, updated_at)
VALUES
  ('00000000-0000-0000-0000-000000000000', '58000000-0000-4000-8000-000000000001', 'authenticated', 'authenticated', 'r058-referrer@test.invalid', 'x', now(), now(), now()),
  ('00000000-0000-0000-0000-000000000000', '58000000-0000-4000-8000-000000000002', 'authenticated', 'authenticated', 'r058-f1@test.invalid', 'x', now(), now(), now()),
  ('00000000-0000-0000-0000-000000000000', '58000000-0000-4000-8000-000000000003', 'authenticated', 'authenticated', 'r058-f2@test.invalid', 'x', now(), now(), now()),
  ('00000000-0000-0000-0000-000000000000', '58000000-0000-4000-8000-000000000004', 'authenticated', 'authenticated', 'r058-historic@test.invalid', 'x', now(), now(), now()),
  ('00000000-0000-0000-0000-000000000000', '58000000-0000-4000-8000-000000000005', 'authenticated', 'authenticated', 'r058-other-referrer@test.invalid', 'x', now(), now(), now()),
  ('00000000-0000-0000-0000-000000000000', '58000000-0000-4000-8000-000000000006', 'authenticated', 'authenticated', 'r058-manager@test.invalid', 'x', now(), now(), now()),
  ('00000000-0000-0000-0000-000000000000', '58000000-0000-4000-8000-000000000007', 'authenticated', 'authenticated', 'r058-staff@test.invalid', 'x', now(), now(), now());

INSERT INTO public.profiles (id, role, display_name, is_active)
VALUES
  ('58000000-0000-4000-8000-000000000001', 'customer', 'R058 Referrer', true),
  ('58000000-0000-4000-8000-000000000002', 'customer', 'R058 Referee One', true),
  ('58000000-0000-4000-8000-000000000003', 'customer', 'R058 Referee Two', true),
  ('58000000-0000-4000-8000-000000000004', 'customer', 'R058 Historic Customer', true),
  ('58000000-0000-4000-8000-000000000005', 'customer', 'R058 Other Referrer', true),
  ('58000000-0000-4000-8000-000000000006', 'manager', 'R058 Manager', true),
  ('58000000-0000-4000-8000-000000000007', 'staff', 'R058 Staff', true)
ON CONFLICT (id) DO UPDATE SET
  role = EXCLUDED.role, display_name = EXCLUDED.display_name, is_active = true;

-- Another referrer with a known share code, so the first referrer can later
-- enter a code too and legally receive a second (referee) referral reward.
INSERT INTO public.referral_codes (user_id, code)
VALUES ('58000000-0000-4000-8000-000000000005', 'BPSSHARE');

-- A customer who already had a delivered order cannot enter a referral code.
INSERT INTO public.orders (public_order_number, customer_id, address_snapshot, status)
VALUES ('R058-HISTORIC-1', '58000000-0000-4000-8000-000000000004', '{}'::jsonb, 'delivered');

-- ─── Defaults ────────────────────────────────────────────────────────────────
SELECT ok(
  NOT (SELECT enabled FROM public.referral_settings WHERE id = true),
  'R58-01 referral programme is off until the owner switches it on');
-- The rest of the suite tests the programme switched on, whatever this database holds.
UPDATE public.referral_settings SET enabled = true, coupon_expiry_days = 30 WHERE id = true;
UPDATE public.referral_settings SET referee_expiry_days = NULL WHERE id = true;
DELETE FROM public.referral_tiers;
INSERT INTO public.referral_tiers (referral_count, discount_type, discount_value, max_discount_paise, expiry_days)
VALUES (1, 'percent_off', 10, 10000, 30);

SELECT is(
  (SELECT referrer_reward_type || ':' || referrer_reward_value || ':' || COALESCE(referrer_max_discount_paise::text, 'null')
          || '|' || referee_reward_type || ':' || referee_reward_value || ':' || COALESCE(referee_max_discount_paise::text, 'null')
     FROM public.referral_settings WHERE id = true),
  'percent_off:10:10000|percent_off:10:10000',
  'R58-02 provisional defaults: 10% up to ₹100 cap on both sides');

SELECT is(
  (SELECT coupon_expiry_days FROM public.referral_settings WHERE id = true),
  30,
  'R58-03 provisional default: reward coupons expire in 30 days');

-- ─── Summary and share code creation ─────────────────────────────────────────
SET LOCAL ROLE authenticated;
SET LOCAL request.jwt.claim.sub = '58000000-0000-4000-8000-000000000001';
SET LOCAL request.jwt.claims = '{"sub":"58000000-0000-4000-8000-000000000001","role":"authenticated"}';

SELECT set_config('qa.r58_summary', public.get_my_referral_summary()::text, true);

SELECT ok(
  (current_setting('qa.r58_summary')::jsonb ->> 'enabled')::boolean
  AND (current_setting('qa.r58_summary')::jsonb ->> 'code') ~ '^BPS[A-Z2-9]{6}$',
  'R58-04 the summary returns a BPS share code');

SELECT ok(
  (current_setting('qa.r58_summary')::jsonb ->> 'can_enter_code')::boolean
  AND jsonb_array_length(current_setting('qa.r58_summary')::jsonb -> 'rewards') = 0,
  'R58-05 a fresh customer may enter a code and has no rewards yet');

RESET ROLE;
RESET request.jwt.claim.sub;
RESET request.jwt.claims;

SELECT is(
  (SELECT count(*)::int FROM public.referral_codes
    WHERE user_id = '58000000-0000-4000-8000-000000000001'),
  1,
  'R58-06 loading the summary creates the share code exactly once');

DO $capture$
BEGIN
  PERFORM set_config(
    'qa.r58_code',
    (SELECT code FROM public.referral_codes
      WHERE user_id = '58000000-0000-4000-8000-000000000001'),
    true
  );
END;
$capture$;

-- ─── Entry rules ─────────────────────────────────────────────────────────────
SET LOCAL ROLE authenticated;
SET LOCAL request.jwt.claim.sub = '58000000-0000-4000-8000-000000000001';
SET LOCAL request.jwt.claims = '{"sub":"58000000-0000-4000-8000-000000000001","role":"authenticated"}';

SELECT is(
  (SELECT public.enter_referral_code(current_setting('qa.r58_code')) ->> 'error'),
  'SELF_REFERRAL',
  'R58-07 a customer cannot use their own referral code');

SET LOCAL request.jwt.claim.sub = '58000000-0000-4000-8000-000000000002';
SET LOCAL request.jwt.claims = '{"sub":"58000000-0000-4000-8000-000000000002","role":"authenticated"}';

SELECT is(
  (SELECT public.enter_referral_code('NOPE99') ->> 'error'),
  'INVALID_CODE',
  'R58-08 an unknown code is rejected');

SELECT is(
  (SELECT public.enter_referral_code(current_setting('qa.r58_code')) ->> 'success'),
  'true',
  'R58-09 a new customer can enter another customer''s code');

SELECT is(
  (SELECT public.enter_referral_code(current_setting('qa.r58_code')) ->> 'error'),
  'ALREADY_REFERRED',
  'R58-10 a customer cannot enter a second referral code');

SELECT ok(
  (SELECT (public.get_my_referral_summary() ->> 'can_enter_code')::boolean = false
          AND public.get_my_referral_summary() ->> 'redemption_status' = 'pending'),
  'R58-11 after entering a code the summary shows a pending redemption and blocks re-entry');

RESET ROLE;
RESET request.jwt.claim.sub;
RESET request.jwt.claims;

INSERT INTO public.orders (public_order_number, customer_id, address_snapshot, status)
VALUES ('R058-HISTORIC-2', '58000000-0000-4000-8000-000000000004', '{}'::jsonb, 'delivered');

SET LOCAL ROLE authenticated;
SET LOCAL request.jwt.claim.sub = '58000000-0000-4000-8000-000000000004';
SET LOCAL request.jwt.claims = '{"sub":"58000000-0000-4000-8000-000000000004","role":"authenticated"}';

SELECT is(
  (SELECT public.enter_referral_code(current_setting('qa.r58_code')) ->> 'error'),
  'NOT_ELIGIBLE',
  'R58-12 a customer who already has a delivered order cannot enter a code');

RESET ROLE;
RESET request.jwt.claim.sub;
RESET request.jwt.claims;

-- ─── First delivered order triggers both rewards ─────────────────────────────
INSERT INTO public.orders (id, public_order_number, customer_id, address_snapshot, status)
VALUES ('58000000-0000-4000-8000-0000000000f1', 'R058-F1-ORDER-1',
        '58000000-0000-4000-8000-000000000002', '{}'::jsonb, 'pending_review');

UPDATE public.orders
SET status = 'delivered'
WHERE id = '58000000-0000-4000-8000-0000000000f1';

SELECT ok(
  (SELECT status = 'rewarded' AND rewarded_at IS NOT NULL
     FROM public.referral_redemptions
    WHERE referee_id = '58000000-0000-4000-8000-000000000002'),
  'R58-13 the first delivered order marks the redemption rewarded');

SELECT is(
  (SELECT count(*)::int FROM public.referral_rewards
    WHERE redemption_id = (
      SELECT id FROM public.referral_redemptions
       WHERE referee_id = '58000000-0000-4000-8000-000000000002'
    )),
  2,
  'R58-14 both sides receive a referral reward entry');

SELECT is(
  (SELECT count(DISTINCT role)::int FROM public.referral_rewards
    WHERE redemption_id = (
      SELECT id FROM public.referral_redemptions
       WHERE referee_id = '58000000-0000-4000-8000-000000000002'
    )),
  2,
  'R58-15 the two rewards are one referrer and one referee reward');

SELECT ok(
  (SELECT cp.owner_user_id = '58000000-0000-4000-8000-000000000001'
          AND cp.source = 'referral_referrer'
          AND cp.usage_limit = 1 AND cp.times_used = 0 AND cp.active
          AND cp.discount_type = 'percent_off' AND cp.discount_value = 10
          AND cp.max_discount_paise = 10000
          AND cp.expires_at > now() + interval '29 days'
          AND cp.expires_at < now() + interval '31 days'
     FROM public.referral_rewards r
     JOIN public.coupons cp ON cp.id = r.coupon_id
    WHERE r.user_id = '58000000-0000-4000-8000-000000000001'
      AND r.role = 'referrer'),
  'R58-16 the referrer receives a 10% / ₹100-cap personal single-use 30-day coupon');

SELECT ok(
  (SELECT cp.owner_user_id = '58000000-0000-4000-8000-000000000002'
          AND cp.source = 'referral_referee'
          AND cp.usage_limit = 1 AND cp.times_used = 0 AND cp.active
          AND cp.discount_type = 'percent_off' AND cp.discount_value = 10
          AND cp.max_discount_paise = 10000
     FROM public.referral_rewards r
     JOIN public.coupons cp ON cp.id = r.coupon_id
    WHERE r.user_id = '58000000-0000-4000-8000-000000000002'
      AND r.role = 'referee'),
  'R58-17 the referee receives a matching personal single-use coupon');

SET LOCAL ROLE authenticated;
SET LOCAL request.jwt.claim.sub = '58000000-0000-4000-8000-000000000002';
SET LOCAL request.jwt.claims = '{"sub":"58000000-0000-4000-8000-000000000002","role":"authenticated"}';

SELECT ok(
  EXISTS (
    SELECT 1
    FROM jsonb_array_elements(
      public.list_available_coupons('[]'::jsonb) -> 'coupons') c
    WHERE (c->>'owner_only')::boolean = true
      AND c->>'source' = 'referral_referee'
  ),
  'R58-18 the referee reward coupon appears in the customer''s coupon list');

SELECT set_config('qa.r58_f_summary', public.get_my_referral_summary()::text, true);

SELECT ok(
  (current_setting('qa.r58_f_summary')::jsonb ->> 'referee_reward_issued')::boolean
  AND current_setting('qa.r58_f_summary')::jsonb ->> 'redemption_status' = 'rewarded'
  AND jsonb_array_length(current_setting('qa.r58_f_summary')::jsonb -> 'rewards') = 1
  AND current_setting('qa.r58_f_summary')::jsonb -> 'rewards' -> 0 ->> 'role' = 'referee'
  AND (current_setting('qa.r58_f_summary')::jsonb -> 'rewards' -> 0 ->> 'max_discount_paise')::bigint = 10000
  AND (current_setting('qa.r58_f_summary')::jsonb -> 'rewards' -> 0 ->> 'min_order_paise')::bigint = 0,
  'R58-19 the referee summary reports the issued reward, cap and rewarded status');

SET LOCAL request.jwt.claim.sub = '58000000-0000-4000-8000-000000000001';
SET LOCAL request.jwt.claims = '{"sub":"58000000-0000-4000-8000-000000000001","role":"authenticated"}';

SELECT set_config('qa.r58_r_summary', public.get_my_referral_summary()::text, true);

SELECT ok(
  (current_setting('qa.r58_r_summary')::jsonb ->> 'referrer_reward_issued')::boolean
  AND (current_setting('qa.r58_r_summary')::jsonb ->> 'rewarded_referrals')::int = 1
  AND (current_setting('qa.r58_r_summary')::jsonb ->> 'pending_referrals')::int = 0
  AND jsonb_array_length(current_setting('qa.r58_r_summary')::jsonb -> 'rewards') = 1
  AND current_setting('qa.r58_r_summary')::jsonb -> 'rewards' -> 0 ->> 'role' = 'referrer',
  'R58-20 the referrer summary reports one rewarded referral and one reward');

RESET ROLE;
RESET request.jwt.claim.sub;
RESET request.jwt.claims;

-- ─── A second delivered order does not pay again ─────────────────────────────
INSERT INTO public.orders (id, public_order_number, customer_id, address_snapshot, status)
VALUES ('58000000-0000-4000-8000-0000000000f2', 'R058-F1-ORDER-2',
        '58000000-0000-4000-8000-000000000002', '{}'::jsonb, 'pending_review');

UPDATE public.orders
SET status = 'delivered'
WHERE id = '58000000-0000-4000-8000-0000000000f2';

SELECT ok(
  (SELECT count(*) = 2 FROM public.referral_rewards WHERE user_id::text LIKE '58000000-%')
  AND (SELECT count(*) = 1 FROM public.referral_rewards
        WHERE user_id = '58000000-0000-4000-8000-000000000002' AND role = 'referee'),
  'R58-21 a second delivered order does not issue another reward');

-- ─── Second referee: referrer capped at one share reward ─────────────────────
SET LOCAL ROLE authenticated;
SET LOCAL request.jwt.claim.sub = '58000000-0000-4000-8000-000000000003';
SET LOCAL request.jwt.claims = '{"sub":"58000000-0000-4000-8000-000000000003","role":"authenticated"}';

SELECT is(
  (SELECT public.enter_referral_code(current_setting('qa.r58_code')) ->> 'success'),
  'true',
  'R58-22 a second referee can enter the same referrer''s code');

RESET ROLE;
RESET request.jwt.claim.sub;
RESET request.jwt.claims;

INSERT INTO public.orders (id, public_order_number, customer_id, address_snapshot, status)
VALUES ('58000000-0000-4000-8000-0000000000f3', 'R058-F2-ORDER-1',
        '58000000-0000-4000-8000-000000000003', '{}'::jsonb, 'pending_review');

UPDATE public.orders
SET status = 'delivered'
WHERE id = '58000000-0000-4000-8000-0000000000f3';

SELECT ok(
  (SELECT count(*) = 1 FROM public.referral_rewards
    WHERE user_id = '58000000-0000-4000-8000-000000000003' AND role = 'referee')
  AND (SELECT count(*) = 1 FROM public.referral_rewards
        WHERE user_id = '58000000-0000-4000-8000-000000000001' AND role = 'referrer')
  AND (SELECT count(*) = 1 FROM public.coupons
        WHERE owner_user_id = '58000000-0000-4000-8000-000000000001'
          AND source = 'referral_referrer'),
  'R58-23 the referrer still has only their one share reward coupon');

-- ─── One user may collect two roles (referrer + referee) ─────────────────────
SET LOCAL ROLE authenticated;
SET LOCAL request.jwt.claim.sub = '58000000-0000-4000-8000-000000000001';
SET LOCAL request.jwt.claims = '{"sub":"58000000-0000-4000-8000-000000000001","role":"authenticated"}';

SELECT is(
  (SELECT public.enter_referral_code('BPSSHARE') ->> 'success'),
  'true',
  'R58-24 the referrer can also enter another customer''s code');

RESET ROLE;
RESET request.jwt.claim.sub;
RESET request.jwt.claims;

INSERT INTO public.orders (id, public_order_number, customer_id, address_snapshot, status)
VALUES ('58000000-0000-4000-8000-0000000000f4', 'R058-R-ORDER-1',
        '58000000-0000-4000-8000-000000000001', '{}'::jsonb, 'pending_review');

UPDATE public.orders
SET status = 'delivered'
WHERE id = '58000000-0000-4000-8000-0000000000f4';

SELECT ok(
  (SELECT count(*) = 2 FROM public.referral_rewards
    WHERE user_id = '58000000-0000-4000-8000-000000000001')
  AND (SELECT count(DISTINCT role) = 2 FROM public.referral_rewards
        WHERE user_id = '58000000-0000-4000-8000-000000000001')
  AND (SELECT count(*) = 2 FROM public.coupons
        WHERE owner_user_id = '58000000-0000-4000-8000-000000000001'),
  'R58-25 a customer can hold at most two referral rewards, one per role');

-- ─── RLS, settings permissions and grants ────────────────────────────────────
SET LOCAL ROLE authenticated;
SET LOCAL request.jwt.claim.sub = '58000000-0000-4000-8000-000000000002';
SET LOCAL request.jwt.claims = '{"sub":"58000000-0000-4000-8000-000000000002","role":"authenticated"}';

SELECT is(
  (SELECT count(*)::int FROM public.referral_codes
    WHERE user_id = '58000000-0000-4000-8000-000000000001'),
  0,
  'R58-26 a customer cannot read another customer''s referral code row');

SELECT is(
  (SELECT count(*)::int FROM public.referral_rewards
    WHERE user_id = '58000000-0000-4000-8000-000000000001'),
  0,
  'R58-27 a customer cannot read another customer''s reward ledger');

UPDATE public.referral_settings SET enabled = false WHERE id = true;

RESET ROLE;
RESET request.jwt.claim.sub;
RESET request.jwt.claims;

SELECT is(
  (SELECT enabled FROM public.referral_settings WHERE id = true),
  true,
  'R58-28 a customer cannot change referral settings');

SET LOCAL ROLE authenticated;
SET LOCAL request.jwt.claim.sub = '58000000-0000-4000-8000-000000000007';
SET LOCAL request.jwt.claims = '{"sub":"58000000-0000-4000-8000-000000000007","role":"authenticated"}';

SELECT is(
  (SELECT count(*)::int FROM public.referral_settings WHERE id = true),
  1,
  'R58-29 staff can read referral settings in the dashboard');

RESET ROLE;
RESET request.jwt.claim.sub;
RESET request.jwt.claims;

SET LOCAL ROLE authenticated;
SET LOCAL request.jwt.claim.sub = '58000000-0000-4000-8000-000000000006';
SET LOCAL request.jwt.claims = '{"sub":"58000000-0000-4000-8000-000000000006","role":"authenticated"}';

UPDATE public.referral_settings SET coupon_expiry_days = 15 WHERE id = true;

SELECT is(
  (SELECT coupon_expiry_days FROM public.referral_settings WHERE id = true),
  15,
  'R58-30 a manager can edit referral settings');

RESET ROLE;
RESET request.jwt.claim.sub;
RESET request.jwt.claims;

SELECT ok(
  EXISTS (
    SELECT 1 FROM public.audit_logs
    WHERE entity_type = 'referral_settings' AND action = 'UPDATE'
  ),
  'R58-31 settings changes are audited');

SELECT is(
  (SELECT count(*)::int FROM public.audit_logs
    WHERE action = 'ENTER_REFERRAL_CODE'
      AND after->>'code' = current_setting('qa.r58_code')),
  2,
  'R58-32 both valid code entries wrote an audit event');

SELECT ok(
  has_function_privilege('authenticated', 'public.get_my_referral_summary()', 'EXECUTE')
  AND has_function_privilege('authenticated', 'public.enter_referral_code(text)', 'EXECUTE')
  AND NOT has_function_privilege('anon', 'public.get_my_referral_summary()', 'EXECUTE')
  AND NOT has_function_privilege('anon', 'public.enter_referral_code(text)', 'EXECUTE')
  AND NOT has_function_privilege(
    'authenticated',
    'public.grant_referral_reward(uuid,text,uuid,text,bigint,bigint,bigint,uuid[],bigint,integer,integer)',
    'EXECUTE'),
  'R58-33 authenticated callers get the customer RPCs; anon and the internal helper are denied');

SELECT * FROM finish();
ROLLBACK;
