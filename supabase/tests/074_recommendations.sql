-- pgTAP 074: each customer gets their own suggestions through the request the released app makes.
BEGIN;
CREATE EXTENSION IF NOT EXISTS pgtap WITH SCHEMA extensions;
SET LOCAL search_path = public, extensions;
SELECT plan(29);

-- Three customers and a manager, a rider and staff. Nothing here is real.
INSERT INTO auth.users (instance_id, id, aud, role, email, encrypted_password, email_confirmed_at, created_at, updated_at)
SELECT '00000000-0000-0000-0000-000000000000', ('74000000-0000-4000-8000-00000000000' || n)::uuid, 'authenticated', 'authenticated',
       'm074-' || n || '@test.invalid', 'x', now(), now(), now() FROM generate_series(1, 6) n;
INSERT INTO public.profiles (id, role, display_name, is_active) VALUES
  ('74000000-0000-4000-8000-000000000001', 'customer', 'M074 Snacks', true),
  ('74000000-0000-4000-8000-000000000002', 'customer', 'M074 Cooking', true),
  ('74000000-0000-4000-8000-000000000003', 'customer', 'M074 New', true),
  ('74000000-0000-4000-8000-000000000004', 'manager', 'M074 Manager', true),
  ('74000000-0000-4000-8000-000000000005', 'staff', 'M074 Staff', true),
  ('74000000-0000-4000-8000-000000000006', 'customer', 'M074 Others', true)
ON CONFLICT (id) DO UPDATE SET role = EXCLUDED.role, is_active = true, display_name = EXCLUDED.display_name;

-- Only these items and orders count inside this test.
UPDATE public.recommendation_settings SET enabled = DEFAULT;
UPDATE public.storefront_sections SET active = false;
UPDATE public.orders SET status = 'cancelled' WHERE status <> 'cancelled';
UPDATE public.products SET available = false;
INSERT INTO public.categories (id, name, slug, active) VALUES
  ('74c00000-0000-4000-8000-000000000001', 'M074 Snacks', 'm074-snacks', true),
  ('74c00000-0000-4000-8000-000000000002', 'M074 Cooking', 'm074-cooking', true);
INSERT INTO public.products (id, sku, name, category_id, quantity_type, price_paise, price_basis_qty, unit_label, step_qty, min_qty, stock_qty, active, available)
SELECT ('74a00000-0000-4000-8000-0000000000' || lpad(n::text, 2, '0'))::uuid, 'M074-' || n, 'M074 item ' || n,
       ('74c00000-0000-4000-8000-00000000000' || CASE WHEN n <= 6 THEN 1 ELSE 2 END)::uuid, 'PACKED', 1000, 1, 'pack', 1, 1, 50, true, true
  FROM generate_series(1, 12) n;

CREATE FUNCTION pg_temp.item(n integer) RETURNS uuid LANGUAGE sql IMMUTABLE AS
  $$ SELECT ('74a00000-0000-4000-8000-0000000000' || lpad(n::text, 2, '0'))::uuid $$;
CREATE FUNCTION pg_temp.buy(p_no integer, p_customer integer, p_status text, p_items integer[], p_when timestamptz DEFAULT now() - interval '2 days')
RETURNS void LANGUAGE sql AS $$
  INSERT INTO public.orders (id, public_order_number, customer_id, address_snapshot, status, created_at)
  VALUES (('74b00000-0000-4000-8000-0000000000' || lpad(p_no::text, 2, '0'))::uuid, 'M074-' || p_no,
          ('74000000-0000-4000-8000-00000000000' || p_customer)::uuid, '{}', p_status::public.order_status, p_when);
  INSERT INTO public.order_items (order_id, product_id, sku_snapshot, name_snapshot, quantity_type_snapshot, unit_label_snapshot, price_basis_qty_snapshot, qty_base, unit_price_paise, line_total_paise)
  SELECT ('74b00000-0000-4000-8000-0000000000' || lpad(p_no::text, 2, '0'))::uuid, pg_temp.item(i), 'M074', 'M074', 'PACKED', 'pack', 1, 1, 1000, 1000 FROM unnest(p_items) i $$;
CREATE FUNCTION pg_temp.row_ids() RETURNS uuid[] LANGUAGE sql AS $$
  SELECT array_agg(x::uuid) FROM jsonb_array_elements_text(public.get_storefront('home') -> 0 -> 'item_ids') x $$;
GRANT USAGE ON SCHEMA extensions TO authenticated, anon;

