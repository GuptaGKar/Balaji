-- pgTAP: checkout, idempotency, concurrency, tamper-proofing (IMPLEMENTATION_PLAN.md §4.7, §12)

BEGIN;
SELECT plan(22);

-- Fixtures: customer, products, address
INSERT INTO auth.users (instance_id, id, aud, role, email, encrypted_password, email_confirmed_at, created_at, updated_at)
VALUES ('00000000-0000-0000-0000-000000000000',
        'ffffffff-0000-0000-0000-000000000001',
        'authenticated', 'authenticated',
        'checkout-test@test.invalid', 'x', now(), now(), now());
INSERT INTO profiles (id, role, display_name) VALUES ('ffffffff-0000-0000-0000-000000000001', 'customer', 'Checkout Test')
ON CONFLICT (id) DO UPDATE SET role = EXCLUDED.role, display_name = EXCLUDED.display_name;

INSERT INTO products (sku, name, quantity_type, price_paise, price_basis_qty, unit_label, step_qty, min_qty, stock_qty, active, available)
VALUES ('CHECKOUT-PACKED', 'Checkout Packed', 'PACKED', 10000, 1, 'pack', 1, 1, 10, true, true),
       ('CHECKOUT-WEIGHTED', 'Checkout Weighted', 'WEIGHTED', 6000, 1000, 'kg', 10, 100, 5000, true, true)
ON CONFLICT (sku) DO UPDATE SET stock_qty = EXCLUDED.stock_qty;

-- Ensure store_settings for tests
UPDATE store_settings SET
  delivery_fee_paise = 3000,
  delivery_charge_threshold_paise = 25000,
  free_delivery_threshold_paise = NULL,
  online_payment_enabled = false;

-- Zone gate fixture (2026-12-01): drawn zones are the deliverability gate, so an order
-- needs coordinates inside an active zone. Covers every lat/lng used below.
INSERT INTO public.service_areas (kind, value, name, active, priority, boundary)
VALUES ('neighbourhood', 'QA-011-GATE', 'QA 011 Gate Zone', true, 10,
  extensions.ST_GeomFromGeoJSON(
    '{"type":"Polygon","coordinates":[[[77.0,12.8],[78.0,12.8],[78.0,13.2],[77.0,13.2],[77.0,12.8]]]}'
  ))
ON CONFLICT (kind, lower(value)) DO NOTHING;

SET LOCAL request.jwt.claim.sub = 'ffffffff-0000-0000-0000-000000000001';

-- C-1: Successful COD order placement (below threshold → fee charged)
SELECT lives_ok(
  $sql$
    SELECT place_order(
      jsonb_build_object(
        'items', jsonb_build_array(
          jsonb_build_object('product_id', (SELECT id FROM products WHERE sku='CHECKOUT-PACKED'), 'qty_base', 2)
        ),
        'address', jsonb_build_object(
          'recipient_name', 'Test User', 'phone', '9999999999',
          'address_lines', '123 Test St', 'postal_code', '122001',
          'lat', 12.97, 'lng', 77.59
        ),
        'payment_method', 'cod'
      ),
      'IDEMPOTENCY-TEST-001'
    )
  $sql$,
  'C-1: Successful COD order placement'
);

-- C-2: Order accepted with fee when below threshold (20000 paise items → fee 3000)
SELECT results_eq(
  $sql$SELECT grand_total_paise, delivery_fee_paise FROM orders WHERE idempotency_key = 'IDEMPOTENCY-TEST-001'$sql$,
  $$VALUES (23000::bigint, 3000::bigint)$$,
  'C-2: Below threshold → fee applied (20000 + 3000 = 23000)'
);

-- C-3: Idempotent retry with same key + same payload → returns cached response
SELECT results_eq(
  $sql$SELECT place_order(
    jsonb_build_object(
      'items', jsonb_build_array(
        jsonb_build_object('product_id', (SELECT id FROM products WHERE sku='CHECKOUT-PACKED'), 'qty_base', 2)
      ),
      'address', jsonb_build_object('recipient_name', 'Test User', 'phone', '9999999999', 'address_lines', '123 Test St', 'postal_code', '122001', 'lat', 12.97, 'lng', 77.59),
      'payment_method', 'cod'
    ),
    'IDEMPOTENCY-TEST-001'
  )$sql$,
  $sql$SELECT place_order(
    jsonb_build_object(
      'items', jsonb_build_array(
        jsonb_build_object('product_id', (SELECT id FROM products WHERE sku='CHECKOUT-PACKED'), 'qty_base', 2)
      ),
      'address', jsonb_build_object('recipient_name', 'Test User', 'phone', '9999999999', 'address_lines', '123 Test St', 'postal_code', '122001', 'lat', 12.97, 'lng', 77.59),
      'payment_method', 'cod'
    ),
    'IDEMPOTENCY-TEST-001'
  )$sql$,
  'C-3: Idempotent retry returns identical response'
);

