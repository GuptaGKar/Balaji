-- Attack test of 2026-12-23: a repeated line passed the per-order limit, texts had no length limit, and
-- one customer could hold stock with any number of open orders. The two order rules are settings, off
-- until a manager turns them on (save_order_rules).
BEGIN;

ALTER TABLE public.store_settings
  ADD COLUMN max_open_orders integer CHECK (max_open_orders BETWEEN 1 AND 100),
  ADD COLUMN require_verified_phone boolean NOT NULL DEFAULT false;

-- Longer than anything the apps can send. These hold for every way in.
ALTER TABLE public.orders
  ADD CONSTRAINT orders_customer_note_length CHECK (length(customer_note) <= 1000),
  ADD CONSTRAINT orders_address_length CHECK (length(address_snapshot::text) <= 4000);
ALTER TABLE public.product_requests
  ADD CONSTRAINT product_requests_text_length
    CHECK (length(note) <= 1000 AND length(quantity_text) <= 200 AND length(photo_path) <= 500);
ALTER TABLE public.order_reviews
  ADD CONSTRAINT order_reviews_comment_length CHECK (length(comment) <= 1000);
ALTER TABLE public.order_status_events
  ADD CONSTRAINT order_status_events_reason_length CHECK (length(reason) <= 2000);
ALTER TABLE public.profiles
  ADD CONSTRAINT profiles_display_name_length CHECK (length(display_name) <= 200);

CREATE OR REPLACE FUNCTION public.place_order(p_payload jsonb, p_idempotency_key text DEFAULT NULL::text)
 RETURNS jsonb
 LANGUAGE plpgsql
 SECURITY DEFINER
 SET search_path TO ''
AS $function$
DECLARE
  v_user_id uuid := auth.uid();
  v_profile public.profiles%ROWTYPE;
  v_items jsonb := p_payload->'items';
  v_address jsonb := p_payload->'address';
  v_customer_note text := p_payload->>'customer_note';
  v_payment_method public.payment_method := COALESCE(p_payload->>'payment_method', 'cod')::public.payment_method;
  v_quote jsonb;
  v_order_id uuid;
  v_public_order_number text;
  v_address_snapshot jsonb;
  v_fee_breakdown jsonb;
  v_lat double precision;
  v_lng double precision;
  v_zone public.service_areas%ROWTYPE;
  v_item jsonb;
  v_product public.products%ROWTYPE;
  v_qty_base bigint;
  v_qty_text text;
  v_order_status public.order_status := 'pending_review';
  v_payment_status public.payment_status := 'unpaid';
  v_settings public.store_settings%ROWTYPE;
  v_request_hash text := md5(p_payload::text);
  v_existing_hash text;
  v_cached_response jsonb;
  v_coupon_code text;
  v_coupon_id uuid := NULL;
  v_coupon public.coupons%ROWTYPE;
  v_open_orders integer;

  -- Free-item gift
  v_free_item_id uuid := NULL;
  v_free_product public.products%ROWTYPE;
  v_free_qty bigint := 0;
