-- pgTAP 060: modify order items before acceptance.
--
-- Pins:
--   * the owning customer or staff/manager may edit quantities/items while an
--     order is pending_review; others are refused;
--   * edits are blocked once accepted, once an ISSUED bill exists, or when a
--     pending/paid payment is present;
--   * totals and line prices are recomputed server-side via quote_cart (client
--     price fields are ignored);
--   * stock is reconciled through net inventory movements so a later cancel
--     restores the exact shelf quantities, and failed edits leave stock intact;
--   * coupons are preserved when p_coupon_code is NULL, removed with '' or when
--     they no longer fit the edited basket (with a warning), and counters are
--     adjusted without penalising a retained single-use personal coupon;
--   * another customer's personal coupon is dropped with a warning;
--   * free-item gifts are retained, or the coupon and gift are dropped with a
--     warning when the gift selection becomes invalid;
--   * zone provenance and an audit trail are preserved.
--
-- Self-contained; rolls back at the end.

BEGIN;

CREATE EXTENSION IF NOT EXISTS pgtap WITH SCHEMA extensions;
SET LOCAL search_path = public, extensions;

SELECT plan(47);

-- ─── Fixtures ────────────────────────────────────────────────────────────────
DELETE FROM public.service_areas;
DELETE FROM public.delivery_windows;

INSERT INTO auth.users (instance_id, id, aud, role, email, encrypted_password, email_confirmed_at, created_at, updated_at)
VALUES
  ('00000000-0000-0000-0000-000000000000', '60000000-0000-4000-8000-000000000001', 'authenticated', 'authenticated', 'm060-a@test.invalid', 'x', now(), now(), now()),
  ('00000000-0000-0000-0000-000000000000', '60000000-0000-4000-8000-000000000002', 'authenticated', 'authenticated', 'm060-b@test.invalid', 'x', now(), now(), now()),
  ('00000000-0000-0000-0000-000000000000', '60000000-0000-4000-8000-000000000003', 'authenticated', 'authenticated', 'm060-staff@test.invalid', 'x', now(), now(), now()),
  ('00000000-0000-0000-0000-000000000000', '60000000-0000-4000-8000-000000000004', 'authenticated', 'authenticated', 'm060-manager@test.invalid', 'x', now(), now(), now());

INSERT INTO public.profiles (id, role, display_name, is_active)
VALUES
  ('60000000-0000-4000-8000-000000000001', 'customer', 'Q060 Customer A', true),
  ('60000000-0000-4000-8000-000000000002', 'customer', 'Q060 Customer B', true),
  ('60000000-0000-4000-8000-000000000003', 'staff', 'Q060 Staff', true),
  ('60000000-0000-4000-8000-000000000004', 'manager', 'Q060 Manager', true)
ON CONFLICT (id) DO UPDATE SET
  role = EXCLUDED.role, display_name = EXCLUDED.display_name, is_active = true;

INSERT INTO public.products (
  id, sku, name, quantity_type, price_paise, price_basis_qty, unit_label,
  step_qty, min_qty, max_qty, stock_qty, active, available
) VALUES
  ('60000000-0000-4000-8000-0000000000a1', 'Q060-P1', 'Q060 Pack One',
   'PACKED', 10000, 1, 'pack', 1, 1, NULL, 50, true, true),
  ('60000000-0000-4000-8000-0000000000a2', 'Q060-P2', 'Q060 Pack Two',
   'PACKED', 20000, 1, 'pack', 1, 1, NULL, 20, true, true),
  ('60000000-0000-4000-8000-0000000000a3', 'Q060-GIFT', 'Q060 Gift Pack',
   'PACKED', 5000, 1, 'pack', 1, 1, NULL, 30, true, true)
ON CONFLICT (sku) DO UPDATE SET
  stock_qty = EXCLUDED.stock_qty, active = true, available = true,
  price_paise = EXCLUDED.price_paise;

INSERT INTO public.service_areas (kind, value, active)
VALUES ('pincode', '122060', true)
ON CONFLICT (kind, lower(value)) DO UPDATE SET active = true;

UPDATE public.service_areas
SET delivery_fee_paise = NULL,
    delivery_charge_threshold_paise = NULL,
    free_delivery_threshold_paise = NULL
WHERE kind = 'pincode' AND lower(value) = '122060';

INSERT INTO public.service_areas (kind, value, name, active, priority, boundary)
VALUES ('neighbourhood', 'QA060-ZONE', 'QA 060 Zone', true, 10,
        extensions.ST_GeomFromGeoJSON(
          '{"type":"Polygon","coordinates":[[[77.0,12.8],[78.0,12.8],[78.0,13.2],[77.0,13.2],[77.0,12.8]]]}'));

UPDATE public.store_settings
SET store_open = true,
    accept_orders_when_closed = true,
    delivery_fee_paise = 3000,
    delivery_charge_threshold_paise = 100000,
    free_delivery_threshold_paise = NULL,
    mid_tier_fee_paise = NULL,
    max_order_paise = NULL,
    tax_mode = 'none',
    tax_rate_bps = 0,
    online_payment_enabled = false;

INSERT INTO public.coupons (
  code, description, discount_type, discount_value, min_order_paise,
  free_item_product_ids, free_item_qty,
  usage_limit, times_used, active, owner_user_id, source
) VALUES
  ('Q060PUB10', 'Q060 10% off', 'percent_off', 10, 0, '{}', 1, 5, 0, true, NULL, 'manual'),
  ('Q060GIFT', 'Q060 free gift', 'free_item', 0, 0,
   ARRAY['60000000-0000-4000-8000-0000000000a3']::uuid[], 1, NULL, 0, true, NULL, 'manual'),
  ('Q060PERS', 'Q060 A personal', 'rupees_off', 5000, 0, '{}', 1, 1, 0, true,
   '60000000-0000-4000-8000-000000000001', 'scratch_card'),
  ('Q060PERB', 'Q060 B personal', 'rupees_off', 3000, 0, '{}', 1, 1, 0, true,
   '60000000-0000-4000-8000-000000000002', 'scratch_card')
ON CONFLICT (code) DO UPDATE SET
  active = true, times_used = 0, owner_user_id = EXCLUDED.owner_user_id,
  source = EXCLUDED.source, usage_limit = EXCLUDED.usage_limit,
  min_order_paise = EXCLUDED.min_order_paise,
  free_item_product_ids = EXCLUDED.free_item_product_ids,
  free_item_qty = EXCLUDED.free_item_qty;

