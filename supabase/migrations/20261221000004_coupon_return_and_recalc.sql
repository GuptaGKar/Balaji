-- Owner decisions 2026-12-21: a cancelled or rejected order gives its coupon back, and
-- removing an item recalculates the coupon. Existing orders are not rewritten.

CREATE OR REPLACE FUNCTION public.release_coupon_on_order_void()
RETURNS trigger
LANGUAGE plpgsql
SECURITY DEFINER
SET search_path = ''
AS $$
BEGIN
  UPDATE public.coupons SET times_used = times_used - 1, updated_at = now()
  WHERE id = NEW.coupon_id AND times_used > 0;
  RETURN NEW;
END;
$$;
REVOKE ALL ON FUNCTION public.release_coupon_on_order_void() FROM PUBLIC, anon, authenticated;

-- One trigger covers every route (customer cancel, staff cancel or reject, last item removed).
-- Both statuses are terminal, so a use is returned once.
DROP TRIGGER IF EXISTS trg_release_coupon_on_void ON public.orders;
CREATE TRIGGER trg_release_coupon_on_void
AFTER UPDATE OF status ON public.orders
FOR EACH ROW
WHEN (NEW.coupon_id IS NOT NULL
      AND NEW.status IN ('cancelled', 'rejected')
      AND OLD.status NOT IN ('cancelled', 'rejected'))
EXECUTE FUNCTION public.release_coupon_on_order_void();

CREATE OR REPLACE FUNCTION public.remove_order_item(p_order_id uuid, p_item_id uuid, p_reason text)
 RETURNS jsonb
 LANGUAGE plpgsql
 SECURITY DEFINER
 SET search_path TO ''
AS $function$
DECLARE
  v_order public.orders%ROWTYPE;
  v_item public.order_items%ROWTYPE;
  v_reason text := NULLIF(btrim(COALESCE(p_reason, '')), '');
  v_active_count integer;
  v_new_subtotal bigint;
  v_new_fee bigint;
  v_new_tax bigint;
  v_discount bigint;
  v_new_grand bigint;
  v_settings public.store_settings%ROWTYPE;
  v_fee_info record;
  v_new_payment_status public.payment_status;
  v_coupon public.coupons%ROWTYPE;
  v_scope_subtotal bigint;
  v_coupon_dropped boolean := false;
  v_gift record;
