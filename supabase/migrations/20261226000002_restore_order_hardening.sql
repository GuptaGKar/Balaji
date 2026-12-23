-- Security review before version 2.0 (2026-12-23). The live database has 20261102000001 to 20261102000008
-- and 20261107000001 recorded as applied, but parts of them never took effect there: order photos were
-- public, riders could read every order's proofs, staff could write orders without the order rules, and
-- a proof could be recorded without a file. This puts the tested state in place whatever was there; on a
-- database that already has it, nothing changes.
BEGIN;

-- Photos of orders and deliveries are private: the apps open them through links that expire.
UPDATE storage.buckets SET public = false WHERE id IN ('order-images', 'order-proofs');
DROP POLICY IF EXISTS order_images_public_read ON storage.objects;
DROP POLICY IF EXISTS order_proofs_public_read ON storage.objects;
DROP POLICY IF EXISTS order_images_authorized_read ON storage.objects;
CREATE POLICY order_images_authorized_read ON storage.objects
  FOR SELECT TO authenticated
  USING (((bucket_id = 'order-images'::text) AND (EXISTS ( SELECT 1
   FROM profiles p
  WHERE ((p.id = auth.uid()) AND p.is_active))) AND ((("current_role"())::text = ANY (ARRAY['staff'::text, 'manager'::text])) OR ((("current_role"())::text = 'customer'::text) AND ((storage.foldername(name))[1] = (auth.uid())::text)) OR (EXISTS ( SELECT 1
   FROM orders o
  WHERE (o.image_path = objects.name))))));
DROP POLICY IF EXISTS order_proofs_authorized_read ON storage.objects;
CREATE POLICY order_proofs_authorized_read ON storage.objects
  FOR SELECT TO authenticated
  USING (((bucket_id = 'order-proofs'::text) AND (EXISTS ( SELECT 1
   FROM profiles p
  WHERE ((p.id = auth.uid()) AND p.is_active))) AND ((("current_role"())::text = ANY (ARRAY['staff'::text, 'manager'::text])) OR (EXISTS ( SELECT 1
   FROM order_proofs p
  WHERE (p.path = objects.name))))));
DROP POLICY IF EXISTS order_proofs_read ON public.order_proofs;
CREATE POLICY order_proofs_read ON public.order_proofs
  FOR SELECT TO authenticated
  USING (((EXISTS ( SELECT 1
   FROM profiles p
  WHERE ((p.id = auth.uid()) AND p.is_active))) AND ((("current_role"())::text = ANY (ARRAY['staff'::text, 'manager'::text])) OR (EXISTS ( SELECT 1
   FROM orders o
  WHERE ((o.id = order_proofs.order_id) AND ((o.customer_id = auth.uid()) OR ((("current_role"())::text = 'delivery'::text) AND (EXISTS ( SELECT 1
           FROM order_assignments a
          WHERE ((a.order_id = o.id) AND (a.delivery_user_id = auth.uid()) AND (a.unassigned_at IS NULL))))))))))));

-- Orders change only through the order functions, which check status, stock and money.
DROP POLICY IF EXISTS orders_update_status_staff ON public.orders;
REVOKE INSERT, UPDATE, DELETE, TRUNCATE, REFERENCES, TRIGGER ON public.orders FROM anon, authenticated;
REVOKE INSERT, UPDATE, DELETE, TRUNCATE, REFERENCES, TRIGGER ON public.app_releases FROM anon;

CREATE OR REPLACE FUNCTION public.attach_order_proof(p_order_id uuid, p_stage text, p_kind text, p_path text)
 RETURNS jsonb
 LANGUAGE plpgsql
 SECURITY DEFINER
 SET search_path TO ''
AS $function$
DECLARE
  v_user_id uuid := auth.uid();
  v_role text := public.current_role()::text;
  v_order public.orders%ROWTYPE;
  v_path text := btrim(COALESCE(p_path, ''));
