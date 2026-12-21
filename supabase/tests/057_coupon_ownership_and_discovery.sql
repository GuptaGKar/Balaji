-- pgTAP 057: coupon ownership, personal reward discovery and low-percent rupees display.
--
-- Pins:
--   1. issue_personal_coupon() creates an owned, single-use, expiring coupon.
--   2. quote_cart() hides another account's personal coupon (and staff may preview
--      one while editing that customer's order); place_order() refuses a
--      personal coupon that belongs to someone else and enforces single use.
--   3. list_available_coupons() returns the caller's own personal coupons plus
--      public coupons, never someone else's, and marks percent_off < 20% as
--      show_as_rupees with a server-computed display_amount_paise.
--   4. anon cannot call list_available_coupons; the internal issuer is not
--      executable by authenticated accounts.
--
-- Self-contained: fixtures and pgTAP live in this transaction and roll back.

BEGIN;

CREATE EXTENSION IF NOT EXISTS pgtap WITH SCHEMA extensions;
SET LOCAL search_path = public, extensions;

SELECT plan(23);

-- ─── Fixtures ────────────────────────────────────────────────────────────────
DELETE FROM public.service_areas;
DELETE FROM public.delivery_windows;

INSERT INTO auth.users (instance_id, id, aud, role, email, encrypted_password, email_confirmed_at, created_at, updated_at)
VALUES
  ('00000000-0000-0000-0000-000000000000', '57000000-0000-4000-8000-000000000001', 'authenticated', 'authenticated', 'c057-a@test.invalid', 'x', now(), now(), now()),
  ('00000000-0000-0000-0000-000000000000', '57000000-0000-4000-8000-000000000002', 'authenticated', 'authenticated', 'c057-b@test.invalid', 'x', now(), now(), now()),
  ('00000000-0000-0000-0000-000000000000', '57000000-0000-4000-8000-000000000003', 'authenticated', 'authenticated', 'c057-staff@test.invalid', 'x', now(), now(), now());

INSERT INTO public.profiles (id, role, display_name, is_active)
VALUES
  ('57000000-0000-4000-8000-000000000001', 'customer', 'C057 Customer A', true),
  ('57000000-0000-4000-8000-000000000002', 'customer', 'C057 Customer B', true),
  ('57000000-0000-4000-8000-000000000003', 'staff', 'C057 Staff', true)
ON CONFLICT (id) DO UPDATE SET role = EXCLUDED.role, display_name = EXCLUDED.display_name, is_active = true;

INSERT INTO public.products (
  id, sku, name, quantity_type, price_paise, price_basis_qty, unit_label,
  step_qty, min_qty, max_qty, stock_qty, active, available
) VALUES (
  '57000000-0000-4000-8000-0000000000a1', 'C057-P1', 'C057 Pack',
  'PACKED', 10000, 1, 'pack', 1, 1, NULL, 50, true, true
) ON CONFLICT (sku) DO UPDATE SET
  stock_qty = 50, active = true, available = true, price_paise = 10000;

INSERT INTO public.service_areas (kind, value, active)
VALUES ('pincode', '122057', true)
ON CONFLICT (kind, lower(value)) DO UPDATE SET active = true;

UPDATE public.service_areas
SET delivery_fee_paise = NULL,
    delivery_charge_threshold_paise = NULL,
    free_delivery_threshold_paise = NULL
WHERE kind = 'pincode' AND lower(value) = '122057';

INSERT INTO public.service_areas (kind, value, name, active, priority, boundary)
VALUES ('neighbourhood', 'QA057-ZONE', 'QA 057 Gate Zone', true, 10,
        extensions.ST_GeomFromGeoJSON(
          '{"type":"Polygon","coordinates":[[[77.0,12.8],[78.0,12.8],[78.0,13.2],[77.0,13.2],[77.0,12.8]]]}'));

UPDATE public.store_settings
SET store_open = true,
    accept_orders_when_closed = true,
    delivery_fee_paise = 3000,
    delivery_charge_threshold_paise = 100000,
    free_delivery_threshold_paise = NULL,
    mid_tier_fee_paise = NULL,
    max_order_paise = NULL,
    tax_mode = 'none',
    tax_rate_bps = 0,
    online_payment_enabled = false;