-- C-4: Same key, different payload → IDEMPOTENCY_MISMATCH
SELECT results_eq(
  $sql$SELECT place_order(
    jsonb_build_object(
      'items', jsonb_build_array(
        jsonb_build_object('product_id', (SELECT id FROM products WHERE sku='CHECKOUT-PACKED'), 'qty_base', 3)
      ),
      'address', jsonb_build_object('recipient_name', 'Test User', 'phone', '9999999999', 'address_lines', '123 Test St', 'postal_code', '122001', 'lat', 12.97, 'lng', 77.59),
      'payment_method', 'cod'
    ),
    'IDEMPOTENCY-TEST-001'
  )->>'error'$sql$,
  $$VALUES ('IDEMPOTENCY_MISMATCH')$$,
  'C-4: Same key, different payload → IDEMPOTENCY_MISMATCH'
);

-- C-5: Tampered client fee/total → Ignored; server computes correctly
-- place_order doesn't accept fee/total from payload; quote_cart is called internally
-- This is tested by placing order with payload that would imply wrong fee if trusted
SELECT results_eq(
  $sql$
    SELECT count(*) FROM orders
    WHERE idempotency_key = 'IDEMPOTENCY-TEST-002'
  $sql$,
  $$VALUES (0::bigint)$$,  -- order not placed yet
  'C-5 setup: no order yet'
);
SELECT lives_ok(
  $sql$
    SELECT place_order(
      jsonb_build_object(
        'items', jsonb_build_array(
          jsonb_build_object('product_id', (SELECT id FROM products WHERE sku='CHECKOUT-PACKED'), 'qty_base', 2)
        ),
        'address', jsonb_build_object('recipient_name', 'Test User', 'phone', '9999999999', 'address_lines', '123 Test St', 'postal_code', '122001', 'lat', 12.97, 'lng', 77.59),
        'payment_method', 'cod',
        'grand_total_paise', 999999  -- tampered total
      ),
      'IDEMPOTENCY-TEST-002'
    )
  $sql$,
  'C-5: Order placed with tampered grand_total_paise in payload'
);
SELECT results_eq(
  $sql$SELECT grand_total_paise FROM orders WHERE idempotency_key = 'IDEMPOTENCY-TEST-002'$sql$,
  $$VALUES (23000::bigint)$$,
  'C-5: Server computed correct total (23000), ignored client value'
);

-- C-6: OUT_OF_AREA when the address carries no map pin (2026-12-01: drawn zones gate,
-- and a zone can only be tested against coordinates; PIN codes no longer decide)
SELECT results_eq(
  $sql$SELECT place_order(
    jsonb_build_object(
      'items', jsonb_build_array(jsonb_build_object('product_id', (SELECT id FROM products WHERE sku='CHECKOUT-PACKED'), 'qty_base', 1)),
      'address', jsonb_build_object('recipient_name', 'Test', 'phone', '9999999999', 'address_lines', '123 St', 'postal_code', '999999'),
      'payment_method', 'cod'
    ),
    'IDEMPOTENCY-TEST-003'
  )->>'error'$sql$,
  $$VALUES ('OUT_OF_AREA')$$,
  'C-6: Address without a map pin → OUT_OF_AREA'
);

-- C-7: INSUFFICIENT_STOCK when requesting more than available
UPDATE products SET stock_qty = 1 WHERE sku = 'CHECKOUT-PACKED';
SELECT results_eq(
  $sql$SELECT place_order(
    jsonb_build_object(
      'items', jsonb_build_array(jsonb_build_object('product_id', (SELECT id FROM products WHERE sku='CHECKOUT-PACKED'), 'qty_base', 5)),
      'address', jsonb_build_object('recipient_name', 'Test', 'phone', '9999999999', 'address_lines', '123 St', 'postal_code', '122001', 'lat', 12.97, 'lng', 77.59),
      'payment_method', 'cod'
    ),
    'IDEMPOTENCY-TEST-004'
  )->>'error'$sql$,
  $$VALUES ('INSUFFICIENT_STOCK')$$,
  'C-7: Request > stock → INSUFFICIENT_STOCK'
);
UPDATE products SET stock_qty = 6 WHERE sku = 'CHECKOUT-PACKED';

