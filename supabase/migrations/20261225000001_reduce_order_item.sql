-- Staff send fewer of an item than the customer ordered, or none (owner requests 2026-12-22 and
-- 2026-12-23): 2 asked for, 1 on the shelf. The same step can set the product out of stock.
--
-- The missing quantity becomes its own line and goes through remove_order_item, so the delivery
-- charge, coupon, tax, stock and audit follow the one set of rules that already exists, and the
-- customer sees what was left out. The price stays the one the order was placed at.
BEGIN;

-- Stock to zero whatever it is now, so a sale made meanwhile cannot leave a few behind.
CREATE FUNCTION public.set_out_of_stock(p_product_id uuid, p_note text DEFAULT NULL)
RETURNS jsonb
LANGUAGE plpgsql
SECURITY DEFINER
SET search_path = ''
AS $$
DECLARE
  v_stock bigint;
BEGIN
  IF public.current_role() NOT IN ('staff', 'manager') THEN
    RETURN jsonb_build_object('error', 'FORBIDDEN', 'message', 'Staff or manager required');
  END IF;
  SELECT stock_qty INTO v_stock FROM public.products WHERE id = p_product_id FOR UPDATE;
  IF NOT FOUND THEN
    RETURN jsonb_build_object('error', 'NOT_FOUND', 'message', 'Product not found');
  END IF;
  IF v_stock = 0 THEN
    RETURN jsonb_build_object('success', true, 'product_id', p_product_id, 'old_stock', 0, 'new_stock', 0);
  END IF;
  RETURN public.adjust_stock(p_product_id, -v_stock, 'correction',
    COALESCE(NULLIF(btrim(COALESCE(p_note, '')), ''), 'Set as out of stock'));
END;
$$;

CREATE FUNCTION public.reduce_order_item(
  p_order_id uuid,
  p_item_id uuid,
  p_new_qty_base bigint,
  p_reason text,
  p_out_of_stock boolean DEFAULT false
)
RETURNS jsonb
LANGUAGE plpgsql
SECURITY DEFINER
SET search_path = ''
AS $$
DECLARE
  v_status public.order_status;
  v_item public.order_items%ROWTYPE;
  v_step bigint;
  v_line_total bigint := 0;
  v_missing_id uuid;
  v_available boolean;
  v_result jsonb;
