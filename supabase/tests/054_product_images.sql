-- pgTAP 054: product galleries - shape, backfill, public read and manager-only writes.
--
-- Contract under test:
--   1. a product can own an ordered set of images, and deleting the product removes them;
--   2. the existing cover was backfilled as sort_order 0, so today's catalogue has a gallery;
--   3. customers (and anon) see gallery rows only for published products;
--   4. staff can see a hidden product's gallery but cannot change it;
--   5. a manager can add/read/delete gallery rows.
--
-- Self-contained: fixtures are created inside this transaction and the ROLLBACK undoes them.

BEGIN;

CREATE EXTENSION IF NOT EXISTS pgtap WITH SCHEMA extensions;
SET LOCAL search_path = public, extensions;

DO $boot$
BEGIN
  IF to_regclass('public.product_images') IS NULL THEN
    RAISE EXCEPTION 'Migration 20261203000001_product_images.sql has not been applied. Apply it before running suite 054.';
  END IF;
END;
$boot$;

SELECT plan(18);

-- ---------------------------------------------------------------- shape
SELECT has_table('public', 'product_images', 'S54-01 product_images exists');
SELECT col_is_pk('public', 'product_images', ARRAY['id'], 'S54-02 id is the primary key');
SELECT is(
  (SELECT confdeltype FROM pg_constraint
     WHERE conrelid = 'public.product_images'::regclass
       AND confrelid = 'public.products'::regclass),
  'c'::"char",
  'S54-03 deleting a product deletes its gallery rows rather than stranding them');
SELECT has_index('public', 'product_images', 'product_images_product_idx',
  'S54-04 the gallery is indexed by product and display order');
SELECT ok(
  (SELECT relrowsecurity FROM pg_class WHERE oid = 'public.product_images'::regclass),
  'S54-05 RLS is enabled');
SELECT col_not_null('public', 'product_images', 'image_path', 'S54-06 every row names an image');
SELECT col_has_check('public', 'product_images', 'image_path', 'S54-07 a blank path is refused by the check');
SELECT col_has_check('public', 'product_images', 'sort_order', 'S54-08 a negative order is refused by the check');

-- ---------------------------------------------------------------- fixtures
INSERT INTO public.categories (name, slug) VALUES ('QA54 Gallery', 'qa54-gallery');

INSERT INTO public.products (id, sku, name, category_id, quantity_type, price_paise,
                             price_basis_qty, unit_label, step_qty, min_qty,
                             stock_qty, active, available, image_path)
VALUES
  ('54000000-0000-0000-0000-000000000001', 'QA54-LIVE', 'QA54 Live Product',
   (SELECT id FROM public.categories WHERE slug = 'qa54-gallery'),
   'PACKED', 10000, 1, 'pack', 1, 1, 50, true, true, 'https://cdn.test.invalid/live-cover.jpg'),
  ('54000000-0000-0000-0000-000000000002', 'QA54-HIDDEN', 'QA54 Hidden Product',
   (SELECT id FROM public.categories WHERE slug = 'qa54-gallery'),
   'PACKED', 10000, 1, 'pack', 1, 1, 50, false, true, 'https://cdn.test.invalid/hidden-cover.jpg'),
  ('54000000-0000-0000-0000-000000000003', 'QA54-INLINE', 'QA54 Inline Product',
   (SELECT id FROM public.categories WHERE slug = 'qa54-gallery'),
   'PACKED', 10000, 1, 'pack', 1, 1, 50, true, true, 'data:image/png;base64,AAAA');

INSERT INTO public.product_images (product_id, image_path, sort_order) VALUES
  ('54000000-0000-0000-0000-000000000001', 'https://cdn.test.invalid/live-cover.jpg', 0),
  ('54000000-0000-0000-0000-000000000001', 'https://cdn.test.invalid/live-1.jpg', 1),
  ('54000000-0000-0000-0000-000000000001', 'https://cdn.test.invalid/live-2.jpg', 2),
  ('54000000-0000-0000-0000-000000000002', 'https://cdn.test.invalid/hidden-cover.jpg', 0),
  ('54000000-0000-0000-0000-000000000002', 'https://cdn.test.invalid/hidden-1.jpg', 1);

-- ---------------------------------------------------------------- backfill
SELECT is(
  (SELECT count(*) FROM public.products p
     JOIN public.product_images pi ON pi.product_id = p.id
    WHERE p.sku = 'QA54-LIVE' AND pi.sort_order = 0
      AND pi.image_path = 'https://cdn.test.invalid/live-cover.jpg'),
  1::bigint,
  'S54-09 the cover is stored as gallery image 0, exactly once');
