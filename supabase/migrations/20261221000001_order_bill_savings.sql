-- Rupees saved (D-SAVINGS): MRP minus price per line, plus the coupon discount.
--
-- Each order and bill line keeps its own saving, written by trigger when the line is written, so
-- place_order, modify_order_items, POS and billing need no change. Rows that already exist keep 0:
-- the MRP of the day is not known for them and is not guessed from today's catalogue.
--
-- quote_cart and get_bill are the current definitions with output fields added.

BEGIN;

ALTER TABLE public.order_items
  ADD COLUMN IF NOT EXISTS mrp_paise_snapshot bigint CHECK (mrp_paise_snapshot IS NULL OR mrp_paise_snapshot >= 0),
  ADD COLUMN IF NOT EXISTS mrp_savings_paise bigint NOT NULL DEFAULT 0 CHECK (mrp_savings_paise >= 0);
ALTER TABLE public.bill_items
  ADD COLUMN IF NOT EXISTS mrp_paise_snapshot bigint CHECK (mrp_paise_snapshot IS NULL OR mrp_paise_snapshot >= 0),
  ADD COLUMN IF NOT EXISTS mrp_savings_paise bigint NOT NULL DEFAULT 0 CHECK (mrp_savings_paise >= 0);

-- MRP for the quantity, rounded half up exactly like a line total, less what the line charges.
CREATE OR REPLACE FUNCTION public.mrp_line_savings(
  p_mrp_paise bigint, p_qty_base bigint, p_price_basis_qty bigint, p_line_total_paise bigint
) RETURNS bigint
LANGUAGE sql IMMUTABLE SET search_path = ''
AS $$
  SELECT CASE
    WHEN p_mrp_paise IS NULL OR COALESCE(p_price_basis_qty, 0) <= 0 THEN 0::bigint
    ELSE GREATEST(0::bigint,
      (2 * p_mrp_paise * p_qty_base + p_price_basis_qty) / (2 * p_price_basis_qty)
        - p_line_total_paise)
  END
$$;

CREATE OR REPLACE FUNCTION public.set_order_item_savings()
RETURNS trigger LANGUAGE plpgsql SECURITY DEFINER SET search_path = ''
AS $$
BEGIN
  -- A deleted product nulls product_id; the recorded saving stays.
  IF NEW.product_id IS NULL THEN
    RETURN NEW;
  END IF;
  SELECT p.mrp_paise INTO NEW.mrp_paise_snapshot FROM public.products p WHERE p.id = NEW.product_id;
  NEW.mrp_savings_paise := public.mrp_line_savings(
    NEW.mrp_paise_snapshot, NEW.qty_base, NEW.price_basis_qty_snapshot, NEW.line_total_paise);
  RETURN NEW;
END;
$$;

DROP TRIGGER IF EXISTS order_items_savings ON public.order_items;
CREATE TRIGGER order_items_savings
  BEFORE INSERT OR UPDATE OF product_id, qty_base, price_basis_qty_snapshot, unit_price_paise, line_total_paise
  ON public.order_items
  FOR EACH ROW EXECUTE FUNCTION public.set_order_item_savings();

-- A bill for an order copies the order line's saving; a counter sale reads today's MRP.
CREATE OR REPLACE FUNCTION public.set_bill_item_savings()
RETURNS trigger LANGUAGE plpgsql SECURITY DEFINER SET search_path = ''
AS $$
DECLARE
  v_order_id uuid;
BEGIN
  SELECT b.order_id INTO v_order_id FROM public.bills b WHERE b.id = NEW.bill_id;
  IF v_order_id IS NOT NULL THEN
    SELECT i.mrp_paise_snapshot, i.mrp_savings_paise
      INTO NEW.mrp_paise_snapshot, NEW.mrp_savings_paise
      FROM public.order_items i
     WHERE i.order_id = v_order_id
       AND i.removed_at IS NULL
       AND i.product_id IS NOT DISTINCT FROM NEW.product_id
       AND i.qty_base = NEW.qty_base
       AND i.line_total_paise = NEW.line_total_paise
     LIMIT 1;
    NEW.mrp_savings_paise := COALESCE(NEW.mrp_savings_paise, 0);
  ELSE
    SELECT p.mrp_paise INTO NEW.mrp_paise_snapshot FROM public.products p WHERE p.id = NEW.product_id;
    NEW.mrp_savings_paise := public.mrp_line_savings(
      NEW.mrp_paise_snapshot, NEW.qty_base, NEW.price_basis_qty, NEW.line_total_paise);
  END IF;
  RETURN NEW;
