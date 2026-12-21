-- remove_order_item re-priced delivery with the store-wide fee: it charged a customer whose coupon
-- had made delivery free, and replaced a delivery area's fee with the default one.
-- This is the current definition with those two points changed; its grants are unchanged.

BEGIN;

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

  SELECT count(*) INTO v_active_count
  FROM public.order_items
  WHERE order_id = p_order_id AND removed_at IS NULL;

  UPDATE public.order_items
  SET removed_at = now(), removed_reason = v_reason
  WHERE id = p_item_id;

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
  IF v_active_count <= 1 THEN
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
  -- Free delivery granted by a coupon stays granted: the store removed the item, not the customer.
  IF EXISTS (SELECT 1 FROM public.coupons c
              WHERE c.id = v_order.coupon_id AND c.discount_type = 'free_delivery') THEN
    v_new_fee := 0;
  END IF;
  v_discount := LEAST(v_order.discount_paise, v_new_subtotal);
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
      -- Merged, so the delivery area recorded at checkout is kept.
      fee_breakdown = COALESCE(fee_breakdown, '{}'::jsonb) || jsonb_build_object(
        'delivery_charge_threshold_paise', v_settings.delivery_charge_threshold_paise,
        'delivery_fee_paise', v_settings.delivery_fee_paise,
        'free_delivery_threshold_paise', v_settings.free_delivery_threshold_paise,
        'mid_tier_fee_paise', v_settings.mid_tier_fee_paise,
        'eligible_subtotal_paise', v_new_subtotal,
        'delivery_fee_applied_paise', v_new_fee,
        'rule_note', v_fee_info.rule_note
      )
  WHERE id = p_order_id;

  INSERT INTO public.audit_logs (actor_id, action, entity_type, entity_id, before, after, request_id)
  VALUES (
    auth.uid(), 'REMOVE_ORDER_ITEM', 'order_items', p_item_id::text,
    to_jsonb(v_item),
    jsonb_build_object(
      'removed_at', now(),
      'removed_reason', v_reason,
      'grand_total_paise', v_new_grand
    ),
    current_setting('request.id', true)
  );

  RETURN jsonb_build_object(
    'success', true,
    'restored_stock', v_item.product_id IS NOT NULL,
    'item_subtotal_paise', v_new_subtotal,
    'delivery_fee_paise', v_new_fee,
    'tax_paise', v_new_tax,
    'grand_total_paise', v_new_grand,
    'payment_status', v_new_payment_status
  );
END;
$function$;

NOTIFY pgrst, 'reload schema';

COMMIT;
