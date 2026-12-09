-- Product galleries: multiple images per product, ordered by the manager.
--
-- `products.image_path` stays the cover image and the one column every existing client
-- already reads (catalogue cards, bills, older app builds). The gallery is additive:
-- rows here are rendered after the cover on the product page, and the cover remains the
-- first image everywhere else. Nothing about pricing, stock or order snapshots changes.
--
-- Backfill copies only public http(s) covers, which is what the Android app can load.
-- Older inline data: URIs are deliberately skipped: they are not advertised to the app
-- today (see 20261026000002), and copying them would fill the gallery with images no
-- client can display.

CREATE TABLE IF NOT EXISTS public.product_images (
  id uuid PRIMARY KEY DEFAULT gen_random_uuid(),
  product_id uuid NOT NULL REFERENCES public.products(id) ON DELETE CASCADE,
  image_path text NOT NULL CHECK (btrim(image_path) <> '' AND char_length(image_path) <= 2048),
  sort_order integer NOT NULL DEFAULT 0 CHECK (sort_order >= 0),
  created_at timestamptz NOT NULL DEFAULT now()
);

CREATE INDEX IF NOT EXISTS product_images_product_idx
  ON public.product_images (product_id, sort_order, created_at);

-- The cover is already on products. Seed it as image 0 once, without duplicating a row if
-- this migration is ever re-run against a database that already has gallery entries.
INSERT INTO public.product_images (product_id, image_path, sort_order)
SELECT p.id, btrim(p.image_path), 0
  FROM public.products p
 WHERE p.image_path IS NOT NULL
   AND btrim(p.image_path) <> ''
   AND p.image_path ~* '^https?://'
   AND NOT EXISTS (
     SELECT 1 FROM public.product_images pi WHERE pi.product_id = p.id
   );

ALTER TABLE public.product_images ENABLE ROW LEVEL SECURITY;

-- Published catalogue images are public, exactly like the products they belong to.
DROP POLICY IF EXISTS "product_images_read_published" ON public.product_images;
CREATE POLICY "product_images_read_published" ON public.product_images
  FOR SELECT TO anon, authenticated
  USING (
    EXISTS (
      SELECT 1 FROM public.products p
       WHERE p.id = product_images.product_id
         AND p.active = true
         AND p.available = true
    )
  );

-- Managers and staff can see the gallery of an archived or hidden product too, so editing
-- it is possible before it is published again. Customers never gain anything from this
-- policy because current_role() is not their role.
DROP POLICY IF EXISTS "product_images_read_staff" ON public.product_images;
CREATE POLICY "product_images_read_staff" ON public.product_images
  FOR SELECT TO authenticated
  USING (public.current_role()::text IN ('staff', 'manager'));

-- Only a manager may change a gallery. Staff can read it, matching the catalogue rule that
-- prices and product content are manager-only.
DROP POLICY IF EXISTS "product_images_write_manager" ON public.product_images;
CREATE POLICY "product_images_write_manager" ON public.product_images
  FOR ALL TO authenticated
  USING (public.current_role() = 'manager'::public.user_role)
  WITH CHECK (public.current_role() = 'manager'::public.user_role);

REVOKE ALL ON public.product_images FROM anon, authenticated;
GRANT SELECT ON public.product_images TO anon, authenticated;
GRANT INSERT, UPDATE, DELETE ON public.product_images TO authenticated;

COMMENT ON TABLE public.product_images IS
  'Manager-uploaded product gallery. products.image_path remains the cover; rows here are ordered by sort_order.';
COMMENT ON COLUMN public.product_images.sort_order IS
  'Ascending display order within one product. Ties are broken by created_at so the pager is stable.';

-- The catalogue apps read this table through PostgREST embeds, so it has to be visible in
-- the schema cache immediately.
NOTIFY pgrst, 'reload schema';
