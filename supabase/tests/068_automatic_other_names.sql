-- pgTAP 068: automatic name rules and saving names for many products.
BEGIN;
CREATE EXTENSION IF NOT EXISTS pgtap WITH SCHEMA extensions;
SET LOCAL search_path = public, extensions;
SELECT plan(13);

INSERT INTO auth.users (instance_id, id, aud, role, email, encrypted_password, email_confirmed_at, created_at, updated_at)
SELECT '00000000-0000-0000-0000-000000000000', ('68000000-0000-4000-8000-00000000000' || n)::uuid,
       'authenticated', 'authenticated', 'm068-' || n || '@test.invalid', 'x', now(), now(), now() FROM generate_series(1, 2) n;
INSERT INTO public.profiles (id, role, display_name, is_active) VALUES
  ('68000000-0000-4000-8000-000000000001', 'manager', 'M068 manager', true),
  ('68000000-0000-4000-8000-000000000002', 'customer', 'M068 customer', true)
ON CONFLICT (id) DO UPDATE SET role = EXCLUDED.role, is_active = true;
INSERT INTO public.products (id, sku, name, quantity_type, price_paise, price_basis_qty, unit_label, step_qty, min_qty, stock_qty, other_names) VALUES
  ('68000000-0000-4000-8000-0000000000a1', 'M068-1', 'M068 Harpic', 'PACKED', 5000, 1, 'pack', 1, 1, 10, '{}'),
  ('68000000-0000-4000-8000-0000000000a2', 'M068-2', 'M068 Named', 'PACKED', 5000, 1, 'pack', 1, 1, 10, ARRAY['mine']);

SELECT ok((SELECT count(*) FROM public.auto_name_rules) > 50, 'M68-01 a starting set of rules is present');
SET LOCAL ROLE anon;
SELECT throws_ok($$SELECT count(*) FROM public.auto_name_rules$$, '42501', NULL, 'M68-02 rules are not public');
SET LOCAL ROLE authenticated;
SET LOCAL request.jwt.claims = '{"sub":"68000000-0000-4000-8000-000000000002","role":"authenticated"}';
SELECT is((SELECT count(*)::int FROM public.auto_name_rules), 0, 'M68-03 a customer sees no rules');
SELECT is(public.save_auto_name_rule(ARRAY['a'], ARRAY['b']) ->> 'error', 'FORBIDDEN', 'M68-04 a customer cannot add one');
SELECT is(public.save_product_other_names('{"68000000-0000-4000-8000-0000000000a1":["x"]}') ->> 'error', 'FORBIDDEN', 'M68-05 nor name products');

SET LOCAL request.jwt.claims = '{"sub":"68000000-0000-4000-8000-000000000001","role":"authenticated"}';
SELECT is(public.save_auto_name_rule(ARRAY[' '], ARRAY['b']) ->> 'error', 'VALIDATION_FAILED', 'M68-06 both boxes are needed');
SELECT ok(public.save_auto_name_rule(ARRAY['M068 Zorp'], ARRAY['Thing']) ? 'id', 'M68-07 a manager can add a rule');
SELECT is((SELECT names FROM public.auto_name_rules WHERE 'm068 zorp' = ANY (match)), ARRAY['thing'], 'M68-08 it is stored tidied');
SELECT is(public.save_product_other_names('{"68000000-0000-4000-8000-0000000000a1":["Toilet  Cleaner"],"68000000-0000-4000-8000-0000000000a2":["auto"]}', true) ->> 'saved', '1', 'M68-09 filling empty products skips a named one');
SELECT is((SELECT array_agg(array_to_string(other_names, ',') ORDER BY sku) FROM public.products WHERE sku LIKE 'M068-%'), ARRAY['toilet cleaner', 'mine'], 'M68-10 and keeps the names typed by hand');
SELECT is(public.save_product_other_names('{"68000000-0000-4000-8000-0000000000a2":[]}') ->> 'saved', '1', 'M68-11 names can be cleared');
SELECT is(public.save_product_other_names('{"68000000-0000-4000-8000-0000000000a2":"text"}') ->> 'error', 'VALIDATION_FAILED', 'M68-12 a wrong shape is refused');
SELECT is((SELECT price_paise || '/' || stock_qty FROM public.products WHERE sku = 'M068-1'), '5000/10', 'M68-13 price and stock are untouched');
RESET ROLE;
SELECT * FROM finish();
ROLLBACK;