BEGIN
  IF v_user_id IS NULL THEN
    RETURN jsonb_build_object('error', 'UNAUTHENTICATED', 'message', 'Login required');
  END IF;

  IF p_stage NOT IN ('dispatch', 'delivery') THEN
    RETURN jsonb_build_object('error', 'VALIDATION_FAILED', 'message', 'Unknown proof stage');
  END IF;

  -- Dispatch proof is staff work, delivery proof is the rider's.
  IF p_stage = 'dispatch' AND v_role NOT IN ('staff', 'manager') THEN
    RETURN jsonb_build_object('error', 'FORBIDDEN', 'message', 'Staff access required for dispatch proof');
  END IF;
  IF p_stage = 'delivery' AND v_role NOT IN ('delivery', 'staff', 'manager') THEN
    RETURN jsonb_build_object('error', 'FORBIDDEN', 'message', 'Rider access required for delivery proof');
  END IF;

  IF p_kind NOT IN ('image', 'video') THEN
    RETURN jsonb_build_object('error', 'VALIDATION_FAILED', 'message', 'Proof must be an image or a video');
  END IF;

  IF v_path NOT LIKE v_user_id::text || '/%' THEN
    RETURN jsonb_build_object('error', 'VALIDATION_FAILED', 'message', 'Invalid proof path');
  END IF;

  IF p_kind = 'video' AND v_path !~* '\.(mp4|mov|webm)$' THEN
    RETURN jsonb_build_object('error', 'VALIDATION_FAILED', 'message', 'Video must be mp4, mov or webm');
  END IF;
  IF p_kind = 'image' AND v_path !~* '\.(jpg|jpeg|png|webp)$' THEN
    RETURN jsonb_build_object('error', 'VALIDATION_FAILED', 'message', 'Photo must be jpg, png or webp');
  END IF;

  SELECT * INTO v_order FROM public.orders WHERE id = p_order_id;
  IF NOT FOUND THEN
    RETURN jsonb_build_object('error', 'NOT_FOUND', 'message', 'Order not found');
  END IF;

  -- The definer bypasses RLS, so assignment must be checked inside the RPC.
  IF v_role = 'delivery' AND NOT EXISTS (
    SELECT 1 FROM public.order_assignments a
    WHERE a.order_id = p_order_id
      AND a.delivery_user_id = v_user_id
      AND a.unassigned_at IS NULL
  ) THEN
    RETURN jsonb_build_object('error', 'FORBIDDEN', 'message', 'Order is not assigned to this rider');
  END IF;

  -- Dispatch proof can be taken while the order is still being picked or packed.
  IF p_stage = 'dispatch' AND v_order.status::text IN
     ('out_for_delivery', 'delivered', 'cancelled', 'rejected', 'delivery_failed') THEN
    RETURN jsonb_build_object('error', 'VALIDATION_FAILED',
      'message', 'The order has already left the store');
  END IF;

  -- Delivery proof belongs to the trip that is in progress.
  IF p_stage = 'delivery' AND v_order.status::text <> 'out_for_delivery' THEN
    RETURN jsonb_build_object('error', 'VALIDATION_FAILED',
      'message', 'Delivery proof can only be added while the order is out for delivery');
  END IF;

  -- A path alone is not evidence: the Storage upload must have completed first.
  -- Optional JSON fields keep this compatible with older managed Storage schemas.
  IF NOT EXISTS (
    SELECT 1 FROM storage.objects o
    WHERE o.bucket_id = 'order-proofs' AND o.name = v_path
      AND NOT COALESCE((to_jsonb(o)->>'is_delete_marker')::boolean, false)
      AND to_jsonb(o)->>'archived_at' IS NULL
  ) THEN
    RETURN jsonb_build_object('error', 'VALIDATION_FAILED', 'message', 'Upload the proof file before attaching it');
  END IF;

  INSERT INTO public.order_proofs (order_id, stage, kind, path, uploaded_by)
  VALUES (p_order_id, p_stage, p_kind, v_path, v_user_id)
  ON CONFLICT (order_id, stage) DO UPDATE SET
    kind = EXCLUDED.kind,
    path = EXCLUDED.path,
    uploaded_by = EXCLUDED.uploaded_by,
    created_at = now();

  RETURN jsonb_build_object('order_id', p_order_id, 'stage', p_stage, 'kind', p_kind, 'path', v_path);
END;
$function$;

CREATE OR REPLACE FUNCTION public.enforce_order_proof_status()
 RETURNS trigger
 LANGUAGE plpgsql
 SECURITY DEFINER
 SET search_path TO ''