BEGIN
  IF public.current_role() NOT IN ('staff', 'manager') THEN
    RETURN jsonb_build_object('error', 'FORBIDDEN', 'message', 'Staff or manager required');
  END IF;
  IF NULLIF(btrim(COALESCE(p_reason, '')), '') IS NULL THEN
    RETURN jsonb_build_object('error', 'VALIDATION_FAILED', 'message', 'A reason is required');
  END IF;

  SELECT status INTO v_status FROM public.orders WHERE id = p_order_id FOR UPDATE;
  IF NOT FOUND THEN
    RETURN jsonb_build_object('error', 'NOT_FOUND', 'message', 'Order not found');
  END IF;
  IF v_status NOT IN ('pending_review', 'accepted', 'preparing') THEN
    RETURN jsonb_build_object('error', 'INVALID_STATUS',
      'message', 'Items can only be changed before the order is packed');
  END IF;
  -- An issued bill is a copy of the order and would no longer match it.
  IF EXISTS (SELECT 1 FROM public.bills WHERE order_id = p_order_id AND status = 'ISSUED') THEN
    RETURN jsonb_build_object('error', 'BILL_ISSUED',
      'message', 'The bill for this order is already made, so its items cannot be changed');
  END IF;

  SELECT * INTO v_item FROM public.order_items
  WHERE id = p_item_id AND order_id = p_order_id FOR UPDATE;
  IF NOT FOUND THEN
    RETURN jsonb_build_object('error', 'NOT_FOUND', 'message', 'Order item not found');
  END IF;
  IF v_item.removed_at IS NOT NULL THEN
    RETURN jsonb_build_object('error', 'ALREADY_REMOVED', 'message', 'Item already removed');
  END IF;
  IF v_item.is_free_item AND p_new_qty_base IS DISTINCT FROM 0 THEN
    RETURN jsonb_build_object('error', 'FREE_ITEM',
      'message', 'A free item can only be removed, not reduced');
  END IF;
  IF p_new_qty_base IS NULL OR p_new_qty_base < 0 OR p_new_qty_base >= v_item.qty_base THEN
    RETURN jsonb_build_object('error', 'QTY_INVALID',
      'message', 'The new quantity must be less than what was ordered');
  END IF;
  -- Weights the shop sells, so the customer can still change a waiting order afterwards.
  SELECT step_qty INTO v_step FROM public.products
  WHERE id = v_item.product_id AND upper(quantity_type::text) = 'WEIGHTED';
  IF COALESCE(v_step, 0) > 0 AND p_new_qty_base % v_step <> 0 THEN
    RETURN jsonb_build_object('error', 'QTY_INVALID',
      'message', 'The weight must be in steps of ' || v_step || ' grams');
  END IF;

  IF p_out_of_stock AND v_item.product_id IS NOT NULL THEN
    -- The missing quantity returns to stock before the stock is set to zero. Not being for sale in
    -- between keeps that from telling waiting customers "back in stock".
    SELECT available INTO v_available FROM public.products WHERE id = v_item.product_id FOR UPDATE;
    UPDATE public.products SET available = false WHERE id = v_item.product_id AND available;
  END IF;

  IF p_new_qty_base = 0 THEN
    v_missing_id := p_item_id;
  ELSE
    -- Round half up per line, as when the order was placed.
    v_line_total := (2 * v_item.unit_price_paise * p_new_qty_base + v_item.price_basis_qty_snapshot)
                      / (2 * v_item.price_basis_qty_snapshot);
    UPDATE public.order_items
    SET qty_base = p_new_qty_base, line_total_paise = v_line_total
    WHERE id = p_item_id;

    INSERT INTO public.order_items (
      order_id, product_id, sku_snapshot, name_snapshot, quantity_type_snapshot, unit_label_snapshot,
      price_basis_qty_snapshot, qty_base, unit_price_paise, line_total_paise
    ) VALUES (
      p_order_id, v_item.product_id, v_item.sku_snapshot, v_item.name_snapshot,
      v_item.quantity_type_snapshot, v_item.unit_label_snapshot, v_item.price_basis_qty_snapshot,
      v_item.qty_base - p_new_qty_base, v_item.unit_price_paise,
      GREATEST(v_item.line_total_paise - v_line_total, 0)
    ) RETURNING id INTO v_missing_id;
  END IF;

  v_result := public.remove_order_item(p_order_id, v_missing_id, p_reason);
  IF v_result ? 'error' THEN
    -- Undoes the writes above; a plain RETURN would keep them.
    RAISE EXCEPTION '%', v_result->>'message';
  END IF;

  IF v_available IS NOT NULL THEN
    PERFORM public.set_out_of_stock(v_item.product_id, 'Short on an order: ' || btrim(p_reason));
    UPDATE public.products SET available = v_available WHERE id = v_item.product_id AND available <> v_available;
  END IF;

  INSERT INTO public.audit_logs (actor_id, action, entity_type, entity_id, before, after, request_id)
  VALUES (
    auth.uid(), 'REDUCE_ORDER_ITEM', 'order_items', p_item_id::text,
    jsonb_build_object('qty_base', v_item.qty_base, 'line_total_paise', v_item.line_total_paise),
    jsonb_build_object('qty_base', p_new_qty_base, 'line_total_paise', v_line_total,
                       'reason', btrim(p_reason), 'removed_item_id', v_missing_id,
                       'out_of_stock', v_available IS NOT NULL),
    current_setting('request.id', true)
  );

  RETURN v_result || jsonb_build_object('qty_base', p_new_qty_base, 'line_total_paise', v_line_total);
END;
$$;

REVOKE ALL ON FUNCTION public.set_out_of_stock(uuid, text) FROM PUBLIC, anon;
GRANT EXECUTE ON FUNCTION public.set_out_of_stock(uuid, text) TO authenticated;
REVOKE ALL ON FUNCTION public.reduce_order_item(uuid, uuid, bigint, text, boolean) FROM PUBLIC, anon;
GRANT EXECUTE ON FUNCTION public.reduce_order_item(uuid, uuid, bigint, text, boolean) TO authenticated;

COMMIT;

NOTIFY pgrst, 'reload schema';