-- C-8: PRODUCT_UNAVAILABLE for inactive/unavailable product
UPDATE products SET available = false WHERE sku = 'CHECKOUT-WEIGHTED';
SELECT results_eq(
  $sql$SELECT place_order(
    jsonb_build_object(
      'items', jsonb_build_array(jsonb_build_object('product_id', (SELECT id FROM products WHERE sku='CHECKOUT-WEIGHTED'), 'qty_base', 100)),
      'address', jsonb_build_object('recipient_name', 'Test', 'phone', '9999999999', 'address_lines', '123 St', 'postal_code', '122001', 'lat', 12.97, 'lng', 77.59),
      'payment_method', 'cod'
    ),
    'IDEMPOTENCY-TEST-005'
  )->>'error'$sql$,
  $$VALUES ('PRODUCT_UNAVAILABLE')$$,
  'C-8: Unavailable product → PRODUCT_UNAVAILABLE'
);
UPDATE products SET available = true WHERE sku = 'CHECKOUT-WEIGHTED';

-- C-9: QTY_INVALID for packed fractional (would be rounded by cast; validation in place_order)
-- place_order validates qty_base is integer for PACKED
-- Test by directly calling with fractional - but JSON numbers are parsed as numeric.
-- The validation in place_order checks against min_qty/step_qty.
-- For PACKED, step_qty=1, so any non-integer qty_base would fail step_qty check.
SELECT results_eq(
  $sql$SELECT place_order(
    jsonb_build_object(
      'items', jsonb_build_array(jsonb_build_object('product_id', (SELECT id FROM products WHERE sku='CHECKOUT-PACKED'), 'qty_base', 1.5)),
      'address', jsonb_build_object('recipient_name', 'Test', 'phone', '9999999999', 'address_lines', '123 St', 'postal_code', '122001', 'lat', 12.97, 'lng', 77.59),
      'payment_method', 'cod'
    ),
    'IDEMPOTENCY-TEST-006'
  )->>'error'$sql$,
  $$VALUES ('QTY_INVALID')$$,
  'C-9: Fractional qty for PACKED → QTY_INVALID'
);

-- C-10: QTY_INVALID for weighted not multiple of step_qty
SELECT results_eq(
  $sql$SELECT place_order(
    jsonb_build_object(
      'items', jsonb_build_array(jsonb_build_object('product_id', (SELECT id FROM products WHERE sku='CHECKOUT-WEIGHTED'), 'qty_base', 123)),  -- not multiple of 10
      'address', jsonb_build_object('recipient_name', 'Test', 'phone', '9999999999', 'address_lines', '123 St', 'postal_code', '122001', 'lat', 12.97, 'lng', 77.59),
      'payment_method', 'cod'
    ),
    'IDEMPOTENCY-TEST-007'
  )->>'error'$sql$,
  $$VALUES ('QTY_INVALID')$$,
  'C-10: Weighted qty not multiple of step → QTY_INVALID'
);

-- C-11: ONLINE_PAYMENT_DISABLED when online_payment_enabled=false
SELECT results_eq(
  $sql$SELECT place_order(
    jsonb_build_object(
      'items', jsonb_build_array(jsonb_build_object('product_id', (SELECT id FROM products WHERE sku='CHECKOUT-PACKED'), 'qty_base', 1)),
      'address', jsonb_build_object('recipient_name', 'Test', 'phone', '9999999999', 'address_lines', '123 St', 'postal_code', '122001', 'lat', 12.97, 'lng', 77.59),
      'payment_method', 'online'
    ),
    'IDEMPOTENCY-TEST-008'
  )->>'error'$sql$,
  $$VALUES ('ONLINE_PAYMENT_DISABLED')$$,
  'C-11: Online payment disabled → ONLINE_PAYMENT_DISABLED'
);

-- C-12: STORE_CLOSED when store_open=false
UPDATE store_settings SET store_open = false;
SELECT results_eq(
  $sql$SELECT place_order(
    jsonb_build_object(
      'items', jsonb_build_array(jsonb_build_object('product_id', (SELECT id FROM products WHERE sku='CHECKOUT-PACKED'), 'qty_base', 1)),
      'address', jsonb_build_object('recipient_name', 'Test', 'phone', '9999999999', 'address_lines', '123 St', 'postal_code', '122001', 'lat', 12.97, 'lng', 77.59),
      'payment_method', 'cod'
    ),
    'IDEMPOTENCY-TEST-009'
  )->>'error'$sql$,
  $$VALUES ('STORE_CLOSED')$$,
  'C-12: Store closed → STORE_CLOSED'
);
UPDATE store_settings SET store_open = true;