BEGIN
  IF public.current_role() NOT IN ('staff', 'manager') THEN
    RETURN jsonb_build_object('error', 'FORBIDDEN', 'message', 'Staff or manager required');
  END IF;

  IF v_reason IS NULL THEN
    RETURN jsonb_build_object('error', 'VALIDATION_FAILED', 'message', 'A reason is required');
  END IF;

  SELECT * INTO v_order FROM public.orders WHERE id = p_order_id FOR UPDATE;
  IF NOT FOUND THEN
    RETURN jsonb_build_object('error', 'NOT_FOUND', 'message', 'Order not found');
  END IF;

  IF v_order.status NOT IN ('pending_review', 'accepted', 'preparing') THEN
    RETURN jsonb_build_object('error', 'INVALID_STATUS',
      'message', 'Item removal is only allowed before dispatch');
  END IF;

  SELECT * INTO v_item
  FROM public.order_items
  WHERE id = p_item_id AND order_id = p_order_id
  FOR UPDATE;

  IF NOT FOUND THEN
    RETURN jsonb_build_object('error', 'NOT_FOUND', 'message', 'Order item not found');
  END IF;

  IF v_item.removed_at IS NOT NULL THEN
    RETURN jsonb_build_object('error', 'ALREADY_REMOVED', 'message', 'Item already removed');
  END IF;

  UPDATE public.order_items
  SET removed_at = now(), removed_reason = v_reason
  WHERE id = p_item_id;

  -- A coupon gift does not keep an order open on its own.
  SELECT count(*) INTO v_active_count
  FROM public.order_items
  WHERE order_id = p_order_id AND removed_at IS NULL AND NOT is_free_item;

  IF v_item.product_id IS NOT NULL THEN
    UPDATE public.products
    SET stock_qty = stock_qty + v_item.qty_base
    WHERE id = v_item.product_id;

    INSERT INTO public.inventory_movements (
      product_id, delta_qty, reason, reference_type, reference_id, actor_id, note
    ) VALUES (
      v_item.product_id, v_item.qty_base, 'item_removed', 'order', p_order_id,
      auth.uid(), v_reason
    );
  END IF;

  -- Removing the final item leaves nothing to fulfil: cancel the order and
  -- keep an auditable status event instead of leaving a zero-item order open.
  IF v_active_count = 0 THEN
    FOR v_gift IN
      UPDATE public.order_items
      SET removed_at = now(), removed_reason = v_reason
      WHERE order_id = p_order_id AND removed_at IS NULL AND is_free_item
      RETURNING product_id, qty_base
    LOOP
      CONTINUE WHEN v_gift.product_id IS NULL;
      UPDATE public.products SET stock_qty = stock_qty + v_gift.qty_base WHERE id = v_gift.product_id;
      INSERT INTO public.inventory_movements (
        product_id, delta_qty, reason, reference_type, reference_id, actor_id, note
      ) VALUES (
        v_gift.product_id, v_gift.qty_base, 'item_removed', 'order', p_order_id, auth.uid(), v_reason
      );
    END LOOP;

    UPDATE public.orders
    SET status = 'cancelled',
        item_subtotal_paise = 0,
        discount_paise = 0,
        delivery_fee_paise = 0,
        tax_paise = 0,
        grand_total_paise = 0,
        payment_status = CASE
          WHEN payment_method = 'online'
               AND payment_status IN ('paid'::public.payment_status,
                                      'pending'::public.payment_status)
            THEN 'refund_pending'::public.payment_status
          ELSE payment_status
        END
    WHERE id = p_order_id;

    INSERT INTO public.order_status_events (order_id, from_status, to_status, actor_id, reason)
    VALUES (p_order_id, v_order.status, 'cancelled', auth.uid(),
            'All items removed: ' || v_reason);

    INSERT INTO public.audit_logs (actor_id, action, entity_type, entity_id, before, after, request_id)
    VALUES (
      auth.uid(), 'REMOVE_ORDER_ITEM', 'order_items', p_item_id::text,
      to_jsonb(v_item),
      jsonb_build_object('removed_at', now(), 'removed_reason', v_reason,
                         'order_cancelled', true),
      current_setting('request.id', true)
    );

    RETURN jsonb_build_object(
      'success', true,
      'restored_stock', v_item.product_id IS NOT NULL,
      'order_cancelled', true,
      'item_subtotal_paise', 0,
      'delivery_fee_paise', 0,
      'tax_paise', 0,
      'grand_total_paise', 0,
      'payment_status', CASE
        WHEN v_order.payment_method = 'online' THEN 'refund_pending'
        ELSE v_order.payment_status::text
      END
    );
  END IF;

  SELECT COALESCE(sum(line_total_paise), 0) INTO v_new_subtotal
  FROM public.order_items
  WHERE order_id = p_order_id AND removed_at IS NULL;

  SELECT * INTO v_settings FROM public.store_settings;
  -- The same fee rule the order was priced with: its delivery area and PIN, not the store default.
  SELECT * INTO v_fee_info FROM public.compute_delivery_fee_for_pin(
    v_new_subtotal,
    v_order.address_snapshot->>'postal_code',
    (v_order.address_snapshot->>'lat')::double precision,
    (v_order.address_snapshot->>'lng')::double precision
  );
  v_new_fee := v_fee_info.fee_paise;
  -- The coupon is checked again against the smaller basket. Only basket rules apply:
  -- expiry and usage were settled when the order was placed.
  v_discount := LEAST(v_order.discount_paise, v_new_subtotal);
  IF v_order.coupon_id IS NOT NULL THEN
    SELECT * INTO v_coupon FROM public.coupons WHERE id = v_order.coupon_id FOR UPDATE;

    -- Same scope rules as quote_cart.
    IF (v_coupon.applies_to = 'categories' OR cardinality(v_coupon.category_ids) > 0 OR v_coupon.category_id IS NOT NULL)
       AND v_coupon.applies_to <> 'products' AND (v_coupon.product_ids IS NULL OR cardinality(v_coupon.product_ids) = 0) THEN
      SELECT COALESCE(sum(oi.line_total_paise), 0) INTO v_scope_subtotal
      FROM public.order_items oi JOIN public.products p ON p.id = oi.product_id
      WHERE oi.order_id = p_order_id AND oi.removed_at IS NULL AND NOT oi.is_free_item
        AND (p.category_id = ANY (v_coupon.category_ids) OR p.category_id = v_coupon.category_id);
    ELSIF v_coupon.applies_to = 'products' OR cardinality(v_coupon.product_ids) > 0 THEN
      SELECT COALESCE(sum(oi.line_total_paise), 0) INTO v_scope_subtotal
      FROM public.order_items oi
      WHERE oi.order_id = p_order_id AND oi.removed_at IS NULL AND NOT oi.is_free_item
        AND oi.product_id = ANY (v_coupon.product_ids);
    ELSE
      v_scope_subtotal := v_new_subtotal;
    END IF;

    IF v_new_subtotal < v_coupon.min_order_paise OR v_scope_subtotal <= 0 THEN
      v_coupon_dropped := true;
      v_discount := 0;
      FOR v_gift IN
      UPDATE public.order_items
      SET removed_at = now(), removed_reason = 'Coupon no longer applies'
      WHERE order_id = p_order_id AND removed_at IS NULL AND is_free_item
      RETURNING product_id, qty_base
    LOOP
      CONTINUE WHEN v_gift.product_id IS NULL;
      UPDATE public.products SET stock_qty = stock_qty + v_gift.qty_base WHERE id = v_gift.product_id;
      INSERT INTO public.inventory_movements (
        product_id, delta_qty, reason, reference_type, reference_id, actor_id, note
      ) VALUES (
        v_gift.product_id, v_gift.qty_base, 'item_removed', 'order', p_order_id, auth.uid(), 'Coupon no longer applies'
      );
    END LOOP;
      UPDATE public.coupons SET times_used = times_used - 1, updated_at = now()
      WHERE id = v_coupon.id AND times_used > 0;
    ELSIF v_coupon.discount_type = 'percent_off' THEN
      -- LEAST: removing an item never raises a discount, even if the coupon was edited since.
      v_discount := LEAST(v_discount, (v_scope_subtotal * v_coupon.discount_value) / 100,
                          COALESCE(v_coupon.max_discount_paise, v_new_subtotal));
    ELSIF v_coupon.discount_type = 'rupees_off' THEN
      v_discount := LEAST(v_discount, v_coupon.discount_value, v_scope_subtotal);
    ELSIF v_coupon.discount_type = 'free_delivery' THEN
      v_new_fee := 0;
    END IF;
  END IF;
  v_new_tax := CASE
    WHEN v_settings.tax_mode = 'exclusive' AND v_settings.tax_rate_bps > 0
      THEN ((v_new_subtotal - v_discount + v_new_fee) * v_settings.tax_rate_bps) / 10000
    ELSE 0
  END;
  v_new_grand := v_new_subtotal - v_discount + v_new_fee + v_new_tax;

  v_new_payment_status := CASE
    WHEN v_order.payment_method = 'online' THEN 'refund_pending'::public.payment_status
    ELSE v_order.payment_status
  END;

  UPDATE public.orders
  SET item_subtotal_paise = v_new_subtotal,
      discount_paise = v_discount,
      delivery_fee_paise = v_new_fee,
      tax_paise = v_new_tax,
      grand_total_paise = v_new_grand,
      payment_status = v_new_payment_status,
      coupon_id = CASE WHEN v_coupon_dropped THEN NULL ELSE coupon_id END,
      coupon_code = CASE WHEN v_coupon_dropped THEN NULL ELSE coupon_code END,
      -- Merged, so the delivery area recorded at checkout is kept.
      fee_breakdown = COALESCE(fee_breakdown, '{}'::jsonb) || jsonb_build_object(
        'delivery_charge_threshold_paise', v_settings.delivery_charge_threshold_paise,
        'delivery_fee_paise', v_settings.delivery_fee_paise,
        'free_delivery_threshold_paise', v_settings.free_delivery_threshold_paise,
        'mid_tier_fee_paise', v_settings.mid_tier_fee_paise,
        'eligible_subtotal_paise', v_new_subtotal,
        'delivery_fee_applied_paise', v_new_fee,
        'rule_note', v_fee_info.rule_note,
        'discount_applied_paise', v_discount,
        'coupon_code', CASE WHEN v_coupon_dropped THEN NULL ELSE v_order.coupon_code END
      )
  WHERE id = p_order_id;

  INSERT INTO public.audit_logs (actor_id, action, entity_type, entity_id, before, after, request_id)
  VALUES (
    auth.uid(), 'REMOVE_ORDER_ITEM', 'order_items', p_item_id::text,
    to_jsonb(v_item),
    jsonb_build_object(
      'removed_at', now(),
      'removed_reason', v_reason,
      'discount_paise', v_discount,
      'coupon_removed', v_coupon_dropped,
      'grand_total_paise', v_new_grand
    ),
    current_setting('request.id', true)
  );

  RETURN jsonb_build_object(
    'success', true,
    'restored_stock', v_item.product_id IS NOT NULL,
    'item_subtotal_paise', v_new_subtotal,
    'delivery_fee_paise', v_new_fee,
    'discount_paise', v_discount,
    'coupon_removed', v_coupon_dropped,
    'tax_paise', v_new_tax,
    'grand_total_paise', v_new_grand,
    'payment_status', v_new_payment_status
  );
END;
$function$;

NOTIFY pgrst, 'reload schema';