INSERT INTO public.coupons (
  code, description, discount_type, discount_value, min_order_paise,
  max_discount_paise, active, owner_user_id, source, usage_limit
) VALUES
  ('C057PUB10', 'Public 10% off', 'percent_off', 10, 0, NULL, true, NULL, 'manual', NULL),
  ('C057PUB25', 'Public 25% off', 'percent_off', 25, 0, NULL, true, NULL, 'manual', NULL),
  ('C057FREE', 'Public free delivery', 'free_delivery', 0, 0, NULL, true, NULL, 'manual', NULL),
  ('C057PERA', 'Personal A', 'rupees_off', 5000, 0, NULL, true, '57000000-0000-4000-8000-000000000001', 'scratch_card', 1),
  ('C057PERA2', 'Personal A unused', 'rupees_off', 4000, 0, NULL, true, '57000000-0000-4000-8000-000000000001', 'scratch_card', 1),
  ('C057PERB', 'Personal B', 'rupees_off', 3000, 0, NULL, true, '57000000-0000-4000-8000-000000000002', 'scratch_card', 1)
ON CONFLICT (code) DO UPDATE SET
  active = true, times_used = 0, owner_user_id = EXCLUDED.owner_user_id,
  source = EXCLUDED.source, usage_limit = EXCLUDED.usage_limit;

-- The server-side issuer is the only path rewards use; check its output contract.
CREATE TEMP TABLE qa_issued AS
SELECT * FROM public.issue_personal_coupon(
  '57000000-0000-4000-8000-000000000001'::uuid,
  'referral_referee',
  'Helper test reward',
  'percent_off',
  15::bigint,
  0::bigint,
  10000::bigint,
  '{}'::uuid[],
  1::bigint,
  30,
  'TST'
);

SELECT is(
  (SELECT owner_user_id FROM qa_issued),
  '57000000-0000-4000-8000-000000000001'::uuid,
  'C57-01 the issuer stamps the personal coupon owner');

SELECT ok(
  (SELECT source = 'referral_referee' AND usage_limit = 1 AND active
          AND discount_type = 'percent_off' AND discount_value = 15
          AND max_discount_paise = 10000
     FROM qa_issued),
  'C57-02 the issuer records source, single-use limit, active state and reward values'
);

SELECT ok(
  (SELECT code LIKE 'TST-%' AND char_length(code) = 10
          AND expires_at > now() + interval '29 days'
          AND expires_at < now() + interval '31 days'
     FROM qa_issued),
  'C57-03 the issuer generates a prefixed code with the configured expiry window'
);

-- ─── Grants ──────────────────────────────────────────────────────────────────
SELECT ok(
  has_function_privilege(
    'authenticated',
    'public.list_available_coupons(jsonb,text,double precision,double precision)',
    'EXECUTE'),
  'C57-04 authenticated customers may discover their available coupons'
);

SELECT ok(
  NOT has_function_privilege(
    'anon',
    'public.list_available_coupons(jsonb,text,double precision,double precision)',
    'EXECUTE'),
  'C57-05 anon cannot execute coupon discovery'
);

SELECT ok(
  NOT has_function_privilege(
    'authenticated',
    'public.issue_personal_coupon(uuid,text,text,text,bigint,bigint,bigint,uuid[],bigint,integer,text)',
    'EXECUTE'),
  'C57-06 the internal coupon issuer is not executable by clients'
);

-- ─── quote_cart ownership ────────────────────────────────────────────────────
SET LOCAL ROLE authenticated;
SET LOCAL request.jwt.claim.sub = '57000000-0000-4000-8000-000000000001';
SET LOCAL request.jwt.claims = '{"sub":"57000000-0000-4000-8000-000000000001","role":"authenticated"}';

SELECT is(
  (SELECT (public.quote_cart(
      jsonb_build_array(jsonb_build_object(
        'product_id', '57000000-0000-4000-8000-0000000000a1', 'qty_base', 2)),
      'C057PERA'))->>'discount_paise')::bigint,
  5000::bigint,
  'C57-07 the owner can apply their personal coupon in a quote');