END;
$$;

DROP TRIGGER IF EXISTS bill_items_savings ON public.bill_items;
CREATE TRIGGER bill_items_savings
  BEFORE INSERT ON public.bill_items
  FOR EACH ROW EXECUTE FUNCTION public.set_bill_item_savings();

-- "You saved", readable as a computed field (select=saved_paise). Security invoker: the caller's
-- own row policies decide which lines are counted.
CREATE OR REPLACE FUNCTION public.saved_paise(o public.orders)
RETURNS bigint LANGUAGE sql STABLE SET search_path = ''
AS $$
  SELECT COALESCE(sum(i.mrp_savings_paise), 0)::bigint + o.discount_paise
    FROM public.order_items i
   WHERE i.order_id = o.id AND i.removed_at IS NULL
$$;

CREATE OR REPLACE FUNCTION public.saved_paise(b public.bills)
RETURNS bigint LANGUAGE sql STABLE SET search_path = ''
AS $$
  SELECT COALESCE(sum(i.mrp_savings_paise), 0)::bigint + b.discount_paise
    FROM public.bill_items i
   WHERE i.bill_id = b.id
$$;

REVOKE ALL ON FUNCTION public.mrp_line_savings(bigint, bigint, bigint, bigint) FROM PUBLIC, anon;
REVOKE ALL ON FUNCTION public.set_order_item_savings() FROM PUBLIC, anon, authenticated;
REVOKE ALL ON FUNCTION public.set_bill_item_savings() FROM PUBLIC, anon, authenticated;
REVOKE ALL ON FUNCTION public.saved_paise(public.orders) FROM PUBLIC, anon;
REVOKE ALL ON FUNCTION public.saved_paise(public.bills) FROM PUBLIC, anon;
GRANT EXECUTE ON FUNCTION public.saved_paise(public.orders) TO authenticated;
GRANT EXECUTE ON FUNCTION public.saved_paise(public.bills) TO authenticated;

CREATE OR REPLACE FUNCTION public.quote_cart(p_items jsonb, p_coupon_code text DEFAULT NULL::text, p_pin_code text DEFAULT NULL::text, p_free_item_id uuid DEFAULT NULL::uuid, p_lat double precision DEFAULT NULL::double precision, p_lng double precision DEFAULT NULL::double precision)
 RETURNS jsonb
 LANGUAGE plpgsql
 SECURITY DEFINER
 SET search_path TO ''
AS $function$
DECLARE
  v_item jsonb;
  v_product public.products%ROWTYPE;
  v_qty_base bigint;
  v_unit_price_paise bigint;
  v_line_total bigint;
  v_line_savings bigint;
  v_mrp_savings bigint := 0;
  v_display_qty text;
  v_available boolean;
  v_error text;
  v_lines jsonb := '[]'::jsonb;
  v_item_subtotal bigint := 0;
  v_category_subtotal bigint := 0;
  v_discount_paise bigint := 0;
  v_delivery_fee_paise bigint := 0;
  v_original_delivery_fee_paise bigint := 0;
  v_tax_paise bigint := 0;
  v_grand_total bigint := 0;
  v_fee_info record;
  v_settings public.store_settings%ROWTYPE;

  -- Coupon fields
  v_clean_code text;
  v_coupon public.coupons%ROWTYPE;
  v_coupon_applied boolean := false;
  v_coupon_error text := NULL;

  -- Free-item gift fields
  v_free_options jsonb := '[]'::jsonb;
  v_free_selected uuid := NULL;
  v_free_selection_required boolean := false;
  v_free_error text := NULL;
  v_free_product public.products%ROWTYPE;
  v_free_qty bigint := 0;