-- ─── Grants ──────────────────────────────────────────────────────────────────
SELECT ok(
  has_function_privilege('authenticated',
    'public.modify_order_items(uuid,jsonb,text,uuid,text)', 'EXECUTE')
  AND NOT has_function_privilege('anon',
    'public.modify_order_items(uuid,jsonb,text,uuid,text)', 'EXECUTE'),
  'Q60-01 authenticated callers may modify orders; anon cannot execute the RPC');

-- ─── Order 1: placed without a coupon, used for auth/edit/stock checks ───────
SET LOCAL ROLE authenticated;
SET LOCAL request.jwt.claim.sub = '60000000-0000-4000-8000-000000000001';
SET LOCAL request.jwt.claims = '{"sub":"60000000-0000-4000-8000-000000000001","role":"authenticated"}';

SELECT set_config(
  'qa.q60_place1',
  public.place_order(
    jsonb_build_object(
      'items', jsonb_build_array(
        jsonb_build_object('product_id', '60000000-0000-4000-8000-0000000000a1', 'qty_base', 4),
        jsonb_build_object('product_id', '60000000-0000-4000-8000-0000000000a2', 'qty_base', 2)
      ),
      'address', jsonb_build_object(
        'recipient_name', 'Q060 Customer A', 'phone', '9999990060',
        'address_lines', '1 Test Road', 'postal_code', '122060',
        'lat', 12.97, 'lng', 77.59),
      'payment_method', 'cod'
    ),
    'Q060-ORDER-1'
  )::text,
  true
);
SELECT set_config(
  'qa.q60_order1',
  COALESCE(current_setting('qa.q60_place1')::jsonb ->> 'order_id',
           '00000000-0000-0000-0000-000000000000'),
  true
);

-- Customer B cannot touch A's order.
RESET ROLE;
RESET request.jwt.claim.sub;
RESET request.jwt.claims;

SET LOCAL ROLE authenticated;
SET LOCAL request.jwt.claim.sub = '60000000-0000-4000-8000-000000000002';
SET LOCAL request.jwt.claims = '{"sub":"60000000-0000-4000-8000-000000000002","role":"authenticated"}';

SELECT set_config(
  'qa.q60_b_edit',
  public.modify_order_items(
    current_setting('qa.q60_order1')::uuid,
    jsonb_build_array(
      jsonb_build_object('product_id', '60000000-0000-4000-8000-0000000000a1', 'qty_base', 2)
    )
  )::text,
  true
);

SELECT is(
  current_setting('qa.q60_b_edit')::jsonb ->> 'error',
  'FORBIDDEN',
  'Q60-02 another customer cannot modify an order they do not own');

RESET ROLE;
RESET request.jwt.claim.sub;
RESET request.jwt.claims;

-- Owner validation failures.
SET LOCAL ROLE authenticated;
SET LOCAL request.jwt.claim.sub = '60000000-0000-4000-8000-000000000001';
SET LOCAL request.jwt.claims = '{"sub":"60000000-0000-4000-8000-000000000001","role":"authenticated"}';

SELECT is(
  (public.modify_order_items(
    current_setting('qa.q60_order1')::uuid, '[]'::jsonb) ->> 'error'),
  'EMPTY_CART',
  'Q60-03 an empty item list is rejected');

SELECT is(
  (public.modify_order_items(
    current_setting('qa.q60_order1')::uuid,
    jsonb_build_array(
      jsonb_build_object('product_id', '60000000-0000-4000-8000-0000000000a1', 'qty_base', 1),
      jsonb_build_object('product_id', '60000000-0000-4000-8000-0000000000a1', 'qty_base', 2)
    )
  ) ->> 'error'),
  'DUPLICATE_ITEM',
  'Q60-04 duplicate products are rejected');

SELECT is(
  (public.modify_order_items(
    current_setting('qa.q60_order1')::uuid,
    jsonb_build_array(
      jsonb_build_object('product_id', '60000000-0000-4000-8000-0000000000a1', 'qty_base', 'abc')
    )
  ) ->> 'error'),
  'QTY_INVALID',
  'Q60-05 non-integer quantities are rejected');

SELECT is(
  (public.modify_order_items(
    current_setting('qa.q60_order1')::uuid,
    jsonb_build_array(
      jsonb_build_object('product_id', '60000000-0000-4000-8000-00000000ffff', 'qty_base', 1)
    )
  ) ->> 'error'),
  'PRODUCT_UNAVAILABLE',
  'Q60-06 an unknown product is rejected');

SELECT set_config(
  'qa.q60_insufficient',
  public.modify_order_items(
    current_setting('qa.q60_order1')::uuid,
    jsonb_build_array(
      jsonb_build_object('product_id', '60000000-0000-4000-8000-0000000000a1', 'qty_base', 100)
    )
  )::text,
  true
);

SELECT is(
  current_setting('qa.q60_insufficient')::jsonb ->> 'error',
  'INSUFFICIENT_STOCK',
  'Q60-07 modifying beyond available stock fails');

RESET ROLE;
RESET request.jwt.claim.sub;
RESET request.jwt.claims;

SELECT is(
  (SELECT stock_qty FROM public.products WHERE id = '60000000-0000-4000-8000-0000000000a1'),
  46::bigint,
  'Q60-08 a failed edit rolls back the temporary stock restoration');

SELECT ok(
  (SELECT item_subtotal_paise = 80000 AND grand_total_paise = 83000
          AND coupon_code IS NULL AND status = 'pending_review'
     FROM public.orders WHERE id = current_setting('qa.q60_order1')::uuid),
  'Q60-09 a failed edit leaves the order unchanged');

-- Owner succeeds; client-supplied price fields are ignored.
SET LOCAL ROLE authenticated;
SET LOCAL request.jwt.claim.sub = '60000000-0000-4000-8000-000000000001';
SET LOCAL request.jwt.claims = '{"sub":"60000000-0000-4000-8000-000000000001","role":"authenticated"}';

SELECT set_config(
  'qa.q60_customer_edit',
  public.modify_order_items(
    current_setting('qa.q60_order1')::uuid,
    jsonb_build_array(
      jsonb_build_object(
        'product_id', '60000000-0000-4000-8000-0000000000a1',
        'qty_base', 2, 'unit_price_paise', 1, 'line_total_paise', 1),
      jsonb_build_object(
        'product_id', '60000000-0000-4000-8000-0000000000a2',
        'qty_base', 3, 'unit_price_paise', 1, 'line_total_paise', 1)
    )
  )::text,
  true
);