AS $function$
BEGIN
  -- Only user-authenticated changes are policed. Service-role maintenance
  -- (migrations, support fixes) runs without a JWT and stays possible.
  IF auth.uid() IS NULL THEN
    RETURN NEW;
  END IF;

  IF NEW.status::text = 'out_for_delivery'
     AND OLD.status::text IS DISTINCT FROM NEW.status::text
     AND NOT EXISTS (
       SELECT 1 FROM public.order_proofs p
       JOIN storage.objects o ON o.bucket_id = 'order-proofs' AND o.name = p.path
       WHERE p.order_id = NEW.id AND p.stage = 'dispatch'
         AND NOT COALESCE((to_jsonb(o)->>'is_delete_marker')::boolean, false)
         AND to_jsonb(o)->>'archived_at' IS NULL
     ) THEN
    RAISE EXCEPTION 'Upload a photo or video of the packed items before marking this order out for delivery.'
      USING ERRCODE = '23514';
  END IF;

  IF NEW.status::text = 'delivered'
     AND OLD.status::text IS DISTINCT FROM NEW.status::text
     AND NOT EXISTS (
       SELECT 1 FROM public.order_proofs p
       JOIN storage.objects o ON o.bucket_id = 'order-proofs' AND o.name = p.path
       WHERE p.order_id = NEW.id AND p.stage = 'delivery'
         AND NOT COALESCE((to_jsonb(o)->>'is_delete_marker')::boolean, false)
         AND to_jsonb(o)->>'archived_at' IS NULL
     ) THEN
    RAISE EXCEPTION 'Upload a delivery photo or video before marking this order delivered.'
      USING ERRCODE = '23514';
  END IF;

  RETURN NEW;
END;
$function$;

CREATE OR REPLACE FUNCTION public.update_product_price(p_product_id uuid, p_price_paise bigint, p_mrp_paise bigint DEFAULT NULL::bigint)
 RETURNS jsonb
 LANGUAGE plpgsql
 SECURITY DEFINER
 SET search_path TO ''
AS $function$
DECLARE
  v_role public.user_role;
  v_product public.products%ROWTYPE;
BEGIN
  v_role := public.current_role();
  IF v_role NOT IN ('manager'::public.user_role, 'staff'::public.user_role) THEN
    RAISE EXCEPTION 'Only staff or managers can update product prices.';
  END IF;

  IF p_price_paise IS NULL OR p_price_paise <= 0 THEN
    RAISE EXCEPTION 'Selling price must be greater than zero.';
  END IF;

  IF p_mrp_paise IS NOT NULL AND p_mrp_paise < 0 THEN
    RAISE EXCEPTION 'MRP cannot be negative.';
  END IF;

  UPDATE public.products
  SET price_paise = p_price_paise,
      mrp_paise = p_mrp_paise,
      updated_at = now()
  WHERE id = p_product_id
  RETURNING * INTO v_product;

  IF NOT FOUND THEN
    RAISE EXCEPTION 'Product not found.';
  END IF;

  RETURN jsonb_build_object(
    'success', true,
    'id', v_product.id,
    'price_paise', v_product.price_paise,
    'mrp_paise', v_product.mrp_paise
  );
END;
$function$;

DROP FUNCTION IF EXISTS public.get_low_stock_products();
CREATE OR REPLACE FUNCTION public.get_low_stock_products()
 RETURNS TABLE(id uuid, sku text, name text, stock_qty bigint, low_stock_threshold bigint, quantity_type quantity_type, unit_label text, price_basis_qty bigint, price_paise bigint, mrp_paise bigint)
 LANGUAGE plpgsql
 SECURITY DEFINER
 SET search_path TO ''
AS $function$
BEGIN
  IF public.current_role() NOT IN ('staff','manager') THEN
    RETURN;
  END IF;

  RETURN QUERY
  SELECT p.id, p.sku, p.name, p.stock_qty, p.low_stock_threshold,
         p.quantity_type, p.unit_label, p.price_basis_qty, p.price_paise, p.mrp_paise
  FROM public.products p
  WHERE p.active = true
    AND p.stock_qty <= p.low_stock_threshold
  ORDER BY p.low_stock_threshold - p.stock_qty DESC, p.name;
END;
$function$;

REVOKE ALL ON FUNCTION public.attach_order_proof(uuid, text, text, text) FROM PUBLIC, anon;
GRANT EXECUTE ON FUNCTION public.attach_order_proof(uuid, text, text, text) TO authenticated;
REVOKE ALL ON FUNCTION public.update_product_price(uuid, bigint, bigint) FROM PUBLIC, anon;
GRANT EXECUTE ON FUNCTION public.update_product_price(uuid, bigint, bigint) TO authenticated;
REVOKE ALL ON FUNCTION public.get_low_stock_products() FROM PUBLIC, anon;
GRANT EXECUTE ON FUNCTION public.get_low_stock_products() TO authenticated;
REVOKE ALL ON FUNCTION public.save_settings(jsonb) FROM PUBLIC, anon;
GRANT EXECUTE ON FUNCTION public.save_settings(jsonb) TO authenticated;
-- Trigger functions are never called directly.
REVOKE ALL ON FUNCTION public.enforce_order_proof_status() FROM PUBLIC, anon, authenticated;
REVOKE ALL ON FUNCTION public.handle_new_user() FROM PUBLIC, anon, authenticated;

COMMIT;

NOTIFY pgrst, 'reload schema';
