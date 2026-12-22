-- pgTAP 070: the display weight of a loose item changes what is shown, never what is charged.
BEGIN;

CREATE EXTENSION IF NOT EXISTS pgtap WITH SCHEMA extensions;
SET LOCAL search_path = public, extensions;

SELECT plan(9);

CREATE FUNCTION pg_temp.make_profile(p_id uuid, p_role public.user_role)
RETURNS void LANGUAGE plpgsql SET search_path = public, extensions AS $fn$
BEGIN
  INSERT INTO auth.users(id, email, aud, role)
    VALUES (p_id, 'fixture-' || p_id::text || '@test.invalid', 'authenticated', 'authenticated');
  UPDATE public.profiles SET role = p_role, is_active = true, must_change_password = false WHERE id = p_id;
END;
$fn$;
SELECT pg_temp.make_profile('07000000-0000-0000-0000-000000000001', 'customer');
SELECT pg_temp.make_profile('07000000-0000-0000-0000-000000000002', 'manager');

INSERT INTO public.categories (id, name, slug)
     VALUES ('07000000-0000-0000-0000-0000000000c1', 'QA70 Cat', 'qa70-cat');
INSERT INTO public.products (id, sku, name, category_id, quantity_type, price_paise, price_basis_qty,
                             unit_label, step_qty, min_qty, stock_qty, active, available)
     VALUES ('07000000-0000-0000-0000-0000000000a1', 'QA70-P1', 'QA70 Elaichi',
             '07000000-0000-0000-0000-0000000000c1', 'WEIGHTED', 500000, 1000, 'kg', 10, 10, 5000, true, true);

SELECT is((SELECT price_display_qty FROM public.products WHERE sku = 'QA70-P1'), NULL,
  'S70-01 a product shows its usual price until a manager chooses a weight');

SET LOCAL ROLE authenticated;
SET LOCAL request.jwt.claim.sub = '07000000-0000-0000-0000-000000000002';
SELECT lives_ok($$UPDATE public.products SET price_display_qty = 10 WHERE sku = 'QA70-P1'$$,
  'S70-02 a manager sets the display weight');
SELECT is((SELECT price_display_qty FROM public.products WHERE sku = 'QA70-P1'), 10, 'S70-03 and it is kept');
SELECT throws_ok($$UPDATE public.products SET price_display_qty = 0 WHERE sku = 'QA70-P1'$$, '23514', NULL,
  'S70-04 zero grams is refused');
SELECT throws_ok($$UPDATE public.products SET price_display_qty = 1001 WHERE sku = 'QA70-P1'$$, '23514', NULL,
  'S70-05 more than a kilo is refused');

SET LOCAL request.jwt.claim.sub = '07000000-0000-0000-0000-000000000001';
UPDATE public.products SET price_display_qty = 500 WHERE sku = 'QA70-P1';
SELECT is((SELECT price_display_qty FROM public.products WHERE sku = 'QA70-P1'), 10,
  'S70-06 a customer cannot change it');

SET LOCAL ROLE anon;
SELECT is((SELECT price_display_qty FROM public.products WHERE sku = 'QA70-P1'), 10,
  'S70-07 the app can read it before sign-in');

RESET ROLE;
SELECT is((SELECT ARRAY[price_paise, price_basis_qty]::bigint[] FROM public.products WHERE sku = 'QA70-P1'),
  ARRAY[500000, 1000]::bigint[], 'S70-08 the price that is charged is untouched');
SELECT is((SELECT count(*)::int FROM pg_proc p JOIN pg_namespace n ON n.oid = p.pronamespace
            WHERE n.nspname = 'public' AND p.prosrc ILIKE '%price_display_qty%'), 0,
  'S70-09 no database function reads it, so no total can depend on it');

SELECT * FROM finish();
ROLLBACK;
