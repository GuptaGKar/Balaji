-- Migration: 20261201000001_zone_polygon_gate.sql
-- Owner decision (2026-12-01, logged in docs/DECISIONS.md): the drawn delivery-zone
-- polygons are the ONLY deliverability gate. PIN codes and neighbourhood rows no longer
-- decide who can order - they remain pricing/lookup data only (per-PIN price precedence
-- in compute_delivery_fee_for_pin is untouched). Every deliverable address must carry
-- map coordinates, so checkout requires a pin drop.
--
-- This supersedes:
--   * docs/DECISIONS.md 2026-11-02 "PIN stays the gate; a boundary only sets the price"
--   * the "an empty service_areas list must not reject everybody" fallback in
--     place_order / check_delivery_availability / validate_delivery_slot - zero active
--     zones now means zero deliverable (fail closed), which is what "only the zones the
--     admin set are deliverable" requires
--   * save_my_address accepting newly created addresses without coordinates
--
-- place_order, check_delivery_availability and save_my_address keep their signatures.
-- validate_delivery_slot gains p_lat/p_lng with DEFAULT NULL and its old
-- (timestamptz, text) signature is dropped below in this same file, so PostgREST never
-- sees two candidates (AGENTS.md rule 14).
--
-- The bodies below were copied verbatim from the latest definitions
-- (20261102000010, 20261106000001, 20261022000021) and then edited; no function was
-- retyped from memory (AGENTS.md rule 13).

BEGIN;

-- ─── 1. place_order: gate on drawn zones + mandatory coordinates ──────────────
CREATE OR REPLACE FUNCTION public.place_order(
  p_payload jsonb,
  p_idempotency_key text DEFAULT NULL
)
RETURNS jsonb
LANGUAGE plpgsql
SECURITY DEFINER
SET search_path = ''
AS $$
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
    SELECT * INTO v_coupon FROM public.coupons WHERE code = upper(btrim(v_coupon_code));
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
$$;

-- ─── 2. check_delivery_availability: the preview answers the same way ─────────
CREATE OR REPLACE FUNCTION public.check_delivery_availability(
  p_pin_code text,
  p_lat double precision DEFAULT NULL,
  p_lng double precision DEFAULT NULL,
  p_eligible_subtotal bigint DEFAULT 0
)
RETURNS jsonb
LANGUAGE plpgsql
STABLE
SECURITY DEFINER
SET search_path = ''
AS $$
DECLARE
  v_pin text := lower(btrim(COALESCE(p_pin_code, '')));
  v_area public.service_areas%ROWTYPE;
  v_zone public.service_areas%ROWTYPE;
  v_fee record;
  v_lat double precision := p_lat;
  v_lng double precision := p_lng;
  v_in_area boolean;
BEGIN
  IF v_pin = '' THEN
    RETURN jsonb_build_object(
      'error', 'VALIDATION_FAILED', 'message', 'A PIN code is required to check delivery.'
    );
  END IF;

  -- Same defensive coordinate normalisation as place_order step 4: out-of-range or
  -- exactly-(0,0) means "no location supplied", never a point in the Gulf of Guinea.
  IF v_lat IS NULL OR v_lng IS NULL
     OR v_lat < -90 OR v_lat > 90 OR v_lng < -180 OR v_lng > 180
     OR (v_lat = 0 AND v_lng = 0) THEN
    v_lat := NULL;
    v_lng := NULL;
  END IF;

  -- The per-PIN price row still matters for the fee precedence below, but it no longer
  -- decides deliverability (owner decision 2026-12-01).
  SELECT * INTO v_area
  FROM public.service_areas
  WHERE active = true
    AND kind = 'pincode'
    AND lower(value) = v_pin
  LIMIT 1;

  -- The gate, identical to place_order: no coordinates, or no covering active drawn
  -- zone, means not deliverable. There is no permissive fallback any more, so this
  -- banner can never contradict the cart.
  IF v_lat IS NULL OR v_lng IS NULL THEN
    v_in_area := false;
  ELSE
    SELECT * INTO v_zone FROM public.resolve_delivery_zone(v_lat, v_lng);
    v_in_area := v_zone.id IS NOT NULL;
  END IF;

  -- Identical maths to the order path: same function, same PIN, same coordinates.
  SELECT * INTO v_fee
  FROM public.compute_delivery_fee_for_pin(
    COALESCE(p_eligible_subtotal, 0),
    p_pin_code,
    v_lat,
    v_lng
  );

  RETURN jsonb_build_object(
    'deliverable', v_in_area,
    'pin_code', v_pin,
    'pin_configured', v_area.id IS NOT NULL,
    'zone_id', v_zone.id,
    'zone_label', CASE WHEN v_zone.id IS NOT NULL
                       THEN COALESCE(NULLIF(btrim(v_zone.name), ''), v_zone.value) END,
    'fee_paise', v_fee.fee_paise,
    'rule_note', CASE WHEN v_in_area THEN v_fee.rule_note
                      WHEN v_lat IS NULL OR v_lng IS NULL
                        THEN 'Set your delivery location on the map to continue'
                      ELSE 'Delivery is not available to this location' END,
    'below_charge_threshold', v_fee.below_charge_threshold,
    'amount_to_free_delivery', v_fee.amount_to_free_delivery,
    'gate_is_pin_based', false,
    'message', CASE
      WHEN v_lat IS NULL OR v_lng IS NULL
        THEN 'Set your delivery location on the map to continue.'
      WHEN NOT v_in_area THEN 'We do not deliver to this location yet.'
      WHEN v_zone.id IS NOT NULL THEN 'We deliver here - '
        || COALESCE(NULLIF(btrim(v_zone.name), ''), v_zone.value) || '.'
      ELSE 'We deliver to ' || v_pin || '.'
    END
  );