SELECT ok(
  (current_setting('qa.q60_customer_edit')::jsonb ->> 'success')::boolean
  AND (current_setting('qa.q60_customer_edit')::jsonb ->> 'item_subtotal_paise')::bigint = 80000
  AND (current_setting('qa.q60_customer_edit')::jsonb ->> 'discount_paise')::bigint = 0
  AND (current_setting('qa.q60_customer_edit')::jsonb ->> 'delivery_fee_paise')::bigint = 3000
  AND (current_setting('qa.q60_customer_edit')::jsonb ->> 'grand_total_paise')::bigint = 83000,
  'Q60-10 the owning customer can modify their pending order with server-computed totals');

SELECT ok(
  (SELECT count(*) = 2
          AND max(CASE WHEN product_id = '60000000-0000-4000-8000-0000000000a1'
                       THEN qty_base END) = 2
          AND max(CASE WHEN product_id = '60000000-0000-4000-8000-0000000000a2'
                       THEN qty_base END) = 3
          AND bool_and(unit_price_paise IN (10000, 20000))
     FROM public.order_items
    WHERE order_id = current_setting('qa.q60_order1')::uuid AND removed_at IS NULL),
  'Q60-11 client-supplied prices are ignored and existing rows are updated');

RESET ROLE;
RESET request.jwt.claim.sub;
RESET request.jwt.claims;

SELECT ok(
  (SELECT stock_qty FROM public.products WHERE id = '60000000-0000-4000-8000-0000000000a1') = 48
  AND (SELECT stock_qty FROM public.products WHERE id = '60000000-0000-4000-8000-0000000000a2') = 17,
  'Q60-12 the edit reconciles reserved stock (P1 48, P2 17)');

SELECT ok(
  (SELECT COALESCE(sum(delta_qty), 0) FROM public.inventory_movements
    WHERE reference_type = 'order'
      AND reference_id = current_setting('qa.q60_order1')::uuid
      AND product_id = '60000000-0000-4000-8000-0000000000a1'
      AND reason IN ('order_placed', 'item_removed')) = -2
  AND (SELECT COALESCE(sum(delta_qty), 0) FROM public.inventory_movements
        WHERE reference_type = 'order'
          AND reference_id = current_setting('qa.q60_order1')::uuid
          AND product_id = '60000000-0000-4000-8000-0000000000a2'
          AND reason IN ('order_placed', 'item_removed')) = -3,
  'Q60-13 net inventory movements match the new active quantities');

SELECT is(
  (SELECT count(*)::int FROM public.order_items
    WHERE order_id = current_setting('qa.q60_order1')::uuid),
  2,
  'Q60-14 existing order item rows are reused rather than duplicated');

-- Staff can edit the customer's order too; reason is stored and P2 removed.
SET LOCAL ROLE authenticated;
SET LOCAL request.jwt.claim.sub = '60000000-0000-4000-8000-000000000003';
SET LOCAL request.jwt.claims = '{"sub":"60000000-0000-4000-8000-000000000003","role":"authenticated"}';

SELECT set_config(
  'qa.q60_staff_edit',
  public.modify_order_items(
    current_setting('qa.q60_order1')::uuid,
    jsonb_build_array(
      jsonb_build_object('product_id', '60000000-0000-4000-8000-0000000000a1', 'qty_base', 1),
      jsonb_build_object('product_id', '60000000-0000-4000-8000-0000000000a3', 'qty_base', 2)
    ),
    NULL, NULL, 'Staff edit QA060'
  )::text,
  true
);

SELECT ok(
  (current_setting('qa.q60_staff_edit')::jsonb ->> 'success')::boolean
  AND (current_setting('qa.q60_staff_edit')::jsonb ->> 'item_subtotal_paise')::bigint = 20000
  AND (current_setting('qa.q60_staff_edit')::jsonb ->> 'delivery_fee_paise')::bigint = 3000
  AND (current_setting('qa.q60_staff_edit')::jsonb ->> 'grand_total_paise')::bigint = 23000,
  'Q60-15 staff can modify a pending order and totals are recomputed');

SELECT ok(
  (SELECT count(*) = 2
          AND sum(CASE WHEN product_id = '60000000-0000-4000-8000-0000000000a1'
                       THEN qty_base ELSE 0 END) = 1
          AND sum(CASE WHEN product_id = '60000000-0000-4000-8000-0000000000a3'
                       THEN qty_base ELSE 0 END) = 2
     FROM public.order_items
    WHERE order_id = current_setting('qa.q60_order1')::uuid AND removed_at IS NULL),
  'Q60-16 staff edit leaves P1 qty 1 and adds G qty 2');

SELECT ok(
  (SELECT removed_at IS NOT NULL AND removed_reason = 'Staff edit QA060'
     FROM public.order_items
    WHERE order_id = current_setting('qa.q60_order1')::uuid
      AND product_id = '60000000-0000-4000-8000-0000000000a2')
  AND (SELECT count(*) = 3 FROM public.order_items
        WHERE order_id = current_setting('qa.q60_order1')::uuid),
  'Q60-17 the dropped product row is marked removed with the staff reason');

RESET ROLE;
RESET request.jwt.claim.sub;
RESET request.jwt.claims;

SELECT ok(
  (SELECT stock_qty FROM public.products WHERE id = '60000000-0000-4000-8000-0000000000a1') = 49
  AND (SELECT stock_qty FROM public.products WHERE id = '60000000-0000-4000-8000-0000000000a2') = 20
  AND (SELECT stock_qty FROM public.products WHERE id = '60000000-0000-4000-8000-0000000000a3') = 28,
  'Q60-18 staff edit reconciles stock (P1 49, P2 20, G 28)');

SELECT ok(
  (SELECT fee_breakdown->>'zone_label' = 'QA 060 Zone'
          AND (fee_breakdown->>'zone_priority')::int = 10
          AND fee_breakdown->>'zone_id' = (
            SELECT id::text FROM public.service_areas WHERE value = 'QA060-ZONE'
          )
          AND fee_breakdown->>'eligible_subtotal_paise' = '20000'
     FROM public.orders WHERE id = current_setting('qa.q60_order1')::uuid),
  'Q60-19 zone provenance is preserved across modifications');

SELECT ok(
  (SELECT count(*) = 2
          AND bool_and(before ? 'items' AND after ? 'items' AND after ? 'reason')
          AND bool_or(actor_id = '60000000-0000-4000-8000-000000000001'
                      AND after->>'actor_role' = 'customer'
                      AND after->>'reason' = 'Order modified')
          AND bool_or(actor_id = '60000000-0000-4000-8000-000000000003'
                      AND after->>'actor_role' = 'staff'
                      AND after->>'reason' = 'Staff edit QA060')
     FROM public.audit_logs
    WHERE action = 'MODIFY_ORDER_ITEMS'
      AND entity_id = current_setting('qa.q60_order1')),
  'Q60-20 both modifications wrote before/after audit events with actor role');