-- Other people buy 1+2+3 (snacks) and 7+8+9 (cooking) together. Customer 1 has 1, customer 2 has 7.
SELECT pg_temp.buy(1, 6, 'delivered', ARRAY[1,2,3]);
SELECT pg_temp.buy(2, 6, 'delivered', ARRAY[1,2,3]);
SELECT pg_temp.buy(3, 6, 'delivered', ARRAY[7,8,9]);
SELECT pg_temp.buy(4, 6, 'delivered', ARRAY[7,8,9]);
SELECT pg_temp.buy(5, 1, 'delivered', ARRAY[1]);
SELECT pg_temp.buy(6, 2, 'pending_review', ARRAY[7]);
SELECT pg_temp.buy(7, 1, 'cancelled', ARRAY[12]);
SELECT pg_temp.buy(8, 3, 'rejected', ARRAY[11]);

SELECT public.refresh_recommendations();
SELECT is((SELECT count(*)::integer FROM public.customer_recommendations WHERE customer_id = '74000000-0000-4000-8000-000000000001' AND product_id = pg_temp.item(12)), 0,
  'M74-29 an item from a cancelled order is left to Buy Again');
SET LOCAL ROLE authenticated;
SET LOCAL request.jwt.claims = '{"sub":"74000000-0000-4000-8000-000000000001","role":"authenticated"}';
SELECT is(public.get_storefront('home'), '[]'::jsonb, 'M74-01 off by default: Home is unchanged');

SET LOCAL request.jwt.claims = '{"sub":"74000000-0000-4000-8000-000000000004","role":"authenticated"}';
SELECT is(public.save_recommendation_settings(true, '', 'Popular', true, 6) ->> 'error', 'INVALID_TITLE', 'M74-02 a heading is required');
SELECT is(public.save_recommendation_settings(true, 'For you', 'Popular', true, 50) ->> 'error', 'INVALID_COUNT', 'M74-03 the row length is limited');
SELECT is(public.save_recommendation_settings(true, 'Recommended for you', 'Popular in our shop', true, 6) ->> 'success', 'true', 'M74-04 a manager switches it on');

-- The same request, two customers, two different answers.
SET LOCAL request.jwt.claims = '{"sub":"74000000-0000-4000-8000-000000000001","role":"authenticated"}';
SELECT is((pg_temp.row_ids())[1:2] <@ ARRAY[pg_temp.item(2), pg_temp.item(3)], true, 'M74-05 customer 1 bought snacks: snacks bought together come first');
SELECT is(pg_temp.item(1) = ANY (pg_temp.row_ids()), false, 'M74-06 an item already bought is not suggested');
SELECT is(public.get_storefront('home') -> 0 ->> 'title', 'Recommended for you', 'M74-07 the row carries the chosen heading');
SELECT is((SELECT array_agg(k ORDER BY k) FROM jsonb_object_keys(public.get_storefront('home') -> 0) k),
  ARRAY['id','item_ids','section_type','subtitle','title','updated_at'], 'M74-08 the same fields as every other row, no price or stock');
CREATE TEMP TABLE seen AS SELECT pg_temp.row_ids() AS one;
SET LOCAL request.jwt.claims = '{"sub":"74000000-0000-4000-8000-000000000002","role":"authenticated"}';
SELECT is((pg_temp.row_ids())[1:2] <@ ARRAY[pg_temp.item(8), pg_temp.item(9)], true, 'M74-09 customer 2 cooks: the same request gives cooking items first');
SELECT isnt(pg_temp.row_ids(), (SELECT one FROM seen), 'M74-10 two customers get two different lists');
SET LOCAL request.jwt.claims = '{"sub":"74000000-0000-4000-8000-000000000003","role":"authenticated"}';
SELECT is(public.get_storefront('home') -> 0 ->> 'title', 'Popular in our shop', 'M74-11 a customer with no completed order gets the popular items');
SELECT is(pg_temp.item(11) = ANY (pg_temp.row_ids()) OR pg_temp.item(12) = ANY (pg_temp.row_ids()), false, 'M74-12 cancelled and rejected orders do not count');
SELECT is(public.get_storefront('categories'), '[]'::jsonb, 'M74-13 only Home gets the row');