END;
$$;

COMMENT ON FUNCTION public.check_delivery_availability(text, double precision, double precision, bigint) IS
  'Read-only pre-order preview: is this location inside an active drawn delivery zone, and '
  'what delivery fee would apply at this spot. Mirrors place_order''s gate and fee maths '
  'exactly; PIN codes only price, they no longer gate.';

-- ─── 3. validate_delivery_slot: zone coverage instead of PIN coverage ─────────
CREATE OR REPLACE FUNCTION public.validate_delivery_slot(
  p_slot timestamptz,
  p_pincode text DEFAULT NULL,
  p_lat double precision DEFAULT NULL,
  p_lng double precision DEFAULT NULL
)
RETURNS jsonb
LANGUAGE plpgsql
STABLE
SECURITY INVOKER
SET search_path = public, pg_temp
AS $$
DECLARE
  v_settings public.store_settings%ROWTYPE;
  v_tz       text;
  v_local    timestamp;
  v_rule     record;
BEGIN
  SELECT * INTO v_settings FROM public.store_settings LIMIT 1;
  IF NOT FOUND THEN
    RETURN jsonb_build_object('ok', false, 'reason', 'no store settings');
  END IF;

  IF p_slot IS NULL THEN
    RETURN jsonb_build_object('ok', false, 'reason', 'no delivery slot chosen');
  END IF;

  v_tz := coalesce(nullif(btrim(v_settings.timezone), ''), 'Asia/Kolkata');

  IF NOT public.is_valid_timezone(v_tz) THEN
    RETURN jsonb_build_object('ok', false, 'reason', 'the configured timezone is not a real zone');
  END IF;

  IF NOT v_settings.accept_orders_when_closed THEN
    RETURN jsonb_build_object('ok', false, 'reason', 'closed-store ordering is off for this store');
  END IF;

  -- The store's lead time, not the phone's clock: a device with a wrong time must not be able to
  -- book a window that starts before the order was placed.
  IF p_slot < now() + make_interval(hours => v_settings.scheduling_min_lead_hours) THEN
    RETURN jsonb_build_object(
      'ok', false,
      'reason', 'that slot is less than ' || v_settings.scheduling_min_lead_hours::text
                || ' hours away');
  END IF;

  -- The horizon is counted in store-local DAYS, the same unit the enumeration in
  -- get_next_delivery_window uses. Comparing instants instead would reject the last permitted
  -- day whenever its window starts later in the day than this moment - the server would offer a
  -- window on Home and then refuse it at checkout, which is the worst kind of disagreement.
  IF (p_slot AT TIME ZONE v_tz)::date
       > ((now() AT TIME ZONE v_tz)::date + v_settings.scheduling_max_days_ahead) THEN
    RETURN jsonb_build_object(
      'ok', false,
      'reason', 'that slot is more than ' || v_settings.scheduling_max_days_ahead::text
                || ' days away');
  END IF;

  -- The slot must fall inside a rule the store published for that local weekday. Anything else
  -- is a hand-crafted timestamp from a client, and a client is not allowed to choose when the
  -- store works.
  v_local := p_slot AT TIME ZONE v_tz;
  SELECT w.* INTO v_rule
    FROM public.delivery_windows w
   WHERE w.active
     AND w.weekday = EXTRACT(DOW FROM v_local)::smallint
     AND (w.start_hour * 60 + w.start_minute)
         <= (EXTRACT(HOUR FROM v_local)::int * 60 + EXTRACT(MINUTE FROM v_local)::int)
     AND (w.start_hour * 60 + w.start_minute + w.duration_minutes)
         >  (EXTRACT(HOUR FROM v_local)::int * 60 + EXTRACT(MINUTE FROM v_local)::int)
   ORDER BY w.start_hour, w.start_minute
   LIMIT 1;

  IF NOT FOUND THEN
    RETURN jsonb_build_object('ok', false, 'reason', 'no delivery window on that date and time');
  END IF;

  -- Coverage is checked here too, so one call answers "can this be delivered" rather than
  -- "does the calendar allow it". The drawn zones are the gate (owner decision 2026-12-01):
  -- no coordinates, or no covering active zone, fails closed. This function is SECURITY
  -- INVOKER, so the read policy on service_areas (active rows only) is what this SELECT
  -- sees for a normal caller, and sa.active is asserted anyway for service_role.
  IF p_lat IS NULL OR p_lng IS NULL
     OR p_lat < -90 OR p_lat > 90 OR p_lng < -180 OR p_lng > 180
     OR (p_lat = 0 AND p_lng = 0) THEN
    RETURN jsonb_build_object('ok', false, 'reason', 'set your delivery location on the map');
  END IF;

  IF NOT EXISTS (
    SELECT 1
    FROM public.service_areas sa
    WHERE sa.active = true
      AND sa.boundary IS NOT NULL
      AND extensions.ST_Covers(
        sa.boundary,
        extensions.ST_SetSRID(extensions.ST_MakePoint(p_lng, p_lat), 4326)
      )
  ) THEN
    RETURN jsonb_build_object('ok', false, 'reason', 'delivery is not available at this location');
  END IF;

  RETURN jsonb_build_object(
    'ok', true,
    'slot', p_slot,
    'window_start', ((v_local::date)::timestamp
                      + make_interval(hours => v_rule.start_hour, mins => v_rule.start_minute))
                      AT TIME ZONE v_tz,
    'duration_minutes', v_rule.duration_minutes,
    'timezone', v_tz,
    'reason', null
  );