-- ─── Order 2: coupon preservation, removal, replacement and warnings ─────────
SET LOCAL ROLE authenticated;
SET LOCAL request.jwt.claim.sub = '60000000-0000-4000-8000-000000000001';
SET LOCAL request.jwt.claims = '{"sub":"60000000-0000-4000-8000-000000000001","role":"authenticated"}';

SELECT set_config(
  'qa.q60_place2',
  public.place_order(
    jsonb_build_object(
      'items', jsonb_build_array(
        jsonb_build_object('product_id', '60000000-0000-4000-8000-0000000000a1', 'qty_base', 2)
      ),
      'address', jsonb_build_object(
        'recipient_name', 'Q060 Customer A', 'phone', '9999990060',
        'address_lines', '1 Test Road', 'postal_code', '122060',
        'lat', 12.97, 'lng', 77.59),
      'payment_method', 'cod',
      'coupon_code', 'Q060PUB10'
    ),
    'Q060-ORDER-2'
  )::text,
  true
);
SELECT set_config(
  'qa.q60_order2',
  COALESCE(current_setting('qa.q60_place2')::jsonb ->> 'order_id',
           '00000000-0000-0000-0000-000000000000'),
  true
);

RESET ROLE;
RESET request.jwt.claim.sub;
RESET request.jwt.claims;

SELECT ok(
  (SELECT coupon_code = 'Q060PUB10' AND coupon_id IS NOT NULL
          AND item_subtotal_paise = 20000 AND discount_paise = 2000
          AND grand_total_paise = 21000
     FROM public.orders WHERE id = current_setting('qa.q60_order2')::uuid)
  AND (SELECT times_used = 1 FROM public.coupons WHERE code = 'Q060PUB10'),
  'Q60-21 order 2 starts with the 10% coupon applied and counted once');

SET LOCAL ROLE authenticated;
SET LOCAL request.jwt.claim.sub = '60000000-0000-4000-8000-000000000001';
SET LOCAL request.jwt.claims = '{"sub":"60000000-0000-4000-8000-000000000001","role":"authenticated"}';

-- NULL p_coupon_code preserves the coupon.
SELECT set_config(
  'qa.q60_keep_coupon',
  public.modify_order_items(
    current_setting('qa.q60_order2')::uuid,
    jsonb_build_array(
      jsonb_build_object('product_id', '60000000-0000-4000-8000-0000000000a1', 'qty_base', 3)
    )
  )::text,
  true
);

SELECT ok(
  (current_setting('qa.q60_keep_coupon')::jsonb ->> 'success')::boolean
  AND current_setting('qa.q60_keep_coupon')::jsonb ->> 'coupon_code' = 'Q060PUB10'
  AND current_setting('qa.q60_keep_coupon')::jsonb -> 'warning' = 'null'::jsonb
  AND (current_setting('qa.q60_keep_coupon')::jsonb ->> 'discount_paise')::bigint = 3000
  AND (current_setting('qa.q60_keep_coupon')::jsonb ->> 'grand_total_paise')::bigint = 30000,
  'Q60-22 NULL coupon code preserves the coupon and recomputes its discount');

RESET ROLE;
RESET request.jwt.claim.sub;
RESET request.jwt.claims;

SELECT ok(
  (SELECT times_used = 1 FROM public.coupons WHERE code = 'Q060PUB10')
  AND (SELECT stock_qty FROM public.products WHERE id = '60000000-0000-4000-8000-0000000000a1') = 46,
  'Q60-23 preserving the coupon leaves its counter stable and stock at 46');

-- '' removes the coupon explicitly.
SET LOCAL ROLE authenticated;
SET LOCAL request.jwt.claim.sub = '60000000-0000-4000-8000-000000000001';
SET LOCAL request.jwt.claims = '{"sub":"60000000-0000-4000-8000-000000000001","role":"authenticated"}';

SELECT set_config(
  'qa.q60_remove_coupon',
  public.modify_order_items(
    current_setting('qa.q60_order2')::uuid,
    jsonb_build_array(
      jsonb_build_object('product_id', '60000000-0000-4000-8000-0000000000a1', 'qty_base', 3)
    ),
    ''
  )::text,
  true
);

RESET ROLE;
RESET request.jwt.claim.sub;
RESET request.jwt.claims;

SELECT ok(
  (current_setting('qa.q60_remove_coupon')::jsonb ->> 'success')::boolean
  AND current_setting('qa.q60_remove_coupon')::jsonb -> 'coupon_code' = 'null'::jsonb
  AND (current_setting('qa.q60_remove_coupon')::jsonb ->> 'discount_paise')::bigint = 0
  AND (current_setting('qa.q60_remove_coupon')::jsonb ->> 'grand_total_paise')::bigint = 33000
  AND (SELECT coupon_code IS NULL AND coupon_id IS NULL
         FROM public.orders WHERE id = current_setting('qa.q60_order2')::uuid)
  AND (SELECT times_used = 0 FROM public.coupons WHERE code = 'Q060PUB10'),
  'Q60-24 an empty coupon code removes the coupon and adjusts its counter');

-- Adding the coupon back.
SET LOCAL ROLE authenticated;
SET LOCAL request.jwt.claim.sub = '60000000-0000-4000-8000-000000000001';
SET LOCAL request.jwt.claims = '{"sub":"60000000-0000-4000-8000-000000000001","role":"authenticated"}';

SELECT set_config(
  'qa.q60_add_coupon',
  public.modify_order_items(
    current_setting('qa.q60_order2')::uuid,
    jsonb_build_array(
      jsonb_build_object('product_id', '60000000-0000-4000-8000-0000000000a1', 'qty_base', 3)
    ),
    'Q060PUB10'
  )::text,
  true
);

RESET ROLE;
RESET request.jwt.claim.sub;
RESET request.jwt.claims;

SELECT ok(
  (current_setting('qa.q60_add_coupon')::jsonb ->> 'success')::boolean
  AND current_setting('qa.q60_add_coupon')::jsonb ->> 'coupon_code' = 'Q060PUB10'
  AND (current_setting('qa.q60_add_coupon')::jsonb ->> 'discount_paise')::bigint = 3000
  AND (current_setting('qa.q60_add_coupon')::jsonb ->> 'grand_total_paise')::bigint = 30000
  AND (SELECT times_used = 1 FROM public.coupons WHERE code = 'Q060PUB10'),
  'Q60-25 passing a coupon code adds it and increments its counter');