BEGIN
  -- 1. Authentication and role
  IF v_user_id IS NULL THEN
    RETURN jsonb_build_object('error', 'UNAUTHENTICATED', 'message', 'Login required');
  END IF;

  SELECT * INTO v_profile FROM public.profiles WHERE id = v_user_id;
  IF NOT FOUND OR v_profile.role <> 'customer' OR NOT v_profile.is_active THEN
    RETURN jsonb_build_object('error', 'FORBIDDEN', 'message', 'Customer access required');
  END IF;

  IF p_payload IS NULL THEN
    RETURN jsonb_build_object('error', 'EMPTY_CART', 'message', 'Cart has no items');
  END IF;

  -- 2. Idempotency: one row per (user, scope, key) with the payload hash
  IF p_idempotency_key IS NOT NULL AND btrim(p_idempotency_key) <> '' THEN
    BEGIN
      INSERT INTO public.idempotency_keys (user_id, scope, key, request_hash)
      VALUES (v_user_id, 'place_order', p_idempotency_key, v_request_hash);
    EXCEPTION WHEN unique_violation THEN
      SELECT request_hash, response INTO v_existing_hash, v_cached_response
      FROM public.idempotency_keys
      WHERE user_id = v_user_id AND scope = 'place_order' AND key = p_idempotency_key;

      IF v_existing_hash IS DISTINCT FROM v_request_hash THEN
        RETURN jsonb_build_object('error', 'IDEMPOTENCY_MISMATCH',
          'message', 'Idempotency key reused with different payload');
      END IF;

      IF v_cached_response IS NOT NULL THEN
        RETURN v_cached_response;
      END IF;

      -- The earlier attempt with this key returned a validation error, so no response
      -- was stored. Clear the stale row instead of answering the retry with NULL.
      DELETE FROM public.idempotency_keys
      WHERE user_id = v_user_id AND scope = 'place_order' AND key = p_idempotency_key;
      INSERT INTO public.idempotency_keys (user_id, scope, key, request_hash)
      VALUES (v_user_id, 'place_order', p_idempotency_key, v_request_hash);
    END;
  END IF;

  -- 3. Store state
  SELECT * INTO v_settings FROM public.store_settings;
  IF NOT v_settings.store_open THEN
    RETURN jsonb_build_object('error', 'STORE_CLOSED', 'message', 'Store is currently closed');
  END IF;

  -- Owner's order rules (Settings on the dashboard). Both are off until a manager turns them on.
  IF v_settings.require_verified_phone AND NOT EXISTS (
    SELECT 1 FROM auth.users u WHERE u.id = v_user_id AND u.phone_confirmed_at IS NOT NULL
  ) THEN
    RETURN jsonb_build_object('error', 'PHONE_NOT_VERIFIED',
      'message', 'Sign in with your mobile number to place an order.');
  END IF;

  IF v_settings.max_open_orders IS NOT NULL THEN
    -- One order at a time per customer, so two sent together cannot both pass the count.
    PERFORM 1 FROM public.profiles WHERE id = v_user_id FOR UPDATE;
    SELECT count(*) INTO v_open_orders FROM public.orders
    WHERE customer_id = v_user_id
      AND status NOT IN ('delivered', 'cancelled', 'rejected', 'delivery_failed');
    IF v_open_orders >= v_settings.max_open_orders THEN
      RETURN jsonb_build_object('error', 'TOO_MANY_OPEN_ORDERS',
        'message', 'You already have ' || v_open_orders || ' open order'
          || CASE WHEN v_open_orders = 1 THEN '' ELSE 's' END
          || '. You can order again when one is delivered or cancelled, or call the store.');
    END IF;
  END IF;

  IF length(v_customer_note) > 1000 THEN
    RETURN jsonb_build_object('error', 'VALIDATION_FAILED', 'message', 'Keep the note under 1,000 letters.');
  END IF;
  IF length(v_address::text) > 4000 THEN
    RETURN jsonb_build_object('error', 'VALIDATION_FAILED', 'message', 'The delivery address is too long.');
  END IF;

  -- 4. Address and delivery zone. Owner decision 2026-12-01: the drawn zone polygons
  -- are the only deliverability gate. PIN codes no longer decide anything here, and a
  -- store with no active zone delivers nowhere (fail closed) - check_delivery_
  -- availability and validate_delivery_slot answer the same way, so the banner, the
  -- slot check and the placed order can never disagree.
  IF v_address IS NULL OR v_address->>'postal_code' IS NULL THEN
    RETURN jsonb_build_object('error', 'VALIDATION_FAILED', 'message', 'Delivery address required');
  END IF;

  -- Coordinates are required, not advisory: parse them defensively here, where the gate
  -- needs them. A non-numeric, out-of-range or exactly-(0,0) value is treated as "no
  -- location supplied" rather than allowed to cast-fail the RPC or resolve a zone on
  -- the coast of Somalia.
  IF (v_address->>'lat') ~ '^-?[0-9]+([.][0-9]+)?$'
     AND (v_address->>'lng') ~ '^-?[0-9]+([.][0-9]+)?$' THEN
    v_lat := (v_address->>'lat')::double precision;
    v_lng := (v_address->>'lng')::double precision;
    IF v_lat IS NULL OR v_lat < -90 OR v_lat > 90 THEN v_lat := NULL; END IF;
    IF v_lng IS NULL OR v_lng < -180 OR v_lng > 180 THEN v_lng := NULL; END IF;
    IF v_lat = 0 AND v_lng = 0 THEN
      v_lat := NULL;
      v_lng := NULL;
    END IF;
  END IF;

  IF v_lat IS NULL OR v_lng IS NULL THEN
    RETURN jsonb_build_object('error', 'OUT_OF_AREA',
      'message', 'Set your delivery location on the map to continue.');
  END IF;

  -- One covering active zone, or the order does not happen. resolve_delivery_zone
  -- already filters on active/boundary/valid coordinates and picks the lowest-priority
  -- zone on overlap, so the gate and the fee provenance recorded further down can
  -- never name two different areas.
  SELECT * INTO v_zone FROM public.resolve_delivery_zone(v_lat, v_lng);
  IF v_zone.id IS NULL THEN
    RETURN jsonb_build_object('error', 'OUT_OF_AREA',
      'message', 'We do not deliver to this location yet.');
  END IF;

  IF v_items IS NULL OR jsonb_array_length(v_items) = 0 THEN
    RETURN jsonb_build_object('error', 'EMPTY_CART', 'message', 'Cart has no items');
  END IF;

  -- 5. Lock products in a stable order, then validate availability, quantity and stock
  -- Each line is checked against the per-order limit, so a product may appear only once
  -- (modify_order_items has the same rule).
  IF (SELECT count(*) <> count(DISTINCT lower(value->>'product_id')) FROM jsonb_array_elements(v_items)) THEN
    RETURN jsonb_build_object('error', 'DUPLICATE_ITEM', 'message', 'Each product can appear only once');
  END IF;

  FOR v_item IN SELECT value FROM jsonb_array_elements(v_items) ORDER BY (value->>'product_id')::uuid
  LOOP
    SELECT * INTO v_product
    FROM public.products
    WHERE id = (v_item->>'product_id')::uuid
    FOR UPDATE;

    IF NOT FOUND THEN
      RETURN jsonb_build_object('error', 'PRODUCT_UNAVAILABLE', 'message', 'Product not found');
    END IF;

    IF NOT v_product.active OR NOT v_product.available THEN
      RETURN jsonb_build_object('error', 'PRODUCT_UNAVAILABLE', 'message', v_product.name || ' is not available');
    END IF;

    v_qty_text := v_item->>'qty_base';
    -- Quantities are integer base units (grams or packs); reject anything else before
    -- the cast so the caller gets QTY_INVALID instead of a cast error.
    IF v_qty_text IS NULL OR v_qty_text !~ '^\d+$' THEN
      RETURN jsonb_build_object('error', 'QTY_INVALID', 'message', 'Quantity must be a positive whole number');
    END IF;

    v_qty_base := v_qty_text::bigint;
    IF v_qty_base <= 0 THEN
      RETURN jsonb_build_object('error', 'QTY_INVALID', 'message', 'Quantity must be a positive whole number');
    END IF;

    IF v_product.quantity_type = 'PACKED' THEN
      IF v_qty_base < v_product.min_qty OR v_qty_base > COALESCE(v_product.max_qty, v_qty_base) THEN
        RETURN jsonb_build_object('error', 'QTY_INVALID', 'message', 'Invalid quantity for ' || v_product.name);
      END IF;
    ELSE
      IF (v_product.step_qty > 0 AND v_qty_base % v_product.step_qty <> 0)
         OR v_qty_base < v_product.min_qty
         OR v_qty_base > COALESCE(v_product.max_qty, v_qty_base) THEN
        RETURN jsonb_build_object('error', 'QTY_INVALID', 'message', 'Invalid weight for ' || v_product.name);
      END IF;
    END IF;

    IF v_product.stock_qty < v_qty_base THEN
      RETURN jsonb_build_object('error', 'INSUFFICIENT_STOCK', 'message', v_product.name || ' has only ' || v_product.stock_qty || ' available');
    END IF;
  END LOOP;

  -- 6. Server-side pricing with the optional coupon and coupon gift selection.
  -- The address coordinates were already parsed and range-checked at step 4.
  v_coupon_code := NULLIF(btrim(p_payload->>'coupon_code'), '');
  v_free_item_id := NULLIF(btrim(COALESCE(p_payload->>'free_item_product_id', '')), '')::uuid;

  v_quote := public.quote_cart(
    v_items, v_coupon_code, v_address->>'postal_code', v_free_item_id, v_lat, v_lng
  );

  IF v_coupon_code IS NOT NULL AND (v_quote->>'coupon_applied')::boolean IS NOT TRUE THEN
    RETURN jsonb_build_object(
      'error', 'INVALID_COUPON',
      'message', COALESCE(v_quote->>'coupon_error', 'Coupon could not be applied.')
    );
  END IF;

  IF (v_quote->>'coupon_applied')::boolean IS TRUE THEN
    -- Lock the coupon row so two concurrent checkouts cannot spend a single-use
    -- personal coupon twice, and re-check ownership/validity under that lock.
    SELECT * INTO v_coupon FROM public.coupons WHERE code = upper(btrim(v_coupon_code)) FOR UPDATE;
    IF NOT FOUND THEN
      RETURN jsonb_build_object('error', 'INVALID_COUPON', 'message', 'Coupon code not found.');
    END IF;
    IF v_coupon.owner_user_id IS NOT NULL AND v_coupon.owner_user_id <> v_user_id THEN
      RETURN jsonb_build_object('error', 'INVALID_COUPON', 'message', 'This coupon is not available for your account.');
    END IF;
    IF NOT v_coupon.active
       OR v_coupon.starts_at > now()
       OR (v_coupon.expires_at IS NOT NULL AND v_coupon.expires_at <= now())
       OR (v_coupon.usage_limit IS NOT NULL AND v_coupon.times_used >= v_coupon.usage_limit) THEN
      RETURN jsonb_build_object('error', 'INVALID_COUPON', 'message', 'This coupon is no longer available.');
    END IF;
    v_coupon_id := v_coupon.id;

    IF v_coupon.discount_type = 'free_item' THEN
      IF v_free_item_id IS NULL THEN
        RETURN jsonb_build_object('error', 'FREE_ITEM_REQUIRED',
          'message', 'Choose your free item before placing the order.');
      END IF;
      IF (v_quote->>'free_item_error') IS NOT NULL THEN
        RETURN jsonb_build_object('error', 'FREE_ITEM_UNAVAILABLE',
          'message', v_quote->>'free_item_error');
      END IF;

      -- Lock the gift's stock with the rest of the order and re-check it.
      SELECT * INTO v_free_product FROM public.products WHERE id = v_free_item_id FOR UPDATE;
      IF NOT FOUND OR NOT v_free_product.active OR NOT v_free_product.available
         OR v_free_product.stock_qty < v_coupon.free_item_qty THEN
        RETURN jsonb_build_object('error', 'FREE_ITEM_UNAVAILABLE',
          'message', 'This coupon''s free item is currently unavailable.');
      END IF;
      v_free_qty := v_coupon.free_item_qty;
    END IF;
  END IF;

  -- 7. Maximum order value
  IF v_settings.max_order_paise IS NOT NULL AND v_settings.max_order_paise > 0
     AND (v_quote->>'grand_total_paise')::bigint > v_settings.max_order_paise THEN
    RETURN jsonb_build_object('error', 'VALIDATION_FAILED', 'message', 'Order exceeds maximum allowed value');
  END IF;

  -- 8. Payment method
  IF v_payment_method = 'online' AND NOT v_settings.online_payment_enabled THEN
    RETURN jsonb_build_object('error', 'ONLINE_PAYMENT_DISABLED', 'message', 'Online payments not enabled');
  END IF;
  IF v_payment_method = 'online' THEN
    v_payment_status := 'pending';
  END IF;

  -- 9. Order header
  v_public_order_number := 'BPS-' || to_char(now(), 'YYMMDD') || '-' || lpad(floor(random() * 10000)::text, 4, '0');
  WHILE EXISTS (SELECT 1 FROM public.orders WHERE public_order_number = v_public_order_number) LOOP
    v_public_order_number := 'BPS-' || to_char(now(), 'YYMMDD') || '-' || lpad(floor(random() * 10000)::text, 4, '0');
  END LOOP;

  v_address_snapshot := jsonb_build_object(
    'recipient_name', v_address->>'recipient_name',
    'phone', v_address->>'phone',
    'address_lines', v_address->>'address_lines',
    'landmark', v_address->>'landmark',
    'area', v_address->>'area',
    'city', v_address->>'city',
    'state', v_address->>'state',
    'postal_code', v_address->>'postal_code',
    'lat', v_lat,
    'lng', v_lng
  );

  v_fee_breakdown := jsonb_build_object(
    'delivery_charge_threshold_paise', v_settings.delivery_charge_threshold_paise,
    'delivery_fee_paise', v_settings.delivery_fee_paise,
    'free_delivery_threshold_paise', v_settings.free_delivery_threshold_paise,
    'mid_tier_fee_paise', v_settings.mid_tier_fee_paise,
    'eligible_subtotal_paise', v_quote->>'item_subtotal_paise',
    'delivery_fee_applied_paise', v_quote->>'delivery_fee_paise',
    'discount_applied_paise', v_quote->>'discount_paise',
    'coupon_code', v_quote->>'coupon_code',
    'free_item_product_id', v_quote->>'free_item_selected_id',
    'rule_note', v_quote->>'fee_rule_note'
  );

  -- Which area physically covers this drop point. The gate at step 4 already required
  -- one; this re-resolution is recorded as provenance only - it explains the fee, it
  -- does not recompute it.
  SELECT * INTO v_zone FROM public.resolve_delivery_zone(v_lat, v_lng);
  IF v_zone.id IS NOT NULL THEN
    v_fee_breakdown := v_fee_breakdown || jsonb_build_object(
      'zone_id', v_zone.id,
      'zone_label', COALESCE(NULLIF(btrim(v_zone.name), ''), v_zone.value),
      'zone_priority', v_zone.priority
    );
  END IF;

  INSERT INTO public.orders (
    public_order_number, customer_id, address_snapshot, status, payment_method,
    payment_status, item_subtotal_paise, discount_paise, delivery_fee_paise,
    tax_paise, grand_total_paise, fee_breakdown, customer_note, idempotency_key,
    coupon_id, coupon_code
  ) VALUES (
    v_public_order_number, v_user_id, v_address_snapshot, v_order_status, v_payment_method,
    v_payment_status,
    (v_quote->>'item_subtotal_paise')::bigint,
    (v_quote->>'discount_paise')::bigint,
    (v_quote->>'delivery_fee_paise')::bigint,
    (v_quote->>'tax_paise')::bigint,
    (v_quote->>'grand_total_paise')::bigint,
    v_fee_breakdown, v_customer_note,
    NULLIF(btrim(p_idempotency_key), ''),
    v_coupon_id,
    CASE WHEN v_coupon_id IS NOT NULL THEN upper(btrim(v_coupon_code)) ELSE NULL END
  ) RETURNING id INTO v_order_id;

  -- 10. Lines, stock decrement and inventory movements
  FOR v_item IN SELECT value FROM jsonb_array_elements(v_items)
  LOOP
    SELECT * INTO v_product
    FROM public.products
    WHERE id = (v_item->>'product_id')::uuid;

    v_qty_base := (v_item->>'qty_base')::bigint;

    INSERT INTO public.order_items (
      order_id, product_id, sku_snapshot, name_snapshot, quantity_type_snapshot,
      unit_label_snapshot, price_basis_qty_snapshot, qty_base, unit_price_paise, line_total_paise
    ) VALUES (
      v_order_id, v_product.id, v_product.sku, v_product.name, v_product.quantity_type,
      v_product.unit_label, v_product.price_basis_qty, v_qty_base, v_product.price_paise,
      (2 * v_product.price_paise * v_qty_base + v_product.price_basis_qty)
        / (2 * v_product.price_basis_qty)
    );

    UPDATE public.products
    SET stock_qty = stock_qty - v_qty_base,
        updated_at = now()
    WHERE id = v_product.id;

    INSERT INTO public.inventory_movements (
      product_id, delta_qty, reason, reference_type, reference_id, actor_id, note
    ) VALUES (
      v_product.id, -v_qty_base, 'order_placed'::public.inventory_reason,
      'order', v_order_id, v_user_id, 'Order ' || v_public_order_number
    );
  END LOOP;

  -- 10b. The coupon gift: charged 0 paise, but it still leaves the shelf.
  IF v_coupon_id IS NOT NULL AND v_free_item_id IS NOT NULL AND v_free_product.id IS NOT NULL THEN
    INSERT INTO public.order_items (
      order_id, product_id, sku_snapshot, name_snapshot, quantity_type_snapshot,
      unit_label_snapshot, price_basis_qty_snapshot, qty_base, unit_price_paise,
      line_total_paise, is_free_item
    ) VALUES (
      v_order_id, v_free_product.id, v_free_product.sku, v_free_product.name,
      v_free_product.quantity_type, v_free_product.unit_label, v_free_product.price_basis_qty,
      v_free_qty, 0, 0, true
    );

    UPDATE public.products
    SET stock_qty = stock_qty - v_free_qty,
        updated_at = now()
    WHERE id = v_free_product.id;

    INSERT INTO public.inventory_movements (
      product_id, delta_qty, reason, reference_type, reference_id, actor_id, note
    ) VALUES (
      v_free_product.id, -v_free_qty, 'order_placed'::public.inventory_reason,
      'order', v_order_id, v_user_id,
      'Free item via coupon ' || upper(btrim(v_coupon_code)) || ' - Order ' || v_public_order_number
    );
  END IF;

  -- 11. Status event, coupon usage, idempotency response and notification
  INSERT INTO public.order_status_events (order_id, from_status, to_status, actor_id, reason)
  VALUES (v_order_id, NULL, v_order_status, v_user_id, 'Order placed by customer');

  IF v_coupon_id IS NOT NULL THEN
    UPDATE public.coupons
    SET times_used = times_used + 1,
        updated_at = now()
    WHERE id = v_coupon_id;
  END IF;

  IF p_idempotency_key IS NOT NULL AND btrim(p_idempotency_key) <> '' THEN
    UPDATE public.idempotency_keys
    SET response = jsonb_build_object(
      'order_id', v_order_id,
      'public_order_number', v_public_order_number,
      'breakdown', v_quote
    )
    WHERE user_id = v_user_id AND scope = 'place_order' AND key = p_idempotency_key;
  END IF;

  INSERT INTO public.notification_outbox (order_id, channel, template, status)
  VALUES (v_order_id, 'in_app', 'order_placed', 'pending');

  RETURN jsonb_build_object(
    'order_id', v_order_id,
    'public_order_number', v_public_order_number,
    'breakdown', v_quote
  );