END;
$$;

COMMENT ON FUNCTION public.validate_delivery_slot(timestamptz, text, double precision, double precision) IS
  'Server-side revalidation of a chosen delivery slot: lead time, horizon, published window and '
  'drawn-zone coverage (the same gate place_order applies; p_pincode is kept for fee/lookup '
  'compatibility only). Called at placement, never trusted from the client.';

-- The signature gained p_lat/p_lng (both DEFAULT NULL). Drop the old candidate in the
-- same migration so PostgREST never has to choose between two overloads.
DROP FUNCTION IF EXISTS public.validate_delivery_slot(timestamptz, text);

REVOKE ALL ON FUNCTION public.validate_delivery_slot(timestamptz, text, double precision, double precision)
  FROM PUBLIC, anon;
GRANT EXECUTE ON FUNCTION public.validate_delivery_slot(timestamptz, text, double precision, double precision)
  TO authenticated, service_role;

-- ─── 4. save_my_address: a saved address must carry a map pin ─────────────────
CREATE OR REPLACE FUNCTION public.save_my_address(
  p_id uuid,
  p_label text,
  p_recipient_name text,
  p_phone text,
  p_address_lines text,
  p_landmark text,
  p_area text,
  p_city text,
  p_state text,
  p_postal_code text,
  p_is_default boolean,
  p_lat double precision DEFAULT NULL,
  p_lng double precision DEFAULT NULL
)
RETURNS jsonb
LANGUAGE plpgsql
SECURITY DEFINER
SET search_path = ''
AS $$
DECLARE
  v_user_id uuid := auth.uid();
  v_label text := COALESCE(NULLIF(btrim(COALESCE(p_label, '')), ''), 'Home');
  v_name text := btrim(COALESCE(p_recipient_name, ''));
  v_phone text := regexp_replace(COALESCE(p_phone, ''), '\D', '', 'g');
  v_address_lines text := btrim(COALESCE(p_address_lines, ''));
  v_landmark text := NULLIF(btrim(COALESCE(p_landmark, '')), '');
  v_area text := NULLIF(btrim(COALESCE(p_area, '')), '');
  v_city text := btrim(COALESCE(p_city, ''));
  v_state text := btrim(COALESCE(p_state, ''));
  v_postal_code text := btrim(COALESCE(p_postal_code, ''));
  v_is_default boolean := COALESCE(p_is_default, false);
  v_lat double precision := p_lat;
  v_lng double precision := p_lng;
  v_address public.addresses%ROWTYPE;
  v_count bigint;