-- Replacing with an invalid code drops the existing coupon with a warning.
SET LOCAL ROLE authenticated;
SET LOCAL request.jwt.claim.sub = '60000000-0000-4000-8000-000000000001';
SET LOCAL request.jwt.claims = '{"sub":"60000000-0000-4000-8000-000000000001","role":"authenticated"}';

SELECT set_config(
  'qa.q60_bad_coupon',
  public.modify_order_items(
    current_setting('qa.q60_order2')::uuid,
    jsonb_build_array(
      jsonb_build_object('product_id', '60000000-0000-4000-8000-0000000000a1', 'qty_base', 3)
    ),
    'NOSUCH99'
  )::text,
  true
);

RESET ROLE;
RESET request.jwt.claim.sub;
RESET request.jwt.claims;

SELECT ok(
  (current_setting('qa.q60_bad_coupon')::jsonb ->> 'success')::boolean
  AND current_setting('qa.q60_bad_coupon')::jsonb ->> 'warning' = 'Coupon code not found.'
  AND current_setting('qa.q60_bad_coupon')::jsonb -> 'coupon_code' = 'null'::jsonb
  AND (current_setting('qa.q60_bad_coupon')::jsonb ->> 'grand_total_paise')::bigint = 33000
  AND (SELECT times_used = 0 FROM public.coupons WHERE code = 'Q060PUB10'),
  'Q60-26 an invalid replacement coupon is dropped with a warning and clears the old coupon');

-- Raise the coupon minimum; applying it below the minimum is dropped with warning.
UPDATE public.coupons SET min_order_paise = 15000 WHERE code = 'Q060PUB10';

SET LOCAL ROLE authenticated;
SET LOCAL request.jwt.claim.sub = '60000000-0000-4000-8000-000000000001';
SET LOCAL request.jwt.claims = '{"sub":"60000000-0000-4000-8000-000000000001","role":"authenticated"}';

SELECT set_config(
  'qa.q60_reapply',
  public.modify_order_items(
    current_setting('qa.q60_order2')::uuid,
    jsonb_build_array(
      jsonb_build_object('product_id', '60000000-0000-4000-8000-0000000000a1', 'qty_base', 2)
    ),
    'Q060PUB10'
  )::text,
  true
);

SELECT ok(
  (current_setting('qa.q60_reapply')::jsonb ->> 'success')::boolean
  AND current_setting('qa.q60_reapply')::jsonb ->> 'coupon_code' = 'Q060PUB10'
  AND (current_setting('qa.q60_reapply')::jsonb ->> 'warning') IS NULL
  AND (current_setting('qa.q60_reapply')::jsonb ->> 'discount_paise')::bigint = 2000
  AND (current_setting('qa.q60_reapply')::jsonb ->> 'grand_total_paise')::bigint = 21000,
  'Q60-27 a valid coupon above its minimum applies normally');

-- Dropping the basket below the minimum auto-drops the coupon with a warning.
SELECT set_config(
  'qa.q60_min_drop',
  public.modify_order_items(
    current_setting('qa.q60_order2')::uuid,
    jsonb_build_array(
      jsonb_build_object('product_id', '60000000-0000-4000-8000-0000000000a1', 'qty_base', 1)
    ),
    NULL
  )::text,
  true
);

RESET ROLE;
RESET request.jwt.claim.sub;
RESET request.jwt.claims;

SELECT ok(
  (current_setting('qa.q60_min_drop')::jsonb ->> 'success')::boolean
  AND (current_setting('qa.q60_min_drop')::jsonb ->> 'warning') LIKE 'Minimum order%'
  AND current_setting('qa.q60_min_drop')::jsonb -> 'coupon_code' = 'null'::jsonb
  AND (current_setting('qa.q60_min_drop')::jsonb ->> 'discount_paise')::bigint = 0
  AND (current_setting('qa.q60_min_drop')::jsonb ->> 'grand_total_paise')::bigint = 13000
  AND (SELECT times_used = 0 FROM public.coupons WHERE code = 'Q060PUB10'),
  'Q60-28 a retained coupon that no longer meets its minimum is dropped with a warning');

SET LOCAL ROLE authenticated;
SET LOCAL request.jwt.claim.sub = '60000000-0000-4000-8000-000000000001';
SET LOCAL request.jwt.claims = '{"sub":"60000000-0000-4000-8000-000000000001","role":"authenticated"}';

SELECT set_config(
  'qa.q60_min_add',
  public.modify_order_items(
    current_setting('qa.q60_order2')::uuid,
    jsonb_build_array(
      jsonb_build_object('product_id', '60000000-0000-4000-8000-0000000000a1', 'qty_base', 1)
    ),
    'Q060PUB10'
  )::text,
  true
);

SELECT ok(
  (current_setting('qa.q60_min_add')::jsonb ->> 'success')::boolean
  AND (current_setting('qa.q60_min_add')::jsonb ->> 'warning') LIKE 'Minimum order%'
  AND current_setting('qa.q60_min_add')::jsonb -> 'coupon_code' = 'null'::jsonb
  AND (current_setting('qa.q60_min_add')::jsonb ->> 'discount_paise')::bigint = 0,
  'Q60-29 adding a coupon below its minimum is dropped with a warning');

RESET ROLE;
RESET request.jwt.claim.sub;
RESET request.jwt.claims;

SELECT ok(
  (SELECT grand_total_paise = 13000 FROM public.orders
    WHERE id = current_setting('qa.q60_order2')::uuid)
  AND (SELECT stock_qty FROM public.products WHERE id = '60000000-0000-4000-8000-0000000000a1') = 48,
  'Q60-30 order 2 ends with no coupon, correct total and P1 stock 48');

-- ─── Order 3: personal single-use coupon retention and ownership ─────────────
SET LOCAL ROLE authenticated;
SET LOCAL request.jwt.claim.sub = '60000000-0000-4000-8000-000000000001';
SET LOCAL request.jwt.claims = '{"sub":"60000000-0000-4000-8000-000000000001","role":"authenticated"}';

SELECT set_config(
  'qa.q60_place3',
  public.place_order(
    jsonb_build_object(
      'items', jsonb_build_array(
        jsonb_build_object('product_id', '60000000-0000-4000-8000-0000000000a1', 'qty_base', 1)
      ),
      'address', jsonb_build_object(
        'recipient_name', 'Q060 Customer A', 'phone', '9999990060',
        'address_lines', '1 Test Road', 'postal_code', '122060',
        'lat', 12.97, 'lng', 77.59),
      'payment_method', 'cod',
      'coupon_code', 'Q060PERS'
    ),
    'Q060-ORDER-3'
  )::text,
  true
);
SELECT set_config(
  'qa.q60_order3',
  COALESCE(current_setting('qa.q60_place3')::jsonb ->> 'order_id',
           '00000000-0000-0000-0000-000000000000'),
  true
);