-- Privacy: customers, staff and visitors cannot read the analysis or the tables.
SELECT throws_ok('SELECT public.get_recommendation_report()', '42501', NULL, 'M74-14 a customer cannot read the report');
SELECT throws_ok('SELECT count(*) FROM public.customer_recommendations', '42501', NULL, 'M74-15 a customer cannot read the lists');
SELECT throws_ok('SELECT count(*) FROM public.recommendation_results', '42501', NULL, 'M74-16 a customer cannot read the results');
SELECT throws_ok('SELECT public.refresh_recommendations()', '42501', NULL, 'M74-17 a customer cannot start the calculation');
SET LOCAL request.jwt.claims = '{"sub":"74000000-0000-4000-8000-000000000005","role":"authenticated"}';
SELECT throws_ok('SELECT public.get_recommendation_report()', '42501', NULL, 'M74-18 store staff cannot read the report');
SELECT throws_ok($$SELECT public.save_recommendation_settings(false, 'a', 'b', true, 6)$$, '42501', NULL, 'M74-19 store staff cannot switch it');
RESET ROLE;
SET LOCAL ROLE anon;
SET LOCAL request.jwt.claims = '{"role":"anon"}';
SELECT is(public.get_storefront('home') -> 0 ->> 'title', 'Popular in our shop', 'M74-20 a visitor gets the popular items');
RESET ROLE;

-- Sold out and hidden items leave the row at once.
UPDATE public.products SET stock_qty = 0 WHERE id = pg_temp.item(2);
SET LOCAL ROLE authenticated;
SET LOCAL request.jwt.claims = '{"sub":"74000000-0000-4000-8000-000000000004","role":"authenticated"}';
SELECT is(public.set_recommendation_hidden(pg_temp.item(3), true) ->> 'success', 'true', 'M74-21 a manager hides an item');
SET LOCAL request.jwt.claims = '{"sub":"74000000-0000-4000-8000-000000000001","role":"authenticated"}';
SELECT is(pg_temp.item(2) = ANY (pg_temp.row_ids()) OR pg_temp.item(3) = ANY (pg_temp.row_ids()), false, 'M74-22 sold out and hidden items are not suggested');
RESET ROLE;

-- Results: customer 1 now orders a suggested item.
UPDATE public.recommendation_results SET suggested_at = now() - interval '1 day';
SELECT pg_temp.buy(9, 1, 'accepted', (SELECT ARRAY[right(product_id::text, 2)::integer] FROM public.recommendation_results
  WHERE customer_id = '74000000-0000-4000-8000-000000000001' AND product_id NOT IN (pg_temp.item(2), pg_temp.item(3)) ORDER BY product_id LIMIT 1), now());
SELECT public.refresh_recommendations();
SELECT is((SELECT count(*)::integer FROM public.recommendation_results WHERE ordered_at IS NOT NULL), 1, 'M74-23 an ordered suggestion is counted once');
SET LOCAL ROLE authenticated;
SET LOCAL request.jwt.claims = '{"sub":"74000000-0000-4000-8000-000000000004","role":"authenticated"}';
SELECT is(public.get_recommendation_report() -> 'numbers' ->> 'ordered', '1', 'M74-24 the manager sees the result');
SELECT is(jsonb_array_length(public.get_recommendation_report() -> 'customers'), 3, 'M74-25 the report lists customers with real orders only');
SELECT is(public.get_recommendation_report() -> 'pairs' -> 0 ->> 'orders_together', '2', 'M74-26 the report shows what is bought together');
RESET ROLE;

-- Customer 2 now owns all but two items: the popular row is better than nothing.
UPDATE public.products SET stock_qty = 50 WHERE id = pg_temp.item(2);
SELECT pg_temp.buy(10, 2, 'delivered', ARRAY[1,2,3,4,5,6,8,9,10], now());
SELECT public.refresh_recommendations();
SET LOCAL ROLE authenticated;
SET LOCAL request.jwt.claims = '{"sub":"74000000-0000-4000-8000-000000000002","role":"authenticated"}';
SELECT is(public.get_storefront('home') -> 0 ->> 'title', 'Popular in our shop', 'M74-28 a customer who has bought almost everything still gets a row');
RESET ROLE;

SELECT public.purge_customer_data('74000000-0000-4000-8000-000000000001');
SELECT is((SELECT count(*)::integer FROM public.customer_recommendations WHERE customer_id = '74000000-0000-4000-8000-000000000001')
        + (SELECT count(*)::integer FROM public.recommendation_results WHERE customer_id = '74000000-0000-4000-8000-000000000001'), 0,
  'M74-27 deleting an account deletes its suggestions');

SELECT * FROM finish();
ROLLBACK;