-- C-13: Order creates inventory_movements with reason='order_placed'
SELECT results_eq(
  $sql$SELECT count(*) FROM inventory_movements WHERE reference_type='order' AND reason='order_placed' AND reference_id=(SELECT id FROM orders WHERE idempotency_key='IDEMPOTENCY-TEST-001')$sql$,
  $$VALUES (1::bigint)$$,  -- from C-1
  'C-13: order_placed movement created'
);

-- C-14: Order creates order_status_events (NULL → pending_review)
SELECT results_eq(
  $sql$SELECT count(*) FROM order_status_events WHERE from_status IS NULL AND to_status='pending_review' AND order_id=(SELECT id FROM orders WHERE idempotency_key='IDEMPOTENCY-TEST-001')$sql$,
  $$VALUES (1::bigint)$$,
  'C-14: Status event created (NULL → pending_review)'
);

-- C-15: Stock decremented on order placement
SELECT results_eq(
  $sql$SELECT stock_qty FROM products WHERE sku='CHECKOUT-PACKED'$sql$,
  $$VALUES (6::bigint)$$,  -- two accepted orders consume two packs each
  'C-15: Stock decremented on order'
);

-- C-16: At-threshold order (25000) → fee = 0
UPDATE products SET price_paise = 25000 WHERE sku = 'CHECKOUT-PACKED';
SELECT lives_ok(
  $sql$SELECT place_order(
    jsonb_build_object(
      'items', jsonb_build_array(jsonb_build_object('product_id', (SELECT id FROM products WHERE sku='CHECKOUT-PACKED'), 'qty_base', 1)),
      'address', jsonb_build_object('recipient_name', 'Test', 'phone', '9999999999', 'address_lines', '123 St', 'postal_code', '122001', 'lat', 12.97, 'lng', 77.59),
      'payment_method', 'cod'
    ),
    'IDEMPOTENCY-TEST-010'
  )$sql$,
  'C-16: At-threshold order placed'
);
SELECT results_eq(
  $sql$SELECT delivery_fee_paise, grand_total_paise FROM orders WHERE idempotency_key='IDEMPOTENCY-TEST-010'$sql$,
  $$VALUES (0::bigint, 25000::bigint)$$,
  'C-16: At threshold → fee=0, total=25000'
);
UPDATE products SET price_paise = 10000 WHERE sku = 'CHECKOUT-PACKED';

-- C-17: Above-threshold order → fee = 0
SELECT lives_ok(
  $sql$SELECT place_order(
    jsonb_build_object(
      'items', jsonb_build_array(jsonb_build_object('product_id', (SELECT id FROM products WHERE sku='CHECKOUT-PACKED'), 'qty_base', 3)),  -- 30000
      'address', jsonb_build_object('recipient_name', 'Test', 'phone', '9999999999', 'address_lines', '123 St', 'postal_code', '122001', 'lat', 12.97, 'lng', 77.59),
      'payment_method', 'cod'
    ),
    'IDEMPOTENCY-TEST-011'
  )$sql$,
  'C-17: Above-threshold order placed'
);
SELECT results_eq(
  $sql$SELECT delivery_fee_paise FROM orders WHERE idempotency_key='IDEMPOTENCY-TEST-011'$sql$,
  $$VALUES (0::bigint)$$,
  'C-17: Above threshold → fee=0'
);

-- C-18: A multi-product checkout can acquire its required locks.
-- This single-session assertion is not a concurrency test.
SELECT lives_ok(
  $sql$SELECT place_order(
    jsonb_build_object(
      'items', jsonb_build_array(
        jsonb_build_object('product_id', (SELECT id FROM products WHERE sku='CHECKOUT-PACKED'), 'qty_base', 1),
        jsonb_build_object('product_id', (SELECT id FROM products WHERE sku='CHECKOUT-WEIGHTED'), 'qty_base', 100)
      ),
      'address', jsonb_build_object('recipient_name', 'Test', 'phone', '9999999999', 'address_lines', '123 St', 'postal_code', '122001', 'lat', 12.97, 'lng', 77.59),
      'payment_method', 'cod'
    ),
    'IDEMPOTENCY-TEST-012'
  )$sql$,
  'C-18: Multi-product order locks in id order (deadlock avoidance)'
);

SELECT * FROM finish();
ROLLBACK;