RESET ROLE;
RESET request.jwt.claim.sub;
RESET request.jwt.claims;

SELECT ok(
  (SELECT coupon_code = 'Q060PERS' AND item_subtotal_paise = 10000
          AND discount_paise = 5000 AND grand_total_paise = 8000
     FROM public.orders WHERE id = current_setting('qa.q60_order3')::uuid)
  AND (SELECT times_used = 1 FROM public.coupons WHERE code = 'Q060PERS')
  AND (SELECT stock_qty FROM public.products WHERE id = '60000000-0000-4000-8000-0000000000a1') = 47,
  'Q60-31 order 3 starts with A''s single-use personal coupon applied');

-- Retaining the single-use personal coupon while changing qty must work.
SET LOCAL ROLE authenticated;
SET LOCAL request.jwt.claim.sub = '60000000-0000-4000-8000-000000000001';
SET LOCAL request.jwt.claims = '{"sub":"60000000-0000-4000-8000-000000000001","role":"authenticated"}';

SELECT set_config(
  'qa.q60_keep_personal',
  public.modify_order_items(
    current_setting('qa.q60_order3')::uuid,
    jsonb_build_array(
      jsonb_build_object('product_id', '60000000-0000-4000-8000-0000000000a1', 'qty_base', 2)
    )
  )::text,
  true
);

RESET ROLE;
RESET request.jwt.claim.sub;
RESET request.jwt.claims;

SELECT ok(
  (current_setting('qa.q60_keep_personal')::jsonb ->> 'success')::boolean
  AND current_setting('qa.q60_keep_personal')::jsonb ->> 'coupon_code' = 'Q060PERS'
  AND current_setting('qa.q60_keep_personal')::jsonb -> 'warning' = 'null'::jsonb
  AND (current_setting('qa.q60_keep_personal')::jsonb ->> 'discount_paise')::bigint = 5000
  AND (current_setting('qa.q60_keep_personal')::jsonb ->> 'grand_total_paise')::bigint = 18000
  AND (SELECT times_used = 1 FROM public.coupons WHERE code = 'Q060PERS'),
  'Q60-32 retaining a single-use personal coupon on edit keeps it applied and counted once');

SELECT is(
  (SELECT stock_qty FROM public.products WHERE id = '60000000-0000-4000-8000-0000000000a1'),
  46::bigint,
  'Q60-33 stock after the personal-coupon edit is P1 46');

-- Staff may keep the customer's own personal coupon via the preview path.
SET LOCAL ROLE authenticated;
SET LOCAL request.jwt.claim.sub = '60000000-0000-4000-8000-000000000003';
SET LOCAL request.jwt.claims = '{"sub":"60000000-0000-4000-8000-000000000003","role":"authenticated"}';

SELECT set_config(
  'qa.q60_staff_personal',
  public.modify_order_items(
    current_setting('qa.q60_order3')::uuid,
    jsonb_build_array(
      jsonb_build_object('product_id', '60000000-0000-4000-8000-0000000000a1', 'qty_base', 3)
    ),
    'Q060PERS', NULL, 'QA staff keeps personal coupon'
  )::text,
  true
);

SELECT ok(
  (current_setting('qa.q60_staff_personal')::jsonb ->> 'success')::boolean
  AND current_setting('qa.q60_staff_personal')::jsonb ->> 'coupon_code' = 'Q060PERS'
  AND (current_setting('qa.q60_staff_personal')::jsonb ->> 'warning') IS NULL
  AND (current_setting('qa.q60_staff_personal')::jsonb ->> 'grand_total_paise')::bigint = 28000,
  'Q60-34 staff can retain the order customer''s own personal coupon while editing');

RESET ROLE;
RESET request.jwt.claim.sub;
RESET request.jwt.claims;

SELECT ok(
  (SELECT stock_qty FROM public.products WHERE id = '60000000-0000-4000-8000-0000000000a1') = 45
  AND (SELECT times_used = 1 FROM public.coupons WHERE code = 'Q060PERS'),
  'Q60-35 stock is P1 45 and the personal coupon counter stays at 1');

-- Another customer's personal coupon is dropped with a warning.
SET LOCAL ROLE authenticated;
SET LOCAL request.jwt.claim.sub = '60000000-0000-4000-8000-000000000001';
SET LOCAL request.jwt.claims = '{"sub":"60000000-0000-4000-8000-000000000001","role":"authenticated"}';

SELECT set_config(
  'qa.q60_other_personal',
  public.modify_order_items(
    current_setting('qa.q60_order3')::uuid,
    jsonb_build_array(
      jsonb_build_object('product_id', '60000000-0000-4000-8000-0000000000a1', 'qty_base', 3)
    ),
    'Q060PERB'
  )::text,
  true
);

RESET ROLE;
RESET request.jwt.claim.sub;
RESET request.jwt.claims;

SELECT ok(
  (current_setting('qa.q60_other_personal')::jsonb ->> 'success')::boolean
  AND (current_setting('qa.q60_other_personal')::jsonb ->> 'warning')
      = 'This coupon is not available for this order and was removed.'
  AND current_setting('qa.q60_other_personal')::jsonb -> 'coupon_code' = 'null'::jsonb
  AND (current_setting('qa.q60_other_personal')::jsonb ->> 'grand_total_paise')::bigint = 33000
  AND (SELECT times_used = 0 FROM public.coupons WHERE code = 'Q060PERB')
  AND (SELECT times_used = 0 FROM public.coupons WHERE code = 'Q060PERS'),
  'Q60-36 another customer''s personal coupon is dropped with a warning and counters stay honest');

-- ─── Order 4: free-item gift preservation and invalid-gift fallback ──────────
SET LOCAL ROLE authenticated;
SET LOCAL request.jwt.claim.sub = '60000000-0000-4000-8000-000000000001';
SET LOCAL request.jwt.claims = '{"sub":"60000000-0000-4000-8000-000000000001","role":"authenticated"}';

