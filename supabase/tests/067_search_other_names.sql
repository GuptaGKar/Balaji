-- pgTAP 067: other names for products, and the shared word list.
BEGIN;
CREATE EXTENSION IF NOT EXISTS pgtap WITH SCHEMA extensions;
SET LOCAL search_path = public, extensions;
SELECT plan(18);

INSERT INTO auth.users (instance_id, id, aud, role, email, encrypted_password, email_confirmed_at, created_at, updated_at)
SELECT '00000000-0000-0000-0000-000000000000', ('67000000-0000-4000-8000-00000000000' || n)::uuid,
       'authenticated', 'authenticated', 'm067-' || n || '@test.invalid', 'x', now(), now(), now() FROM generate_series(1, 3) n;
INSERT INTO public.profiles (id, role, display_name, is_active) VALUES
  ('67000000-0000-4000-8000-000000000001', 'manager', 'M067 manager', true),
  ('67000000-0000-4000-8000-000000000002', 'customer', 'M067 customer', true),
  ('67000000-0000-4000-8000-000000000003', 'staff', 'M067 staff', true)
ON CONFLICT (id) DO UPDATE SET role = EXCLUDED.role, is_active = true;
INSERT INTO public.products (id, sku, name, quantity_type, price_paise, price_basis_qty, unit_label, step_qty, min_qty, stock_qty, active, other_names) VALUES
  ('67000000-0000-4000-8000-0000000000a1', 'M067-1', 'M067 Zblurp Loose', 'PACKED', 5000, 1, 'pack', 1, 1, 10, true, '{}'),
  ('67000000-0000-4000-8000-0000000000a2', 'M067-2', 'M067 Azblurped Foil', 'PACKED', 5000, 1, 'pack', 1, 1, 10, true, '{}'),
  ('67000000-0000-4000-8000-0000000000a3', 'M067-3', 'M067 Brand Pack', 'PACKED', 5000, 1, 'pack', 1, 1, 10, true, ARRAY['  Gehu  KA Atta ', 'gehu ka atta', '', 'आटा']),
  ('67000000-0000-4000-8000-0000000000a4', 'M067-4', 'M067 Archived', 'PACKED', 5000, 1, 'pack', 1, 1, 10, false, ARRAY['hidden name']);

SELECT is((SELECT other_names FROM public.products WHERE sku = 'M067-3'), ARRAY['gehu ka atta', 'आटा'], 'M67-01 names are tidied and repeats dropped');
SELECT is(public.clean_search_words(ARRAY[U&'\0921\093C', U&'\095C']), ARRAY[U&'\0921\093C'], 'M67-02 two ways of typing one Hindi letter are the same word');
SELECT throws_ok($$UPDATE public.products SET other_names = (SELECT array_agg('n' || n) FROM generate_series(1, 21) n) WHERE sku = 'M067-1'$$, '23514', NULL, 'M67-03 at most 20 names');
SELECT ok((SELECT count(*) FROM public.search_synonyms WHERE 'chini' = ANY (words) AND 'sugar' = ANY (words)) = 1, 'M67-04 chini and sugar are listed together');
SELECT ok(NOT EXISTS (SELECT 1 FROM public.search_synonyms WHERE 'shakkar' = ANY (words) AND 'sugar' = ANY (words)), 'M67-05 shakkar is not sugar in this shop');

SET LOCAL ROLE anon;
SELECT ok(jsonb_array_length(public.get_search_words() -> 'groups') > 50, 'M67-06 a signed-out app can read the list');
SELECT is(public.get_search_words() -> 'products' -> '67000000-0000-4000-8000-0000000000a3', '["gehu ka atta", "आटा"]'::jsonb, 'M67-07 with the names of each product');
SELECT is(public.get_search_words() -> 'products' -> '67000000-0000-4000-8000-0000000000a4', NULL, 'M67-08 but not of an archived one');
SELECT throws_ok($$INSERT INTO public.search_synonyms (words) VALUES (ARRAY['a', 'b'])$$, '42501', NULL, 'M67-09 and cannot write to it');
SELECT throws_ok($$SELECT public.save_search_synonym(ARRAY['a', 'b'])$$, '42501', NULL, 'M67-10 nor call the save function');

SET LOCAL ROLE authenticated;
SET LOCAL request.jwt.claims = '{"sub":"67000000-0000-4000-8000-000000000002","role":"authenticated"}';
SELECT is(public.save_search_synonym(ARRAY['a', 'b']) ->> 'error', 'FORBIDDEN', 'M67-11 a customer cannot save words');
SET LOCAL request.jwt.claims = '{"sub":"67000000-0000-4000-8000-000000000003","role":"authenticated"}';
SELECT is(public.save_search_synonym(ARRAY['a', 'b']) ->> 'error', 'FORBIDDEN', 'M67-12 nor can staff');
SET LOCAL request.jwt.claims = '{"sub":"67000000-0000-4000-8000-000000000001","role":"authenticated"}';
SELECT is(public.save_search_synonym(ARRAY['Same', ' same ']) ->> 'error', 'VALIDATION_FAILED', 'M67-13 one name twice is not a list');
SELECT is(public.save_search_synonym(ARRAY['Zblurp', 'Glorb']) -> 'words', '["zblurp", "glorb"]'::jsonb, 'M67-14 a manager can add a list');

SET LOCAL request.jwt.claims = '{"sub":"67000000-0000-4000-8000-000000000003","role":"authenticated"}';
SELECT is((SELECT array_agg(sku) FROM public.pos_search_products('GLORB')), ARRAY['M067-1'], 'M67-15 the counter finds it by the other word, whole words only');
SELECT is((SELECT array_agg(sku) FROM public.pos_search_products('gehu ka') WHERE sku LIKE 'M067%'), ARRAY['M067-3'], 'M67-16 and by a product''s own other name');
SET LOCAL request.jwt.claims = '{"sub":"67000000-0000-4000-8000-000000000001","role":"authenticated"}';
SELECT is(public.delete_search_synonym((SELECT id FROM public.search_synonyms WHERE 'glorb' = ANY (words))) ->> 'success', 'true', 'M67-17 a manager can remove a list');
SELECT is((SELECT count(*)::int FROM public.pos_search_products('glorb')), 0, 'M67-18 and the word stops finding it');
RESET ROLE;

SELECT * FROM finish();
ROLLBACK;