BEGIN
  SELECT * INTO v_settings FROM public.store_settings;

  -- Process line items
  FOR v_item IN SELECT * FROM jsonb_array_elements(p_items)
  LOOP
    v_available := true;
    v_error := NULL;
    v_line_savings := 0;

    SELECT * INTO v_product
    FROM public.products
    WHERE id = (v_item->>'product_id')::uuid;

    IF NOT FOUND THEN
      v_available := false;
      v_error := 'Product not found';
      v_qty_base := 0;
      v_unit_price_paise := 0;
      v_line_total := 0;
      v_display_qty := '0';
    ELSE
      v_qty_base := (v_item->>'qty_base')::bigint;

      -- Quantity rules stay server-side: pack limits and weight step multiples.
      IF v_qty_base <= 0 THEN
        v_available := false;
        v_error := 'Quantity must be positive';
      ELSIF v_product.quantity_type = 'PACKED' THEN
        IF v_qty_base < v_product.min_qty
           OR v_qty_base > COALESCE(v_product.max_qty, v_qty_base) THEN
          v_available := false;
          v_error := 'Invalid pack quantity';
        END IF;
      ELSE
        IF v_product.step_qty > 0 AND v_qty_base % v_product.step_qty <> 0 THEN
          v_available := false;
          v_error := 'Quantity must be multiple of step (' || v_product.step_qty || 'g)';
        ELSIF v_qty_base < v_product.min_qty
              OR v_qty_base > COALESCE(v_product.max_qty, v_qty_base) THEN
          v_available := false;
          v_error := 'Quantity out of range';
        END IF;
      END IF;

      IF v_product.stock_qty < v_qty_base THEN
        v_available := false;
        v_error := COALESCE(v_error, '') || 'Only ' || v_product.stock_qty || ' in stock';
      END IF;

      IF NOT v_product.active OR NOT v_product.available THEN
        v_available := false;
        v_error := COALESCE(v_error, '') || 'Product unavailable';
      END IF;

      v_unit_price_paise := v_product.price_paise;
      v_line_total := (2 * v_unit_price_paise * v_qty_base + v_product.price_basis_qty)
                        / (2 * v_product.price_basis_qty);

      -- Display quantity formatting
      IF v_product.quantity_type = 'WEIGHTED' THEN
        IF v_product.price_basis_qty = 1000 THEN
          v_display_qty := to_char(v_qty_base / 1000.0, 'FM999999990.000') || ' kg';
        ELSE
          v_display_qty := v_qty_base || ' g';
        END IF;
      ELSE
        v_display_qty := v_qty_base || ' ' || v_product.unit_label;
      END IF;

      IF v_available THEN
        v_item_subtotal := v_item_subtotal + v_line_total;
        v_line_savings := public.mrp_line_savings(
          v_product.mrp_paise, v_qty_base, v_product.price_basis_qty, v_line_total);
        v_mrp_savings := v_mrp_savings + v_line_savings;
      END IF;

    END IF;

    v_lines := v_lines || jsonb_build_object(
      'product_id', v_item->>'product_id',
      'name', COALESCE(v_product.name, 'Unknown'),
      'category_id', v_product.category_id,
      'qty_base', v_qty_base,
      'display_qty', v_display_qty,
      'unit_price_paise', v_unit_price_paise,
      'line_total_paise', v_line_total,
      'available', v_available,
      'error', v_error,
      'is_free_item', false,
      'mrp_savings_paise', v_line_savings
    );
  END LOOP;

  -- Compute standard delivery fee on the paid subtotal (a gift never shifts it).
  -- Coordinates are advisory: they can only choose between prices a manager already
  -- configured, never invent one. NULL means "fall back to the PIN / store rule".
  SELECT * INTO v_fee_info FROM public.compute_delivery_fee_for_pin(
    v_item_subtotal, p_pin_code, p_lat, p_lng
  );
  v_delivery_fee_paise := v_fee_info.fee_paise;
  v_original_delivery_fee_paise := v_delivery_fee_paise;

  -- Validate and calculate Coupon
  IF p_coupon_code IS NOT NULL AND btrim(p_coupon_code) <> '' THEN
    v_clean_code := upper(btrim(p_coupon_code));

    SELECT * INTO v_coupon
    FROM public.coupons
    WHERE code = v_clean_code;

    IF NOT FOUND THEN
      v_coupon_error := 'Coupon code not found.';
    ELSIF v_coupon.owner_user_id IS NOT NULL
          AND NOT (
            v_coupon.owner_user_id = auth.uid()
            OR public.current_role() IN ('staff'::public.user_role, 'manager'::public.user_role)
          ) THEN
      -- Personal reward coupons are invisible to every other account. Staff/manager
      -- may preview one while editing a customer's order; modify_order_items()
      -- independently requires the coupon owner to match that order's customer.
      v_coupon_error := 'Coupon code not found.';
    ELSIF NOT v_coupon.active THEN
      v_coupon_error := 'This coupon is no longer active.';
    ELSIF v_coupon.starts_at > now() THEN
      v_coupon_error := 'This coupon is not valid yet.';
    ELSIF v_coupon.expires_at IS NOT NULL AND v_coupon.expires_at <= now() THEN
      v_coupon_error := 'This coupon has expired.';
    ELSIF v_coupon.usage_limit IS NOT NULL AND v_coupon.times_used >= v_coupon.usage_limit THEN
      v_coupon_error := 'This coupon has reached its usage limit.';
    ELSIF cardinality(v_coupon.pin_codes) > 0
          AND (p_pin_code IS NULL
               OR NOT (btrim(p_pin_code) = ANY (v_coupon.pin_codes))) THEN
      v_coupon_error := 'This coupon is not available for your PIN code.';
    ELSIF v_item_subtotal < v_coupon.min_order_paise THEN
      v_coupon_error := 'Minimum order of ₹' || to_char(v_coupon.min_order_paise / 100.0, 'FM999999990.00') || ' required for this coupon.';
    ELSE
      -- Calculate eligible subtotal for coupon scope
      IF (v_coupon.applies_to = 'categories' OR cardinality(v_coupon.category_ids) > 0 OR v_coupon.category_id IS NOT NULL)
         AND v_coupon.applies_to <> 'products' AND (v_coupon.product_ids IS NULL OR cardinality(v_coupon.product_ids) = 0) THEN

        SELECT COALESCE(sum((elem->>'line_total_paise')::bigint), 0) INTO v_category_subtotal
        FROM jsonb_array_elements(v_lines) elem
        WHERE (elem->>'available')::boolean = true
          AND (
            (v_coupon.category_ids IS NOT NULL AND cardinality(v_coupon.category_ids) > 0 AND (elem->>'category_id')::uuid = ANY(v_coupon.category_ids))
            OR (v_coupon.category_id IS NOT NULL AND (elem->>'category_id')::uuid = v_coupon.category_id)
          );

        IF v_category_subtotal <= 0 THEN
          v_coupon_error := 'No eligible items from the selected coupon categories found in cart.';
        END IF;

      ELSIF v_coupon.applies_to = 'products' OR (v_coupon.product_ids IS NOT NULL AND cardinality(v_coupon.product_ids) > 0) THEN

        SELECT COALESCE(sum((elem->>'line_total_paise')::bigint), 0) INTO v_category_subtotal
        FROM jsonb_array_elements(v_lines) elem
        WHERE (elem->>'available')::boolean = true
          AND (elem->>'product_id')::uuid = ANY(v_coupon.product_ids);

        IF v_category_subtotal <= 0 THEN
          v_coupon_error := 'No eligible items from the selected coupon products found in cart.';
        END IF;

      ELSE
        v_category_subtotal := v_item_subtotal;
      END IF;

      IF v_coupon_error IS NULL THEN
        IF v_coupon.discount_type = 'percent_off' THEN
          v_discount_paise := (v_category_subtotal * v_coupon.discount_value) / 100;
          IF v_coupon.max_discount_paise IS NOT NULL AND v_discount_paise > v_coupon.max_discount_paise THEN
            v_discount_paise := v_coupon.max_discount_paise;
          END IF;
          v_coupon_applied := true;

        ELSIF v_coupon.discount_type = 'rupees_off' THEN
          v_discount_paise := LEAST(v_coupon.discount_value, v_category_subtotal);
          v_coupon_applied := true;

        ELSIF v_coupon.discount_type = 'free_delivery' THEN
          IF v_original_delivery_fee_paise <= 0 THEN
            v_coupon_error := 'Free delivery already applies to this order.';
          ELSE
            -- Free delivery: Just make the delivery free (0 paise), no discount required
            v_discount_paise := 0;
            v_delivery_fee_paise := 0;
            v_coupon_applied := true;
          END IF;

        ELSIF v_coupon.discount_type = 'free_item' THEN
          -- The gift pool is the coupon's own product list.
          IF cardinality(v_coupon.free_item_product_ids) = 0 THEN
            v_coupon_error := 'This coupon is not configured with any free items yet.';
          ELSE
            -- Advertise the pool (with live price/stock) so the app can render a chooser.
            SELECT jsonb_agg(jsonb_build_object(
                     'product_id', gp.id,
                     'name', gp.name,
                     'image_path', gp.image_path,
                     'display_qty', CASE
                       WHEN gp.quantity_type = 'WEIGHTED' AND gp.price_basis_qty = 1000
                         THEN to_char(v_coupon.free_item_qty / 1000.0, 'FM999999990.000') || ' kg'
                       WHEN gp.quantity_type = 'WEIGHTED'
                         THEN v_coupon.free_item_qty || ' g'
                       ELSE v_coupon.free_item_qty || ' ' || gp.unit_label
                     END,
                     'regular_price_paise', CASE
                       WHEN gp.quantity_type = 'WEIGHTED'
                         THEN (2 * gp.price_paise * v_coupon.free_item_qty + gp.price_basis_qty)
                                / (2 * gp.price_basis_qty)
                       ELSE gp.price_paise * GREATEST(v_coupon.free_item_qty, 1)
                     END,
                     'claimable', gp.active AND gp.available AND gp.stock_qty >= v_coupon.free_item_qty
                   ))
              INTO v_free_options
              FROM public.products gp
              WHERE gp.id = ANY (v_coupon.free_item_product_ids);

            IF v_free_options IS NULL OR jsonb_array_length(v_free_options) = 0 THEN
              v_coupon_error := 'This coupon is not configured with any free items yet.';
            ELSIF p_free_item_id IS NULL THEN
              -- Milestone reached; the customer still has to pick a gift.
              v_coupon_applied := true;
              v_free_selection_required := true;
            ELSE
              v_free_selected := p_free_item_id;

              IF NOT (p_free_item_id = ANY (v_coupon.free_item_product_ids)) THEN
                v_free_error := 'That free item is not part of this coupon.';
              ELSIF EXISTS (
                    SELECT 1 FROM jsonb_array_elements(p_items) ci
                    WHERE (ci->>'product_id')::uuid = p_free_item_id
                  ) THEN
                -- Giving away a product the customer is already buying would stack the gift.
                v_free_error := 'This item is already in your cart, so it cannot also be claimed free.';
              ELSE
                SELECT * INTO v_free_product
                FROM public.products
                WHERE id = p_free_item_id;

                IF NOT FOUND THEN
                  v_free_error := 'This coupon''s free item is currently unavailable.';
                ELSIF NOT v_free_product.active OR NOT v_free_product.available THEN
                  v_free_error := 'This coupon''s free item is currently unavailable.';
                ELSIF v_free_product.stock_qty < v_coupon.free_item_qty THEN
                  v_free_error := 'This coupon''s free item is currently unavailable.';
                ELSE
                  v_free_qty := v_coupon.free_item_qty;

                  IF v_free_product.quantity_type = 'PACKED'
                     AND (v_free_qty < v_free_product.min_qty
                          OR v_free_qty > COALESCE(v_free_product.max_qty, v_free_qty)) THEN
                    v_free_error := 'The free quantity configured for this coupon is not a valid pack size.';
                  ELSIF v_free_product.quantity_type = 'WEIGHTED'
                        AND v_free_product.step_qty > 0
                        AND v_free_qty % v_free_product.step_qty <> 0 THEN
                    v_free_error := 'The free quantity configured for this coupon is not a valid weight.';
                  ELSE
                    -- ₹0 line. Deliberately NOT added to v_item_subtotal, so the
                    -- gift cannot change the discount base, delivery milestone or total.
                    v_lines := v_lines || jsonb_build_object(
                      'product_id', v_free_product.id,
                      'name', v_free_product.name,
                      'category_id', v_free_product.category_id,
                      'qty_base', v_free_qty,
                      'display_qty', CASE
                        WHEN v_free_product.quantity_type = 'WEIGHTED' AND v_free_product.price_basis_qty = 1000
                          THEN to_char(v_free_qty / 1000.0, 'FM999999990.000') || ' kg'
                        WHEN v_free_product.quantity_type = 'WEIGHTED'
                          THEN v_free_qty || ' g'
                        ELSE v_free_qty || ' ' || v_free_product.unit_label
                      END,
                      'unit_price_paise', 0,
                      'line_total_paise', 0,
                      'available', true,
                      'error', NULL,
                      'is_free_item', true,
                      'mrp_savings_paise', public.mrp_line_savings(
                        v_free_product.mrp_paise, v_free_qty, v_free_product.price_basis_qty, 0)
                    );
                    v_coupon_applied := true;
                    v_mrp_savings := v_mrp_savings + public.mrp_line_savings(
                      v_free_product.mrp_paise, v_free_qty, v_free_product.price_basis_qty, 0);
                  END IF;
                END IF;
              END IF;

              IF v_free_error IS NOT NULL THEN
                -- A bad selection voids the gift but keeps the coupon visible so the
                -- app can prompt for a different choice.
                v_coupon_applied := true;
                v_free_selection_required := true;
                v_free_selected := NULL;
              END IF;
            END IF;
          END IF;
        END IF;
      END IF;
    END IF;
  END IF;

  -- Ensure discount doesn't exceed subtotal
  IF v_discount_paise > v_item_subtotal THEN
    v_discount_paise := v_item_subtotal;
  END IF;

  -- Tax calculation
  IF v_settings.tax_mode = 'exclusive' AND v_settings.tax_rate_bps > 0 THEN
    v_tax_paise := ((v_item_subtotal - v_discount_paise + v_delivery_fee_paise) * v_settings.tax_rate_bps) / 10000;
  ELSIF v_settings.tax_mode = 'inclusive' AND v_settings.tax_rate_bps > 0 THEN
    v_tax_paise := 0;
  END IF;

  v_grand_total := GREATEST(0, v_item_subtotal - v_discount_paise + v_delivery_fee_paise + v_tax_paise);

  RETURN jsonb_build_object(
    'lines', v_lines,
    'item_subtotal_paise', v_item_subtotal,
    'discount_paise', v_discount_paise,
    'mrp_savings_paise', v_mrp_savings,
    'saved_paise', v_mrp_savings + v_discount_paise,
    'delivery_fee_paise', v_delivery_fee_paise,
    'fee_rule_note', v_fee_info.rule_note,
    'tax_paise', v_tax_paise,
    'grand_total_paise', v_grand_total,
    'below_charge_threshold', v_fee_info.below_charge_threshold,
    'amount_to_free_delivery', v_fee_info.amount_to_free_delivery,
    'coupon_code', CASE WHEN v_coupon_applied THEN v_clean_code ELSE NULL END,
    'coupon_applied', v_coupon_applied,
    'coupon_error', v_coupon_error,
    'free_item_options', COALESCE(v_free_options, '[]'::jsonb),
    'free_item_selected_id', v_free_selected,
    'free_item_selection_required', v_free_selection_required,
    'free_item_error', v_free_error
  );