END;
$function$;

CREATE FUNCTION public.save_order_rules(p_max_open_orders integer, p_require_verified_phone boolean)
RETURNS jsonb
LANGUAGE plpgsql
SECURITY DEFINER
SET search_path = ''
AS $$
BEGIN
  IF public.current_role() IS DISTINCT FROM 'manager'::public.user_role THEN
    RETURN jsonb_build_object('error', 'FORBIDDEN', 'message', 'Manager required');
  END IF;
  IF p_max_open_orders NOT BETWEEN 1 AND 100 THEN
    RETURN jsonb_build_object('error', 'VALIDATION_FAILED',
      'message', 'Open orders per customer must be from 1 to 100, or empty for no limit');
  END IF;
  UPDATE public.store_settings
  SET max_open_orders = p_max_open_orders,
      require_verified_phone = COALESCE(p_require_verified_phone, false)
  WHERE id = true;
  RETURN jsonb_build_object('success', true, 'max_open_orders', p_max_open_orders,
    'require_verified_phone', COALESCE(p_require_verified_phone, false));
END;
$$;
REVOKE ALL ON FUNCTION public.save_order_rules(integer, boolean) FROM PUBLIC, anon;
GRANT EXECUTE ON FUNCTION public.save_order_rules(integer, boolean) TO authenticated;

COMMIT;

NOTIFY pgrst, 'reload schema';