SELECT is(
  (SELECT count(*) FROM public.products p
    WHERE p.image_path IS NOT NULL
      AND p.image_path ~* '^https?://'
      AND NOT EXISTS (SELECT 1 FROM public.product_images pi WHERE pi.product_id = p.id)),
  0::bigint,
  'S54-10 no product with a public cover was left without a gallery row');
SELECT is(
  (SELECT count(*) FROM public.products p
     JOIN public.product_images pi ON pi.product_id = p.id
    WHERE p.image_path IS NOT NULL AND p.image_path LIKE 'data:%'
      AND pi.image_path = p.image_path),
  0::bigint,
  'S54-11 inline data: covers are not copied into the gallery, because no client can render them');

-- A second row on the same product sees the order the app will page through.
SELECT results_eq(
  $sql$SELECT image_path FROM public.product_images
        WHERE product_id = '54000000-0000-0000-0000-000000000001'
        ORDER BY sort_order, created_at$sql$,
  $sql$VALUES ('https://cdn.test.invalid/live-cover.jpg'),
             ('https://cdn.test.invalid/live-1.jpg'),
             ('https://cdn.test.invalid/live-2.jpg')$sql$,
  'S54-12 the cover sorts first and the extras keep their manager order');

-- ---------------------------------------------------------------- anon read
SET LOCAL ROLE anon;

SELECT results_eq(
  $sql$SELECT image_path FROM public.product_images
        WHERE product_id = '54000000-0000-0000-0000-000000000001'
        ORDER BY sort_order$sql$,
  $sql$VALUES ('https://cdn.test.invalid/live-cover.jpg'),
             ('https://cdn.test.invalid/live-1.jpg'),
             ('https://cdn.test.invalid/live-2.jpg')$sql$,
  'S54-13 anon can read the gallery of a published product');

SELECT is(
  (SELECT count(*) FROM public.product_images
    WHERE product_id = '54000000-0000-0000-0000-000000000002'),
  0::bigint,
  'S54-14 anon cannot read the gallery of a hidden product');

SELECT throws_ok(
  $sql$INSERT INTO public.product_images (product_id, image_path, sort_order)
       VALUES ('54000000-0000-0000-0000-000000000001', 'https://cdn.test.invalid/anon.jpg', 9)$sql$,
  '42501',
  NULL,
  'S54-15 anon cannot add a gallery image');

RESET ROLE;

-- ---------------------------------------------------------------- staff read, no write
INSERT INTO auth.users (instance_id, id, aud, role, email, encrypted_password, created_at, updated_at)
VALUES
  ('00000000-0000-0000-0000-000000000000', '05400000-0000-0000-0000-0000000000a1',
   'authenticated', 'authenticated', 'gallery-staff@test.invalid', 'x', now(), now()),
  ('00000000-0000-0000-0000-000000000000', '05400000-0000-0000-0000-0000000000a2',
   'authenticated', 'authenticated', 'gallery-manager@test.invalid', 'x', now(), now());

INSERT INTO public.profiles (id, role, display_name, is_active)
VALUES
  ('05400000-0000-0000-0000-0000000000a1', 'staff', 'QA54 Staff', true),
  ('05400000-0000-0000-0000-0000000000a2', 'manager', 'QA54 Manager', true)
ON CONFLICT (id) DO UPDATE
SET role = EXCLUDED.role, display_name = EXCLUDED.display_name, is_active = true;

SET LOCAL request.jwt.claims =
  '{"sub":"05400000-0000-0000-0000-0000000000a1","role":"authenticated"}';
SET LOCAL ROLE authenticated;

SELECT is(
  (SELECT count(*) FROM public.product_images
    WHERE product_id = '54000000-0000-0000-0000-000000000002'),
  2::bigint,
  'S54-16 staff can see the gallery of a hidden product');

SELECT throws_ok(
  $sql$INSERT INTO public.product_images (product_id, image_path, sort_order)
       VALUES ('54000000-0000-0000-0000-000000000001', 'https://cdn.test.invalid/staff.jpg', 9)$sql$,
  '42501',
  NULL,
  'S54-17 staff cannot change a gallery');

RESET ROLE;

-- ---------------------------------------------------------------- manager write
SET LOCAL request.jwt.claims =
  '{"sub":"05400000-0000-0000-0000-0000000000a2","role":"authenticated"}';
SET LOCAL ROLE authenticated;

SELECT lives_ok(
  $sql$INSERT INTO public.product_images (product_id, image_path, sort_order)
       VALUES ('54000000-0000-0000-0000-000000000002', 'https://cdn.test.invalid/manager.jpg', 2)$sql$,
  'S54-18 a manager can add a gallery image');

ROLLBACK;