SELECT set_config(
  'qa.q60_place4',
  public.place_order(
    jsonb_build_object(
      'items', jsonb_build_array(
        jsonb_build_object('product_id', '60000000-0000-4000-8000-0000000000a1', 'qty_base', 1)
      ),
      'address', jsonb_build_object(
        'recipient_name', 'Q060 Customer A', 'phone', '9999990060',
        'address_lines', '1 Test Road', 'postal_code', '122060',
        'lat', 12.97, 'lng', 77.59),
      'payment_method', 'cod',
      'coupon_code', 'Q060GIFT',
      'free_item_product_id', '60000000-0000-4000-8000-0000000000a3'
    ),
    'Q060-ORDER-4'
  )::text,
  true
);
SELECT set_config(
  'qa.q60_order4',
  COALESCE(current_setting('qa.q60_place4')::jsonb ->> 'order_id',
           '00000000-0000-0000-0000-000000000000'),
  true
);

RESET ROLE;
RESET request.jwt.claim.sub;
RESET request.jwt.claims;

SELECT ok(
  (SELECT coupon_code = 'Q060GIFT' AND item_subtotal_paise = 10000
          AND discount_paise = 0 AND grand_total_paise = 13000
     FROM public.orders WHERE id = current_setting('qa.q60_order4')::uuid)
  AND (SELECT count(*) = 1 FROM public.order_items
        WHERE order_id = current_setting('qa.q60_order4')::uuid
          AND product_id = '60000000-0000-4000-8000-0000000000a3'
          AND is_free_item AND qty_base = 1 AND removed_at IS NULL)
  AND (SELECT stock_qty FROM public.products WHERE id = '60000000-0000-4000-8000-0000000000a1') = 44
  AND (SELECT stock_qty FROM public.products WHERE id = '60000000-0000-4000-8000-0000000000a3') = 27,
  'Q60-37 order 4 starts with the free gift row reserved and stock decremented');

-- Keep the free-item coupon/gift while changing paid qty.
SET LOCAL ROLE authenticated;
SET LOCAL request.jwt.claim.sub = '60000000-0000-4000-8000-000000000001';
SET LOCAL request.jwt.claims = '{"sub":"60000000-0000-4000-8000-000000000001","role":"authenticated"}';

SELECT set_config(
  'qa.q60_keep_gift',
  public.modify_order_items(
    current_setting('qa.q60_order4')::uuid,
    jsonb_build_array(
      jsonb_build_object('product_id', '60000000-0000-4000-8000-0000000000a1', 'qty_base', 2)
    )
  )::text,
  true
);

RESET ROLE;
RESET request.jwt.claim.sub;
RESET request.jwt.claims;

SELECT ok(
  (current_setting('qa.q60_keep_gift')::jsonb ->> 'success')::boolean
  AND current_setting('qa.q60_keep_gift')::jsonb ->> 'coupon_code' = 'Q060GIFT'
  AND current_setting('qa.q60_keep_gift')::jsonb -> 'warning' = 'null'::jsonb
  AND (current_setting('qa.q60_keep_gift')::jsonb ->> 'item_subtotal_paise')::bigint = 20000
  AND (current_setting('qa.q60_keep_gift')::jsonb ->> 'grand_total_paise')::bigint = 23000
  AND (SELECT count(*) = 1 FROM public.order_items
        WHERE order_id = current_setting('qa.q60_order4')::uuid
          AND product_id = '60000000-0000-4000-8000-0000000000a3'
          AND is_free_item AND qty_base = 1 AND removed_at IS NULL)
  AND (SELECT stock_qty FROM public.products WHERE id = '60000000-0000-4000-8000-0000000000a1') = 43
  AND (SELECT stock_qty FROM public.products WHERE id = '60000000-0000-4000-8000-0000000000a3') = 27,
  'Q60-38 NULL gift preserves the free-item coupon, gift row and totals');

-- An invalid gift choice drops the coupon with a warning and returns the gift stock.
SET LOCAL ROLE authenticated;
SET LOCAL request.jwt.claim.sub = '60000000-0000-4000-8000-000000000001';
SET LOCAL request.jwt.claims = '{"sub":"60000000-0000-4000-8000-000000000001","role":"authenticated"}';

SELECT set_config(
  'qa.q60_bad_gift',
  public.modify_order_items(
    current_setting('qa.q60_order4')::uuid,
    jsonb_build_array(
      jsonb_build_object('product_id', '60000000-0000-4000-8000-0000000000a1', 'qty_base', 2)
    ),
    NULL,
    '60000000-0000-4000-8000-0000000000a2'
  )::text,
  true
);

RESET ROLE;
RESET request.jwt.claim.sub;
RESET request.jwt.claims;

SELECT ok(
  (current_setting('qa.q60_bad_gift')::jsonb ->> 'success')::boolean
  AND (current_setting('qa.q60_bad_gift')::jsonb ->> 'warning') LIKE 'That free item%'
  AND current_setting('qa.q60_bad_gift')::jsonb -> 'coupon_code' = 'null'::jsonb
  AND (current_setting('qa.q60_bad_gift')::jsonb ->> 'grand_total_paise')::bigint = 23000
  AND (SELECT removed_at IS NOT NULL FROM public.order_items
        WHERE order_id = current_setting('qa.q60_order4')::uuid
          AND product_id = '60000000-0000-4000-8000-0000000000a3')
  AND (SELECT count(*) = 1 FROM public.order_items
        WHERE order_id = current_setting('qa.q60_order4')::uuid AND removed_at IS NULL)
  AND (SELECT stock_qty FROM public.products WHERE id = '60000000-0000-4000-8000-0000000000a3') = 28
  AND (SELECT times_used = 0 FROM public.coupons WHERE code = 'Q060GIFT'),
  'Q60-39 an invalid gift selection drops the coupon with a warning and restores gift stock');

-- ─── Blocked states ──────────────────────────────────────────────────────────
UPDATE public.orders SET payment_status = 'paid'
WHERE id = current_setting('qa.q60_order1')::uuid;

SET LOCAL ROLE authenticated;
SET LOCAL request.jwt.claim.sub = '60000000-0000-4000-8000-000000000001';
SET LOCAL request.jwt.claims = '{"sub":"60000000-0000-4000-8000-000000000001","role":"authenticated"}';

SELECT is(
  (public.modify_order_items(
    current_setting('qa.q60_order1')::uuid,
    jsonb_build_array(
      jsonb_build_object('product_id', '60000000-0000-4000-8000-0000000000a1', 'qty_base', 1)
    )
  ) ->> 'error'),
  'PAYMENT_IN_PROGRESS',
  'Q60-40 a paid order cannot be modified');

RESET ROLE;
RESET request.jwt.claim.sub;
RESET request.jwt.claims;

UPDATE public.orders SET payment_status = 'unpaid'
WHERE id = current_setting('qa.q60_order1')::uuid;