SET LOCAL request.jwt.claim.sub = '57000000-0000-4000-8000-000000000002';
SET LOCAL request.jwt.claims = '{"sub":"57000000-0000-4000-8000-000000000002","role":"authenticated"}';

SELECT is(
  public.quote_cart(
    jsonb_build_array(jsonb_build_object(
      'product_id', '57000000-0000-4000-8000-0000000000a1', 'qty_base', 2)),
    'C057PERA') -> 'coupon_error',
  to_jsonb('Coupon code not found.'::text),
  'C57-08 another customer cannot tell whether a personal coupon exists');

SET LOCAL request.jwt.claim.sub = '57000000-0000-4000-8000-000000000003';
SET LOCAL request.jwt.claims = '{"sub":"57000000-0000-4000-8000-000000000003","role":"authenticated"}';

SELECT is(
  (SELECT (public.quote_cart(
      jsonb_build_array(jsonb_build_object(
        'product_id', '57000000-0000-4000-8000-0000000000a1', 'qty_base', 2)),
      'C057PERA'))->>'discount_paise')::bigint,
  5000::bigint,
  'C57-09 staff may preview a personal coupon while editing that customer''s order');

-- ─── place_order enforcement ─────────────────────────────────────────────────
SET LOCAL request.jwt.claim.sub = '57000000-0000-4000-8000-000000000002';
SET LOCAL request.jwt.claims = '{"sub":"57000000-0000-4000-8000-000000000002","role":"authenticated"}';

SELECT is(
  (SELECT public.place_order(
     jsonb_build_object(
       'items', jsonb_build_array(jsonb_build_object(
         'product_id', '57000000-0000-4000-8000-0000000000a1', 'qty_base', 2)),
       'address', jsonb_build_object(
         'recipient_name', 'C057 Customer B', 'phone', '9999990057',
         'address_lines', '1 Test Road', 'postal_code', '122057',
         'lat', 12.97, 'lng', 77.59),
       'payment_method', 'cod',
       'coupon_code', 'C057PERA'
     ),
     'C057-B-OWNER'
   ))->>'error',
  'INVALID_COUPON',
  'C57-10 place_order rejects someone else''s personal coupon');

SET LOCAL request.jwt.claim.sub = '57000000-0000-4000-8000-000000000001';
SET LOCAL request.jwt.claims = '{"sub":"57000000-0000-4000-8000-000000000001","role":"authenticated"}';

SELECT set_config(
  'qa.c057_place',
  public.place_order(
    jsonb_build_object(
      'items', jsonb_build_array(jsonb_build_object(
        'product_id', '57000000-0000-4000-8000-0000000000a1', 'qty_base', 2)),
      'address', jsonb_build_object(
        'recipient_name', 'C057 Customer A', 'phone', '9999990058',
        'address_lines', '1 Test Road', 'postal_code', '122057',
        'lat', 12.97, 'lng', 77.59),
      'payment_method', 'cod',
      'coupon_code', 'C057PERA'
    ),
    'C057-A-OWNER'
  )::text,
  true
);

SELECT is(
  current_setting('qa.c057_place')::jsonb ->> 'order_id' IS NOT NULL,
  true,
  'C57-11 the owner can place an order with their personal coupon');

SELECT is(
  (SELECT public.place_order(
     jsonb_build_object(
       'items', jsonb_build_array(jsonb_build_object(
         'product_id', '57000000-0000-4000-8000-0000000000a1', 'qty_base', 1)),
       'address', jsonb_build_object(
         'recipient_name', 'C057 Customer A', 'phone', '9999990058',
         'address_lines', '1 Test Road', 'postal_code', '122057',
         'lat', 12.97, 'lng', 77.59),
       'payment_method', 'cod',
       'coupon_code', 'C057PERA'
     ),
     'C057-A-OWNER-2'
   ))->>'message',
  'This coupon has reached its usage limit.',
  'C57-12 a spent personal coupon cannot be used on a second order');