BEGIN
  IF v_user_id IS NULL THEN
    RETURN jsonb_build_object('error', 'UNAUTHENTICATED', 'message', 'Login required');
  END IF;

  IF v_name = '' OR v_address_lines = '' OR v_city = '' OR v_state = '' THEN
    RETURN jsonb_build_object('error', 'VALIDATION_FAILED', 'message', 'Complete delivery address required');
  END IF;

  IF length(v_phone) = 12 AND left(v_phone, 2) = '91' THEN
    v_phone := right(v_phone, 10);
  ELSIF length(v_phone) = 11 AND left(v_phone, 1) = '0' THEN
    v_phone := right(v_phone, 10);
  END IF;

  IF v_phone !~ '^[6-9][0-9]{9}$' THEN
    RETURN jsonb_build_object('error', 'VALIDATION_FAILED', 'message', 'Enter a valid 10-digit mobile number.');
  END IF;

  IF v_postal_code !~ '^[0-9]{6}$' THEN
    RETURN jsonb_build_object('error', 'VALIDATION_FAILED', 'message', 'Enter a valid 6-digit PIN code.');
  END IF;

  IF (v_lat IS NULL) <> (v_lng IS NULL) THEN
    RETURN jsonb_build_object('error', 'VALIDATION_FAILED', 'message', 'Location needs both latitude and longitude.');
  END IF;

  IF v_lat IS NOT NULL AND (v_lat < -90 OR v_lat > 90 OR v_lng < -180 OR v_lng > 180) THEN
    RETURN jsonb_build_object('error', 'VALIDATION_FAILED', 'message', 'Invalid location coordinates.');
  END IF;

  IF length(v_label) > 40 OR length(v_name) > 80 OR length(v_address_lines) > 300
     OR length(COALESCE(v_landmark, '')) > 120 OR length(COALESCE(v_area, '')) > 80
     OR length(v_city) > 80 OR length(v_state) > 80 THEN
    RETURN jsonb_build_object('error', 'VALIDATION_FAILED', 'message', 'Address details are too long.');
  END IF;

  IF p_id IS NOT NULL THEN
    SELECT * INTO v_address
    FROM public.addresses
    WHERE id = p_id AND customer_id = v_user_id
    FOR UPDATE;

    IF NOT FOUND THEN
      RETURN jsonb_build_object('error', 'NOT_FOUND', 'message', 'Address not found');
    END IF;

    -- Keep the stored coordinates when the edit does not include a new fix.
    IF v_lat IS NULL OR v_lng IS NULL THEN
      v_lat := v_address.lat;
      v_lng := v_address.lng;
    END IF;

    -- Every address that can be checked out must carry a map pin (owner decision
    -- 2026-12-01): the drawn delivery zones are the gate, and a zone can only be
    -- tested against coordinates. An address saved before this rule that never had
    -- a fix is rejected here until the customer pins it.
    IF v_lat IS NULL OR v_lng IS NULL OR (v_lat = 0 AND v_lng = 0) THEN
      RETURN jsonb_build_object('error', 'VALIDATION_FAILED',
        'message', 'Set the exact location on the map to continue.');
    END IF;

    -- Keep an existing default default even if the client did not re-check it.
    v_is_default := v_is_default OR v_address.is_default;

    IF v_is_default THEN
      UPDATE public.addresses
      SET is_default = false
      WHERE customer_id = v_user_id AND id <> p_id AND is_default;
    END IF;

    UPDATE public.addresses
    SET label = v_label,
        recipient_name = v_name,
        phone = v_phone,
        address_lines = v_address_lines,
        landmark = v_landmark,
        area = v_area,
        city = v_city,
        state = v_state,
        postal_code = v_postal_code,
        lat = v_lat,
        lng = v_lng,
        is_default = v_is_default
    WHERE id = p_id AND customer_id = v_user_id
    RETURNING * INTO v_address;
  ELSE
    SELECT count(*) INTO v_count
    FROM public.addresses
    WHERE customer_id = v_user_id;

    v_is_default := v_is_default OR v_count = 0;

    IF v_is_default THEN
      UPDATE public.addresses
      SET is_default = false
      WHERE customer_id = v_user_id AND is_default;
    END IF;

    -- A brand-new address has no stored fix to fall back on, so the pin is mandatory
    -- now - manual text entry alone can never satisfy the zone gate (2026-12-01).
    IF v_lat IS NULL OR v_lng IS NULL OR (v_lat = 0 AND v_lng = 0) THEN
      RETURN jsonb_build_object('error', 'VALIDATION_FAILED',
        'message', 'Set the exact location on the map to continue.');
    END IF;

    INSERT INTO public.addresses (
      customer_id, label, recipient_name, phone, address_lines, landmark,
      area, city, state, postal_code, lat, lng, is_default
    ) VALUES (
      v_user_id, v_label, v_name, v_phone, v_address_lines, v_landmark,
      v_area, v_city, v_state, v_postal_code, v_lat, v_lng, v_is_default
    )
    RETURNING * INTO v_address;
  END IF;

  RETURN jsonb_build_object('address', to_jsonb(v_address));
END;
$$;

NOTIFY pgrst, 'reload schema';

COMMIT;