END;
$function$;

CREATE OR REPLACE FUNCTION public.get_bill(p_bill_id uuid)
 RETURNS jsonb
 LANGUAGE plpgsql
 STABLE SECURITY DEFINER
 SET search_path TO ''
AS $function$
DECLARE
  v_user_id uuid := auth.uid();
  v_role public.user_role := public.current_role();
  v_bill public.bills%ROWTYPE;
  v_order_public_number text;
  v_order_owner uuid;
  v_items jsonb;
  v_settings public.store_settings%ROWTYPE;
BEGIN
  IF v_user_id IS NULL THEN
    RETURN jsonb_build_object('error', 'UNAUTHENTICATED', 'message', 'Login required');
  END IF;

  SELECT * INTO v_bill FROM public.bills WHERE id = p_bill_id;
  IF NOT FOUND THEN
    RETURN jsonb_build_object('error', 'NOT_FOUND', 'message', 'Bill not found');
  END IF;

  IF v_bill.source = 'ORDER' AND v_bill.order_id IS NOT NULL THEN
    SELECT o.public_order_number, o.customer_id
    INTO v_order_public_number, v_order_owner
    FROM public.orders o
    WHERE o.id = v_bill.order_id;
  END IF;

  IF v_role NOT IN ('staff', 'manager')
     AND NOT (v_role = 'customer' AND v_order_owner = v_user_id) THEN
    RETURN jsonb_build_object('error', 'FORBIDDEN', 'message', 'You cannot view this bill');
  END IF;

  SELECT * INTO v_settings FROM public.store_settings;

  SELECT COALESCE(
           jsonb_agg(
             jsonb_build_object(
               'id', bi.id,
               'line_no', bi.line_no,
               'product_id', bi.product_id,
               'sku', bi.sku,
               'name', bi.name,
               'quantity_type', bi.quantity_type::text,
               'qty_base', bi.qty_base,
               'unit_label', bi.unit_label,
               'display_qty',
                 CASE
                   WHEN upper(bi.quantity_type::text) = 'WEIGHTED' AND bi.price_basis_qty = 1000
                     THEN to_char(bi.qty_base / 1000.0, 'FM999999990.000') || ' kg'
                   WHEN upper(bi.quantity_type::text) = 'WEIGHTED'
                     THEN bi.qty_base::text || ' g'
                   ELSE bi.qty_base::text || ' ' || bi.unit_label
                 END,
               'price_basis_qty', bi.price_basis_qty,
               'price_basis_label',
                 CASE
                   WHEN upper(bi.quantity_type::text) = 'WEIGHTED' AND bi.price_basis_qty = 1000
                     THEN 'per kg'
                   WHEN upper(bi.quantity_type::text) = 'WEIGHTED'
                     THEN 'per ' || bi.price_basis_qty::text || ' g'
                   ELSE 'per ' || bi.unit_label
                 END,
               'unit_price_paise', bi.unit_price_paise,
               'line_total_paise', bi.line_total_paise,
               'mrp_paise', bi.mrp_paise_snapshot,
               'mrp_savings_paise', bi.mrp_savings_paise
             )
             ORDER BY bi.line_no, bi.id
           ),
           '[]'::jsonb
         )
  INTO v_items
  FROM public.bill_items bi
  WHERE bi.bill_id = p_bill_id;

  RETURN jsonb_build_object(
    'bill', jsonb_build_object(
      'id', v_bill.id,
      'bill_number', v_bill.bill_number,
      'source', v_bill.source::text,
      'status', v_bill.status::text,
      'order_id', v_bill.order_id,
      'order_public_number', v_order_public_number,
      'pos_sale_id', v_bill.pos_sale_id,
      'issued_at', v_bill.issued_at,
      'customer_name', v_bill.customer_name,
      'customer_phone', v_bill.customer_phone,
      'subtotal_paise', v_bill.subtotal_paise,
      'discount_paise', v_bill.discount_paise,
      'saved_paise', public.saved_paise(v_bill),
      'delivery_fee_paise', v_bill.delivery_fee_paise,
      'tax_paise', v_bill.tax_paise,
      'grand_total_paise', v_bill.grand_total_paise,
      'payment_method', v_bill.payment_method::text,
      'payment_status', v_bill.payment_status::text,
      'voided_at', v_bill.voided_at,
      'void_reason', CASE WHEN v_role IN ('staff', 'manager') THEN v_bill.void_reason ELSE NULL END
    ),
    'items', v_items,
    'store', jsonb_build_object(
      'name', 'Balaji Provision Store',
      'phone', COALESCE(v_settings.contact_phone, ''),
      'timezone', COALESCE(v_settings.timezone, 'Asia/Kolkata')
    )
  );
END;
$function$;

NOTIFY pgrst, 'reload schema';

COMMIT;