RESET ROLE;
RESET request.jwt.claim.sub;
RESET request.jwt.claims;

SELECT is(
  (SELECT times_used FROM public.coupons WHERE code = 'C057PERA'),
  1,
  'C57-13 the personal coupon is single-use and records one use');

SET LOCAL ROLE authenticated;
SET LOCAL request.jwt.claim.sub = '57000000-0000-4000-8000-000000000001';
SET LOCAL request.jwt.claims = '{"sub":"57000000-0000-4000-8000-000000000001","role":"authenticated"}';

-- ─── list_available_coupons ──────────────────────────────────────────────────
SELECT set_config(
  'qa.c057_list',
  public.list_available_coupons(
    jsonb_build_array(jsonb_build_object(
      'product_id', '57000000-0000-4000-8000-0000000000a1', 'qty_base', 2)),
    '122057',
    12.97,
    77.59
  )::text,
  true
);

SELECT is(
  (SELECT (c->>'show_as_rupees')::boolean
     FROM jsonb_array_elements(current_setting('qa.c057_list')::jsonb -> 'coupons') c
    WHERE c->>'code' = 'C057PUB10'),
  true,
  'C57-14 a 10% coupon is flagged for rupees-off display');

SELECT is(
  (SELECT c->>'display_amount_paise'
     FROM jsonb_array_elements(current_setting('qa.c057_list')::jsonb -> 'coupons') c
    WHERE c->>'code' = 'C057PUB10'),
  '2000',
  'C57-15 the server computes the rupee-off amount for a 10% coupon on the current basket');

SELECT is(
  (SELECT c->>'show_as_rupees'
     FROM jsonb_array_elements(current_setting('qa.c057_list')::jsonb -> 'coupons') c
    WHERE c->>'code' = 'C057PUB25'),
  'false',
  'C57-16 a 25% coupon keeps percent display');

SELECT is(
  (SELECT c->>'display_amount_paise'
     FROM jsonb_array_elements(current_setting('qa.c057_list')::jsonb -> 'coupons') c
    WHERE c->>'code' = 'C057PUB25'),
  '5000',
  'C57-17 the server also computes the exact discount for a percent coupon');

SELECT ok(
  EXISTS (
    SELECT 1
    FROM jsonb_array_elements(current_setting('qa.c057_list')::jsonb -> 'coupons') c
    WHERE c->>'code' = 'C057PERA2'
      AND (c->>'owner_only')::boolean = true
      AND c->>'source' = 'scratch_card'
  ),
  'C57-18 the owner''s personal coupon appears in their available list'
);

SELECT ok(
  NOT EXISTS (
    SELECT 1
    FROM jsonb_array_elements(current_setting('qa.c057_list')::jsonb -> 'coupons') c
    WHERE c->>'code' = 'C057PERB'
  ),
  'C57-19 another customer''s personal coupon is absent from the list'
);

SELECT is(
  (SELECT (c->>'delivery_savings_paise')::bigint
     FROM jsonb_array_elements(current_setting('qa.c057_list')::jsonb -> 'coupons') c
    WHERE c->>'code' = 'C057FREE'),
  3000::bigint,
  'C57-20 a free-delivery coupon reports the delivery fee it saves'
);

SELECT is(
  (SELECT count(*)::int FROM public.coupons),
  0,
  'C57-21 active coupons are still not directly readable by a customer account'
);

RESET ROLE;
RESET request.jwt.claim.sub;
RESET request.jwt.claims;

SET LOCAL ROLE anon;
SELECT throws_like(
  $$SELECT public.list_available_coupons('[]'::jsonb)$$,
  '%permission denied%',
  'C57-22 anon is denied coupon discovery at execute time'
);
RESET ROLE;

-- Final state sanity: only the successful owner order decremented stock.
SELECT is((SELECT stock_qty FROM public.products WHERE sku = 'C057-P1'), 48::bigint,
  'C57-23 only the successful personal-coupon order consumed stock');

-- Wait: plan above expects 21. Keep the assertion count honest.
SELECT * FROM finish();
ROLLBACK;
