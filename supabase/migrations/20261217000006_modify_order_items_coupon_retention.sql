-- Migration: 20261217000006_modify_order_items_coupon_retention.sql
-- Follow-up to 20261217000004_modify_order_items.sql.
-- quote_cart() checks coupon usage against coupons.times_used. The order being
-- edited already counted as one use of its own coupon, so retaining a coupon
-- (notably a single-use personal reward coupon, usage_limit = 1) failed as
-- "usage limit reached" against itself. Before re-quoting, temporarily release
-- this order's own use of its current coupon; restore it if the coupon is kept,
-- or leave it released if the coupon is removed/replaced. Failed edits restore
-- the counter along with the temporary stock restoration.

BEGIN;

CREATE OR REPLACE FUNCTION public.modify_order_items(
  p_order_id uuid,
  p_items jsonb,
  p_coupon_code text DEFAULT NULL,
  p_free_item_product_id uuid DEFAULT NULL,
  p_reason text DEFAULT NULL
)
RETURNS jsonb
LANGUAGE plpgsql
SECURITY DEFINER
SET search_path = ''
AS $function$
DECLARE
  v_uid uuid := auth.uid();
  v_profile public.profiles%ROWTYPE;
  v_order public.orders%ROWTYPE;
  v_settings public.store_settings%ROWTYPE;
  v_reason text := COALESCE(NULLIF(btrim(COALESCE(p_reason, '')), ''), 'Order modified');

  v_item jsonb;
  v_line jsonb;
  v_old_items jsonb := '[]'::jsonb;
  v_new_items_snapshot jsonb := '[]'::jsonb;
  v_old_qty jsonb := '{}'::jsonb;
  v_new_qty jsonb := '{}'::jsonb;
  v_old_product_ids uuid[] := '{}';
  v_new_ids uuid[] := '{}';
  v_clean_items jsonb := '[]'::jsonb;
  v_handled_regular uuid[] := '{}';
  v_handled_free boolean := false;

  v_pid uuid;
  v_pid_text text;
  v_coupon_key text;
  v_qty_text text;
  v_qty bigint;
  v_old_q bigint;
  v_new_q bigint;
  v_delta bigint;
  v_product public.products%ROWTYPE;
  v_free_product public.products%ROWTYPE;

  v_old_free_id uuid := NULL;
  v_new_free_id uuid := NULL;
  v_free_qty_new bigint := 0;

  v_old_coupon_id uuid := NULL;
  v_new_coupon_id uuid := NULL;
  v_old_coupon_code text := NULL;
  v_new_coupon_code text := NULL;
  v_coupon_code text := NULL;
  v_desired_coupon public.coupons%ROWTYPE;
  v_new_coupon public.coupons%ROWTYPE;
  v_free_item_id uuid := NULL;
  v_old_coupon_decremented boolean := false;

  v_quote jsonb;
  v_warning text := NULL;
  v_error jsonb := NULL;
  v_pin text;
  v_lat double precision;
  v_lng double precision;
  v_fee_breakdown jsonb;