INSERT INTO public.payments (order_id, provider, amount_paise, status)
VALUES (current_setting('qa.q60_order1')::uuid, 'qa060', 100, 'pending');

SET LOCAL ROLE authenticated;
SET LOCAL request.jwt.claim.sub = '60000000-0000-4000-8000-000000000001';
SET LOCAL request.jwt.claims = '{"sub":"60000000-0000-4000-8000-000000000001","role":"authenticated"}';

SELECT is(
  (public.modify_order_items(
    current_setting('qa.q60_order1')::uuid,
    jsonb_build_array(
      jsonb_build_object('product_id', '60000000-0000-4000-8000-0000000000a1', 'qty_base', 1)
    )
  ) ->> 'error'),
  'PAYMENT_IN_PROGRESS',
  'Q60-41 a pending payment row blocks modification');

RESET ROLE;
RESET request.jwt.claim.sub;
RESET request.jwt.claims;

DELETE FROM public.payments
WHERE order_id = current_setting('qa.q60_order1')::uuid AND provider = 'qa060';

INSERT INTO public.bills (order_id, bill_number, source)
VALUES (current_setting('qa.q60_order1')::uuid, 'QA060-BILL-1', 'ORDER');

SET LOCAL ROLE authenticated;
SET LOCAL request.jwt.claim.sub = '60000000-0000-4000-8000-000000000001';
SET LOCAL request.jwt.claims = '{"sub":"60000000-0000-4000-8000-000000000001","role":"authenticated"}';

SELECT is(
  (public.modify_order_items(
    current_setting('qa.q60_order1')::uuid,
    jsonb_build_array(
      jsonb_build_object('product_id', '60000000-0000-4000-8000-0000000000a1', 'qty_base', 1)
    )
  ) ->> 'error'),
  'BILL_ISSUED',
  'Q60-42 an order with an issued bill cannot be modified');

RESET ROLE;
RESET request.jwt.claim.sub;
RESET request.jwt.claims;

DELETE FROM public.bills WHERE bill_number = 'QA060-BILL-1';

UPDATE public.orders SET status = 'accepted'
WHERE id = current_setting('qa.q60_order1')::uuid;

SET LOCAL ROLE authenticated;
SET LOCAL request.jwt.claim.sub = '60000000-0000-4000-8000-000000000001';
SET LOCAL request.jwt.claims = '{"sub":"60000000-0000-4000-8000-000000000001","role":"authenticated"}';

SELECT is(
  (public.modify_order_items(
    current_setting('qa.q60_order1')::uuid,
    jsonb_build_array(
      jsonb_build_object('product_id', '60000000-0000-4000-8000-0000000000a1', 'qty_base', 1)
    )
  ) ->> 'error'),
  'INVALID_STATUS',
  'Q60-43 an accepted order can no longer be modified');

RESET ROLE;
RESET request.jwt.claim.sub;
RESET request.jwt.claims;

UPDATE public.orders SET status = 'pending_review'
WHERE id = current_setting('qa.q60_order1')::uuid;

-- ─── Order 5: modify then cancel restores exact stock ────────────────────────
CREATE TEMP TABLE qa060_stock_before AS
SELECT id, stock_qty
FROM public.products
WHERE id IN (
  '60000000-0000-4000-8000-0000000000a1',
  '60000000-0000-4000-8000-0000000000a2',
  '60000000-0000-4000-8000-0000000000a3'
);

SET LOCAL ROLE authenticated;
SET LOCAL request.jwt.claim.sub = '60000000-0000-4000-8000-000000000001';
SET LOCAL request.jwt.claims = '{"sub":"60000000-0000-4000-8000-000000000001","role":"authenticated"}';

SELECT set_config(
  'qa.q60_place5',
  public.place_order(
    jsonb_build_object(
      'items', jsonb_build_array(
        jsonb_build_object('product_id', '60000000-0000-4000-8000-0000000000a1', 'qty_base', 3),
        jsonb_build_object('product_id', '60000000-0000-4000-8000-0000000000a3', 'qty_base', 2)
      ),
      'address', jsonb_build_object(
        'recipient_name', 'Q060 Customer A', 'phone', '9999990060',
        'address_lines', '1 Test Road', 'postal_code', '122060',
        'lat', 12.97, 'lng', 77.59),
      'payment_method', 'cod'
    ),
    'Q060-ORDER-5'
  )::text,
  true
);
SELECT set_config(
  'qa.q60_order5',
  COALESCE(current_setting('qa.q60_place5')::jsonb ->> 'order_id',
           '00000000-0000-0000-0000-000000000000'),
  true
);

SELECT set_config(
  'qa.q60_mod5',
  public.modify_order_items(
    current_setting('qa.q60_order5')::uuid,
    jsonb_build_array(
      jsonb_build_object('product_id', '60000000-0000-4000-8000-0000000000a1', 'qty_base', 1),
      jsonb_build_object('product_id', '60000000-0000-4000-8000-0000000000a2', 'qty_base', 1)
    )
  )::text,
  true
);

SELECT set_config(
  'qa.q60_cancel5',
  public.cancel_my_order(
    current_setting('qa.q60_order5')::uuid, 'QA060 cancel after modify'
  )::text,
  true
);

RESET ROLE;
RESET request.jwt.claim.sub;
RESET request.jwt.claims;

SELECT ok(
  (current_setting('qa.q60_mod5')::jsonb ->> 'success')::boolean
  AND (current_setting('qa.q60_cancel5')::jsonb ->> 'success')::boolean
  AND (current_setting('qa.q60_cancel5')::jsonb ->> 'stock_restored')::boolean,
  'Q60-44 the edited order can still be cancelled and its stock is restored');

SELECT is(
  (SELECT count(*)::int
     FROM qa060_stock_before b
     JOIN public.products p ON p.id = b.id
    WHERE p.stock_qty <> b.stock_qty),
  0,
  'Q60-45 cancelling after modify restores every product to its pre-order stock');

SELECT is(
  public.restore_order_stock(
    current_setting('qa.q60_order5')::uuid,
    'order_cancelled'::public.inventory_reason,
    'QA060 second restore attempt'
  ),
  false,
  'Q60-46 stock restoration stays exactly-once after modification');

SELECT is(
  (SELECT count(*)::int FROM public.orders
    WHERE id IN (
      current_setting('qa.q60_order2')::uuid,
      current_setting('qa.q60_order3')::uuid,
      current_setting('qa.q60_order4')::uuid
    )
      AND status = 'pending_review'),
  3,
  'Q60-47 modifying items does not change the pending_review order status');

SELECT * FROM finish();
ROLLBACK;