BEGIN
  IF v_uid IS NULL THEN
    RETURN jsonb_build_object('error', 'UNAUTHENTICATED', 'message', 'Login required');
  END IF;

  SELECT * INTO v_profile FROM public.profiles WHERE id = v_uid;
  IF NOT FOUND OR NOT v_profile.is_active THEN
    RETURN jsonb_build_object('error', 'FORBIDDEN', 'message', 'Active account required');
  END IF;

  IF p_order_id IS NULL THEN
    RETURN jsonb_build_object('error', 'VALIDATION_FAILED', 'message', 'Order id is required');
  END IF;

  -- Validate payload shape before locking or touching any row.
  IF p_items IS NULL OR jsonb_typeof(p_items) <> 'array' OR jsonb_array_length(p_items) = 0 THEN
    RETURN jsonb_build_object('error', 'EMPTY_CART', 'message', 'Order must contain at least one item');
  END IF;

  FOR v_item IN SELECT value FROM jsonb_array_elements(p_items)
  LOOP
    IF jsonb_typeof(v_item) <> 'object' THEN
      RETURN jsonb_build_object('error', 'VALIDATION_FAILED', 'message', 'Each item must be an object');
    END IF;

    v_pid_text := lower(COALESCE(v_item->>'product_id', ''));
    IF v_pid_text !~ '^[0-9a-f]{8}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{12}$' THEN
      RETURN jsonb_build_object('error', 'VALIDATION_FAILED', 'message', 'Invalid product id');
    END IF;
    v_pid := v_pid_text::uuid;

    IF v_pid = ANY (v_new_ids) THEN
      RETURN jsonb_build_object('error', 'DUPLICATE_ITEM', 'message', 'Each product can appear only once');
    END IF;

    v_qty_text := v_item->>'qty_base';
    IF v_qty_text IS NULL OR v_qty_text !~ '^\d+$' THEN
      RETURN jsonb_build_object('error', 'QTY_INVALID', 'message', 'Quantity must be a positive whole number');
    END IF;
    v_qty := v_qty_text::bigint;
    IF v_qty <= 0 THEN
      RETURN jsonb_build_object('error', 'QTY_INVALID', 'message', 'Quantity must be a positive whole number');
    END IF;

    v_new_ids := array_append(v_new_ids, v_pid);
    v_clean_items := v_clean_items || jsonb_build_array(jsonb_build_object(
      'product_id', v_pid::text,
      'qty_base', v_qty
    ));
  END LOOP;

  -- Lock the order row, then enforce authorization and editability.
  SELECT * INTO v_order FROM public.orders WHERE id = p_order_id FOR UPDATE;
  IF NOT FOUND THEN
    RETURN jsonb_build_object('error', 'NOT_FOUND', 'message', 'Order not found');
  END IF;

  IF NOT (
    v_profile.role IN ('staff'::public.user_role, 'manager'::public.user_role)
    OR (v_profile.role = 'customer'::public.user_role AND v_order.customer_id = v_uid)
  ) THEN
    RETURN jsonb_build_object('error', 'FORBIDDEN', 'message', 'You cannot modify this order');
  END IF;

  IF v_order.status <> 'pending_review'::public.order_status THEN
    RETURN jsonb_build_object('error', 'INVALID_STATUS',
      'message', 'Orders can only be modified before they are accepted');
  END IF;

  IF EXISTS (
    SELECT 1 FROM public.bills
    WHERE order_id = p_order_id AND status = 'ISSUED'::public.bill_status
  ) THEN
    RETURN jsonb_build_object('error', 'BILL_ISSUED',
      'message', 'This order already has an issued bill and cannot be modified');
  END IF;

  IF v_order.payment_status NOT IN ('unpaid'::public.payment_status, 'failed'::public.payment_status)
     OR EXISTS (
       SELECT 1 FROM public.payments
       WHERE order_id = p_order_id
         AND status IN ('pending', 'paid', 'refund_pending', 'partially_refunded', 'refunded')
     ) THEN
    RETURN jsonb_build_object('error', 'PAYMENT_IN_PROGRESS',
      'message', 'Orders with a pending or completed payment cannot be modified');
  END IF;

  SELECT * INTO v_settings FROM public.store_settings;

  -- Snapshot current active items and aggregate their reserved stock.
  FOR v_item IN
    SELECT to_jsonb(oi)
    FROM public.order_items oi
    WHERE oi.order_id = p_order_id AND oi.removed_at IS NULL
    ORDER BY oi.id
  LOOP
    v_old_items := v_old_items || jsonb_build_array(v_item);

    IF NULLIF(v_item->>'product_id', '') IS NOT NULL THEN
      v_pid := (v_item->>'product_id')::uuid;
      IF NOT v_pid = ANY (v_old_product_ids) THEN
        v_old_product_ids := array_append(v_old_product_ids, v_pid);
      END IF;
      v_old_qty := jsonb_set(
        v_old_qty,
        ARRAY[v_pid::text],
        to_jsonb(COALESCE((v_old_qty->>v_pid::text)::bigint, 0) + (v_item->>'qty_base')::bigint),
        true
      );
      IF COALESCE((v_item->>'is_free_item')::boolean, false) AND v_old_free_id IS NULL THEN
        v_old_free_id := v_pid;
      END IF;
    END IF;
  END LOOP;

  v_old_coupon_code := NULLIF(btrim(COALESCE(v_order.coupon_code, '')), '');
  v_old_coupon_id := v_order.coupon_id;
  IF v_old_coupon_code IS NULL AND v_old_coupon_id IS NOT NULL THEN
    SELECT code INTO v_old_coupon_code FROM public.coupons WHERE id = v_old_coupon_id;
  END IF;
  IF v_old_coupon_id IS NULL AND v_old_coupon_code IS NOT NULL THEN
    SELECT id INTO v_old_coupon_id FROM public.coupons WHERE code = v_old_coupon_code;
  END IF;

  -- NULL p_coupon_code preserves the order's current coupon; '' removes it.
  IF p_coupon_code IS NULL THEN
    v_coupon_code := v_old_coupon_code;
  ELSE
    v_coupon_code := NULLIF(upper(btrim(p_coupon_code)), '');
  END IF;

  -- Lock products in the same stable order place_order uses.
  FOR v_pid IN
    SELECT DISTINCT pid
    FROM unnest(
      v_old_product_ids
      || v_new_ids
      || CASE
           WHEN p_free_item_product_id IS NULL THEN '{}'::uuid[]
           ELSE ARRAY[p_free_item_product_id]
         END
    ) AS pid
    ORDER BY pid
  LOOP
    PERFORM 1 FROM public.products WHERE id = v_pid FOR UPDATE;
  END LOOP;

  -- Lock old and new coupon rows in deterministic order.
  FOR v_coupon_key IN
    SELECT DISTINCT c
    FROM (
      SELECT v_old_coupon_code AS c
      UNION
      SELECT v_coupon_code AS c
    ) AS keys
    WHERE c IS NOT NULL
    ORDER BY c
  LOOP
    PERFORM 1 FROM public.coupons WHERE code = v_coupon_key FOR UPDATE;
  END LOOP;

  -- Release this order's own use before re-quoting so a retained single-use
  -- coupon is not rejected as exhausted against itself. Restored below if the
  -- coupon is retained, left released if removed/replaced, and restored in the
  -- error path if the edit fails.
  IF v_old_coupon_id IS NOT NULL THEN
    UPDATE public.coupons
    SET times_used = times_used - 1,
        updated_at = now()
    WHERE id = v_old_coupon_id AND times_used > 0;
    IF FOUND THEN
      v_old_coupon_decremented := true;
    END IF;
  END IF;

  IF v_coupon_code IS NOT NULL THEN
    SELECT * INTO v_desired_coupon FROM public.coupons WHERE code = v_coupon_code;
    IF NOT FOUND THEN
      v_desired_coupon := NULL;
    ELSIF v_desired_coupon.owner_user_id IS NOT NULL
          AND v_desired_coupon.owner_user_id <> v_order.customer_id THEN
      -- A personal coupon only ever belongs to this order's own customer.
      v_warning := 'This coupon is not available for this order and was removed.';
      v_coupon_code := NULL;
      v_desired_coupon := NULL;
    END IF;
  END IF;

  IF v_coupon_code IS NULL THEN
    v_free_item_id := NULL;
  ELSE
    v_free_item_id := COALESCE(p_free_item_product_id, v_old_free_id);
  END IF;

  -- Temporarily return this order's active quantities to stock so quote_cart
  -- validates the replacement basket against the shelf stock place_order sees:
  -- a customer increasing 1 kg to 2 kg should only need 1 kg more, not 2 kg.
  FOR v_pid IN SELECT unnest(v_old_product_ids) ORDER BY 1
  LOOP
    v_old_q := COALESCE((v_old_qty->>v_pid::text)::bigint, 0);
    IF v_old_q > 0 THEN
      UPDATE public.products
      SET stock_qty = stock_qty + v_old_q,
          updated_at = now()
      WHERE id = v_pid;
    END IF;
  END LOOP;

  -- Validate new items (same rules as place_order).
  FOR v_item IN SELECT value FROM jsonb_array_elements(v_clean_items)
  LOOP
    v_pid := (v_item->>'product_id')::uuid;
    v_qty := (v_item->>'qty_base')::bigint;

    SELECT * INTO v_product FROM public.products WHERE id = v_pid;
    IF NOT FOUND THEN
      v_error := jsonb_build_object('error', 'PRODUCT_UNAVAILABLE', 'message', 'Product not found');
      EXIT;
    END IF;

    IF NOT v_product.active OR NOT v_product.available THEN
      v_error := jsonb_build_object('error', 'PRODUCT_UNAVAILABLE',
        'message', v_product.name || ' is not available');
      EXIT;
    END IF;

    IF v_product.quantity_type = 'PACKED'::public.quantity_type THEN
      IF v_qty < v_product.min_qty OR v_qty > COALESCE(v_product.max_qty, v_qty) THEN
        v_error := jsonb_build_object('error', 'QTY_INVALID',
          'message', 'Invalid quantity for ' || v_product.name);
        EXIT;
      END IF;
    ELSE
      IF (v_product.step_qty > 0 AND v_qty % v_product.step_qty <> 0)
         OR v_qty < v_product.min_qty
         OR v_qty > COALESCE(v_product.max_qty, v_qty) THEN
        v_error := jsonb_build_object('error', 'QTY_INVALID',
          'message', 'Invalid weight for ' || v_product.name);
        EXIT;
      END IF;
    END IF;

    IF v_product.stock_qty < v_qty THEN
      v_error := jsonb_build_object('error', 'INSUFFICIENT_STOCK',
        'message', v_product.name || ' has only ' || v_product.stock_qty || ' available');
      EXIT;
    END IF;
  END LOOP;

  IF v_error IS NULL THEN
    v_pin := NULLIF(v_order.address_snapshot->>'postal_code', '');
    v_lat := NULL;
    v_lng := NULL;
    IF (v_order.address_snapshot->>'lat') ~ '^-?[0-9]+([.][0-9]+)?$'
       AND (v_order.address_snapshot->>'lng') ~ '^-?[0-9]+([.][0-9]+)?$' THEN
      v_lat := (v_order.address_snapshot->>'lat')::double precision;
      v_lng := (v_order.address_snapshot->>'lng')::double precision;
      IF v_lat IS NULL OR v_lat < -90 OR v_lat > 90 THEN v_lat := NULL; END IF;
      IF v_lng IS NULL OR v_lng < -180 OR v_lng > 180 THEN v_lng := NULL; END IF;
      IF v_lat = 0 AND v_lng = 0 THEN
        v_lat := NULL;
        v_lng := NULL;
      END IF;
    END IF;

    v_quote := public.quote_cart(
      v_clean_items,
      v_coupon_code,
      v_pin,
      CASE WHEN v_coupon_code IS NULL THEN NULL ELSE v_free_item_id END,
      v_lat,
      v_lng
    );

    -- A coupon that no longer fits the edited basket is dropped with a warning.
    IF v_coupon_code IS NOT NULL
       AND COALESCE((v_quote->>'coupon_applied')::boolean, false) IS NOT TRUE THEN
      v_warning := COALESCE(NULLIF(v_quote->>'coupon_error', ''),
        'Coupon could not be applied and was removed.');
      v_coupon_code := NULL;
      v_desired_coupon := NULL;
      v_free_item_id := NULL;
      v_quote := public.quote_cart(v_clean_items, NULL, v_pin, NULL, v_lat, v_lng);
    END IF;

    IF v_coupon_code IS NOT NULL THEN
      SELECT * INTO v_new_coupon FROM public.coupons WHERE code = v_coupon_code;
      IF v_new_coupon.discount_type = 'free_item'
         AND (
           COALESCE((v_quote->>'free_item_selection_required')::boolean, false)
           OR NULLIF(v_quote->>'free_item_selected_id', '') IS NULL
         ) THEN
        v_warning := COALESCE(NULLIF(v_quote->>'free_item_error', ''),
          'The free item for this coupon is unavailable, so the coupon was removed.');
        v_coupon_code := NULL;
        v_new_coupon := NULL;
        v_free_item_id := NULL;
        v_quote := public.quote_cart(v_clean_items, NULL, v_pin, NULL, v_lat, v_lng);
      END IF;
    END IF;

    IF EXISTS (
      SELECT 1 FROM jsonb_array_elements(COALESCE(v_quote->'lines', '[]'::jsonb)) l
      WHERE COALESCE((l->>'available')::boolean, false) IS NOT TRUE
    ) THEN
      v_error := jsonb_build_object('error', 'PRODUCT_UNAVAILABLE',
        'message', 'One or more items are unavailable');
    END IF;
  END IF;

  IF v_error IS NULL AND v_coupon_code IS NOT NULL THEN
    v_new_coupon_id := v_new_coupon.id;
    v_new_coupon_code := COALESCE(upper(v_quote->>'coupon_code'), v_coupon_code);
  END IF;

  IF v_error IS NULL AND v_new_coupon_id IS NOT NULL THEN
    IF v_new_coupon.discount_type = 'free_item'
       AND NULLIF(v_quote->>'free_item_selected_id', '') IS NOT NULL THEN
      v_new_free_id := (v_quote->>'free_item_selected_id')::uuid;
      v_free_qty_new := v_new_coupon.free_item_qty;
    END IF;
  END IF;

  IF v_error IS NULL
     AND v_settings.max_order_paise IS NOT NULL AND v_settings.max_order_paise > 0
     AND (v_quote->>'grand_total_paise')::bigint > v_settings.max_order_paise THEN
    v_error := jsonb_build_object('error', 'VALIDATION_FAILED',
      'message', 'Order exceeds maximum allowed value');
  END IF;

  IF v_error IS NOT NULL THEN
    -- A RETURN does not roll back writes made earlier in the function, so undo
    -- the temporary stock restoration before answering with the error.
    FOR v_pid IN SELECT unnest(v_old_product_ids) ORDER BY 1
    LOOP
      v_old_q := COALESCE((v_old_qty->>v_pid::text)::bigint, 0);
      IF v_old_q > 0 THEN
        UPDATE public.products
        SET stock_qty = stock_qty - v_old_q,
            updated_at = now()
        WHERE id = v_pid;
      END IF;
    END LOOP;
    IF v_old_coupon_decremented THEN
      UPDATE public.coupons
      SET times_used = times_used + 1,
          updated_at = now()
      WHERE id = v_old_coupon_id;
    END IF;
    RETURN v_error;
  END IF;

  -- Reconcile order items: reuse matched active rows, mark dropped rows removed,
  -- and insert rows for newly added products.
  FOR v_item IN SELECT value FROM jsonb_array_elements(v_old_items)
  LOOP
    IF COALESCE((v_item->>'is_free_item')::boolean, false) THEN
      IF v_new_free_id IS NOT NULL
         AND NOT v_handled_free
         AND NULLIF(v_item->>'product_id', '') IS NOT NULL
         AND (v_item->>'product_id')::uuid = v_new_free_id THEN
        SELECT * INTO v_free_product FROM public.products WHERE id = v_new_free_id;
        UPDATE public.order_items
        SET product_id = v_free_product.id,
            sku_snapshot = v_free_product.sku,
            name_snapshot = v_free_product.name,
            quantity_type_snapshot = v_free_product.quantity_type,
            unit_label_snapshot = v_free_product.unit_label,
            price_basis_qty_snapshot = v_free_product.price_basis_qty,
            qty_base = v_free_qty_new,
            unit_price_paise = 0,
            line_total_paise = 0,
            is_free_item = true,
            removed_at = NULL,
            removed_reason = NULL
        WHERE id = (v_item->>'id')::uuid;
        v_handled_free := true;
      ELSE
        UPDATE public.order_items
        SET removed_at = now(), removed_reason = v_reason
        WHERE id = (v_item->>'id')::uuid;
      END IF;
    ELSE
      IF NULLIF(v_item->>'product_id', '') IS NOT NULL
         AND (v_item->>'product_id')::uuid = ANY (v_new_ids)
         AND NOT (v_item->>'product_id')::uuid = ANY (v_handled_regular) THEN
        v_pid := (v_item->>'product_id')::uuid;
        SELECT * INTO v_product FROM public.products WHERE id = v_pid;
        SELECT value INTO v_line
        FROM jsonb_array_elements(v_quote->'lines')
        WHERE (value->>'product_id') = v_pid::text
          AND COALESCE((value->>'is_free_item')::boolean, false) IS FALSE
        LIMIT 1;
        UPDATE public.order_items
        SET product_id = v_product.id,
            sku_snapshot = v_product.sku,
            name_snapshot = v_product.name,
            quantity_type_snapshot = v_product.quantity_type,
            unit_label_snapshot = v_product.unit_label,
            price_basis_qty_snapshot = v_product.price_basis_qty,
            qty_base = (v_line->>'qty_base')::bigint,
            unit_price_paise = (v_line->>'unit_price_paise')::bigint,
            line_total_paise = (v_line->>'line_total_paise')::bigint,
            is_free_item = false,
            removed_at = NULL,
            removed_reason = NULL
        WHERE id = (v_item->>'id')::uuid;
        v_handled_regular := array_append(v_handled_regular, v_pid);
      ELSE
        UPDATE public.order_items
        SET removed_at = now(), removed_reason = v_reason
        WHERE id = (v_item->>'id')::uuid;
      END IF;
    END IF;
  END LOOP;

  FOR v_item IN SELECT value FROM jsonb_array_elements(v_clean_items)
  LOOP
    v_pid := (v_item->>'product_id')::uuid;
    SELECT * INTO v_product FROM public.products WHERE id = v_pid;
    SELECT value INTO v_line
    FROM jsonb_array_elements(v_quote->'lines')
    WHERE (value->>'product_id') = v_pid::text
      AND COALESCE((value->>'is_free_item')::boolean, false) IS FALSE
    LIMIT 1;

    IF NOT v_pid = ANY (v_handled_regular) THEN
      INSERT INTO public.order_items (
        order_id, product_id, sku_snapshot, name_snapshot, quantity_type_snapshot,
        unit_label_snapshot, price_basis_qty_snapshot, qty_base, unit_price_paise,
        line_total_paise, is_free_item
      ) VALUES (
        p_order_id, v_product.id, v_product.sku, v_product.name,
        v_product.quantity_type, v_product.unit_label, v_product.price_basis_qty,
        (v_line->>'qty_base')::bigint,
        (v_line->>'unit_price_paise')::bigint,
        (v_line->>'line_total_paise')::bigint,
        false
      );
    END IF;

    v_qty := (v_line->>'qty_base')::bigint;
    v_new_qty := jsonb_set(
      v_new_qty,
      ARRAY[v_pid::text],
      to_jsonb(COALESCE((v_new_qty->>v_pid::text)::bigint, 0) + v_qty),
      true
    );
  END LOOP;

  IF v_new_free_id IS NOT NULL THEN
    IF NOT v_handled_free THEN
      SELECT * INTO v_free_product FROM public.products WHERE id = v_new_free_id;
      INSERT INTO public.order_items (
        order_id, product_id, sku_snapshot, name_snapshot, quantity_type_snapshot,
        unit_label_snapshot, price_basis_qty_snapshot, qty_base, unit_price_paise,
        line_total_paise, is_free_item
      ) VALUES (
        p_order_id, v_free_product.id, v_free_product.sku, v_free_product.name,
        v_free_product.quantity_type, v_free_product.unit_label,
        v_free_product.price_basis_qty, v_free_qty_new, 0, 0, true
      );
    END IF;
    v_new_qty := jsonb_set(
      v_new_qty,
      ARRAY[v_new_free_id::text],
      to_jsonb(COALESCE((v_new_qty->>v_new_free_id::text)::bigint, 0) + v_free_qty_new),
      true
    );
  END IF;

  -- Apply the net stock change and record it with the same movement reasons
  -- restore_order_stock() sums (order_placed negative, item_removed positive).
  FOR v_pid IN
    SELECT DISTINCT pid
    FROM unnest(
      v_old_product_ids
      || v_new_ids
      || CASE
           WHEN v_new_free_id IS NULL THEN '{}'::uuid[]
           ELSE ARRAY[v_new_free_id]
         END
    ) AS pid
    ORDER BY pid
  LOOP
    v_old_q := COALESCE((v_old_qty->>v_pid::text)::bigint, 0);
    v_new_q := COALESCE((v_new_qty->>v_pid::text)::bigint, 0);
    v_delta := v_old_q - v_new_q;

    IF v_new_q > 0 THEN
      UPDATE public.products
      SET stock_qty = stock_qty - v_new_q,
          updated_at = now()
      WHERE id = v_pid;
    END IF;

    IF v_delta <> 0 THEN
      INSERT INTO public.inventory_movements (
        product_id, delta_qty, reason, reference_type, reference_id, actor_id, note
      ) VALUES (
        v_pid,
        v_delta,
        CASE WHEN v_delta > 0
             THEN 'item_removed'::public.inventory_reason
             ELSE 'order_placed'::public.inventory_reason END,
        'order',
        p_order_id,
        v_uid,
        'Order modified: ' || v_reason
      );
    END IF;
  END LOOP;

  -- If this order still uses the same coupon, restore the use released before
  -- re-quoting. Otherwise that release stands and a newly applied coupon gains
  -- its single use.
  IF v_old_coupon_decremented
     AND v_new_coupon_id IS NOT DISTINCT FROM v_old_coupon_id THEN
    UPDATE public.coupons
    SET times_used = times_used + 1,
        updated_at = now()
    WHERE id = v_old_coupon_id;
  END IF;
  IF v_new_coupon_id IS NOT NULL
     AND v_new_coupon_id IS DISTINCT FROM v_old_coupon_id THEN
    UPDATE public.coupons
    SET times_used = times_used + 1,
        updated_at = now()
    WHERE id = v_new_coupon_id;
  END IF;

  v_fee_breakdown := jsonb_build_object(
    'delivery_charge_threshold_paise', v_settings.delivery_charge_threshold_paise,
    'delivery_fee_paise', v_settings.delivery_fee_paise,
    'free_delivery_threshold_paise', v_settings.free_delivery_threshold_paise,
    'mid_tier_fee_paise', v_settings.mid_tier_fee_paise,
    'eligible_subtotal_paise', v_quote->>'item_subtotal_paise',
    'delivery_fee_applied_paise', v_quote->>'delivery_fee_paise',
    'discount_applied_paise', v_quote->>'discount_paise',
    'coupon_code', v_new_coupon_code,
    'free_item_product_id', v_quote->>'free_item_selected_id',
    'rule_note', v_quote->>'fee_rule_note'
  );

  -- Preserve the zone provenance recorded when the order was placed.
  IF v_order.fee_breakdown IS NOT NULL THEN
    IF v_order.fee_breakdown ? 'zone_id' THEN
      v_fee_breakdown := v_fee_breakdown || jsonb_build_object('zone_id', v_order.fee_breakdown->'zone_id');
    END IF;
    IF v_order.fee_breakdown ? 'zone_label' THEN
      v_fee_breakdown := v_fee_breakdown || jsonb_build_object('zone_label', v_order.fee_breakdown->'zone_label');
    END IF;
    IF v_order.fee_breakdown ? 'zone_priority' THEN
      v_fee_breakdown := v_fee_breakdown || jsonb_build_object('zone_priority', v_order.fee_breakdown->'zone_priority');
    END IF;
  END IF;

  UPDATE public.orders
  SET item_subtotal_paise = (v_quote->>'item_subtotal_paise')::bigint,
      discount_paise = (v_quote->>'discount_paise')::bigint,
      delivery_fee_paise = (v_quote->>'delivery_fee_paise')::bigint,
      tax_paise = (v_quote->>'tax_paise')::bigint,
      grand_total_paise = (v_quote->>'grand_total_paise')::bigint,
      fee_breakdown = v_fee_breakdown,
      coupon_id = v_new_coupon_id,
      coupon_code = v_new_coupon_code
  WHERE id = p_order_id;

  SELECT COALESCE(jsonb_agg(to_jsonb(oi) ORDER BY oi.id), '[]'::jsonb)
  INTO v_new_items_snapshot
  FROM public.order_items oi
  WHERE oi.order_id = p_order_id AND oi.removed_at IS NULL;

  INSERT INTO public.audit_logs (
    actor_id, action, entity_type, entity_id, before, after, request_id
  ) VALUES (
    v_uid,
    'MODIFY_ORDER_ITEMS',
    'orders',
    p_order_id::text,
    jsonb_build_object(
      'items', v_old_items,
      'item_subtotal_paise', v_order.item_subtotal_paise,
      'discount_paise', v_order.discount_paise,
      'delivery_fee_paise', v_order.delivery_fee_paise,
      'tax_paise', v_order.tax_paise,
      'grand_total_paise', v_order.grand_total_paise,
      'coupon_code', v_old_coupon_code,
      'fee_breakdown', v_order.fee_breakdown
    ),
    jsonb_build_object(
      'items', v_new_items_snapshot,
      'item_subtotal_paise', (v_quote->>'item_subtotal_paise')::bigint,
      'discount_paise', (v_quote->>'discount_paise')::bigint,
      'delivery_fee_paise', (v_quote->>'delivery_fee_paise')::bigint,
      'tax_paise', (v_quote->>'tax_paise')::bigint,
      'grand_total_paise', (v_quote->>'grand_total_paise')::bigint,
      'coupon_code', v_new_coupon_code,
      'fee_breakdown', v_fee_breakdown,
      'reason', v_reason,
      'warning', v_warning,
      'actor_role', v_profile.role::text
    ),
    current_setting('request.id', true)
  );

  RETURN jsonb_build_object(
    'success', true,
    'order_id', p_order_id,
    'item_subtotal_paise', (v_quote->>'item_subtotal_paise')::bigint,
    'discount_paise', (v_quote->>'discount_paise')::bigint,
    'delivery_fee_paise', (v_quote->>'delivery_fee_paise')::bigint,
    'tax_paise', (v_quote->>'tax_paise')::bigint,
    'grand_total_paise', (v_quote->>'grand_total_paise')::bigint,
    'coupon_code', v_new_coupon_code,
    'coupon_applied', v_new_coupon_code IS NOT NULL,
    'free_item_product_id', v_new_free_id,
    'warning', v_warning,
    'payment_status', v_order.payment_status::text,
    'breakdown', v_quote
  );
END;
$function$;

REVOKE ALL ON FUNCTION public.modify_order_items(uuid, jsonb, text, uuid, text) FROM PUBLIC, anon;
GRANT EXECUTE ON FUNCTION public.modify_order_items(uuid, jsonb, text, uuid, text) TO authenticated;

NOTIFY pgrst, 'reload schema';

COMMIT;
