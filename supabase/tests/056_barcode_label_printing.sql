-- pgTAP 056: barcode label printing — persistent unique barcodes, staff-only RPCs,
-- honest print completion and zero stock/sales side effects.
--
-- The barcode is an operational label, not inventory. These assertions exist so a
-- future change cannot make printing a label deduct stock, create an order, or mark a
-- half-finished batch as completed. They also pin the role guard: a customer can read
-- neither another store's job nor assign a barcode.
--
-- Self-contained: creates pgTAP and fixtures inside this transaction, which the
-- trailing ROLLBACK undoes entirely.
BEGIN;

CREATE EXTENSION IF NOT EXISTS pgtap WITH SCHEMA extensions;
SET LOCAL search_path = public, extensions;
SELECT plan(18);

DO $boot$
BEGIN
  IF to_regprocedure('public.ensure_product_barcodes(uuid[])') IS NULL
     OR to_regprocedure('public.start_label_print_job(jsonb,text,text,text)') IS NULL
     OR to_regprocedure('public.finish_label_print_job(uuid,text,integer,text)') IS NULL
     OR NOT EXISTS (
       SELECT 1 FROM information_schema.columns
       WHERE table_schema = 'public' AND table_name = 'products' AND column_name = 'barcode'
     ) THEN
    RAISE EXCEPTION 'Migration 20261214000001_barcode_label_printing.sql has not been applied. Apply it before running suite 056.';
  END IF;
END;
$boot$;

INSERT INTO auth.users (instance_id, id, aud, role, email, encrypted_password, email_confirmed_at, created_at, updated_at)
VALUES ('00000000-0000-0000-0000-000000000000',
        'f1f1f1f1-0000-0000-0000-000000000001',
        'authenticated', 'authenticated', 'label-staff@test.invalid', 'x', now(), now(), now()),
       ('00000000-0000-0000-0000-000000000000',
        'f1f1f1f1-0000-0000-0000-000000000002',
        'authenticated', 'authenticated', 'label-customer@test.invalid', 'x', now(), now(), now());

INSERT INTO public.profiles (id, role, display_name)
VALUES ('f1f1f1f1-0000-0000-0000-000000000001', 'staff', 'Label Staff'),
       ('f1f1f1f1-0000-0000-0000-000000000002', 'customer', 'Label Customer')
ON CONFLICT (id) DO UPDATE SET role = EXCLUDED.role;

INSERT INTO public.products (
  id, sku, name, quantity_type, price_paise, mrp_paise, price_basis_qty,
  unit_label, pack_size_label, step_qty, min_qty, stock_qty, active, available
) VALUES (
  'a2a2a2a2-0000-0000-0000-000000000001', 'LABEL-TEST-1', 'Label Test Atta',
  'PACKED', 4500, 5000, 1, 'pack', '1 kg', 1, 1, 7, true, true
), (
  'a2a2a2a2-0000-0000-0000-000000000002', 'LABEL-TEST-2', 'Label Test Sugar',
  'PACKED', 3000, 3200, 1, 'pack', '500 g', 1, 1, 7, true, true
)
ON CONFLICT (sku) DO UPDATE
  SET stock_qty = 7, active = true, available = true, barcode = NULL;

-- Counts captured before any label work. Printing must not change either.
CREATE TEMP TABLE label_test_counts AS
SELECT (SELECT count(*) FROM public.inventory_movements) AS movements,
       (SELECT count(*) FROM public.orders) AS orders;

-- ---------------------------------------------------------------------------
-- Staff assigns barcodes. Assignment is idempotent, not per-print.
-- ---------------------------------------------------------------------------
SET LOCAL ROLE authenticated;
SET LOCAL request.jwt.claim.sub = 'f1f1f1f1-0000-0000-0000-000000000001';
SET LOCAL request.jwt.claims = '{"sub":"f1f1f1f1-0000-0000-0000-000000000001","role":"authenticated"}';

SELECT matches(
  (SELECT barcode FROM public.ensure_product_barcodes(
     ARRAY['a2a2a2a2-0000-0000-0000-000000000001']::uuid[])),
  '^2[0-9]{11}$',
  'a new internal barcode is twelve digits with the internal prefix');

SELECT matches(
  (SELECT barcode FROM public.ensure_product_barcodes(
     ARRAY['a2a2a2a2-0000-0000-0000-000000000002']::uuid[])),
  '^2[0-9]{11}$',
  'the second product also gets a valid barcode');

SELECT is(
  (SELECT barcode FROM public.ensure_product_barcodes(
     ARRAY['a2a2a2a2-0000-0000-0000-000000000001']::uuid[])),
  (SELECT barcode FROM public.products
   WHERE id = 'a2a2a2a2-0000-0000-0000-000000000001'),
  'printing the same product again returns the stored barcode, never a new one');

-- ---------------------------------------------------------------------------
-- Role guard and uniqueness
-- ---------------------------------------------------------------------------
SET LOCAL request.jwt.claim.sub = 'f1f1f1f1-0000-0000-0000-000000000002';
SET LOCAL request.jwt.claims = '{"sub":"f1f1f1f1-0000-0000-0000-000000000002","role":"authenticated"}';

SELECT throws_ok(
  $sql$SELECT public.ensure_product_barcodes(
       ARRAY['a2a2a2a2-0000-0000-0000-000000000001']::uuid[])$sql$,
  '42501',
  'NOT_AUTHORIZED',
  'a customer cannot assign barcodes');

RESET ROLE;
SELECT throws_ok(
  format(
    'UPDATE public.products SET barcode = %L WHERE id = %L',
    (SELECT barcode FROM public.products WHERE id = 'a2a2a2a2-0000-0000-0000-000000000002'),
    'a2a2a2a2-0000-0000-0000-000000000001'
  ),
  '23505',
  NULL,
  'the unique index rejects a duplicate barcode');

-- ---------------------------------------------------------------------------
-- Staff starts a job; the item snapshot is stored server-side.
-- ---------------------------------------------------------------------------
SET LOCAL ROLE authenticated;
SET LOCAL request.jwt.claim.sub = 'f1f1f1f1-0000-0000-0000-000000000001';
SET LOCAL request.jwt.claims = '{"sub":"f1f1f1f1-0000-0000-0000-000000000001","role":"authenticated"}';

SELECT lives_ok(
  $sql$SELECT public.start_label_print_job(
       jsonb_build_array(
         jsonb_build_object('product_id', 'a2a2a2a2-0000-0000-0000-000000000001', 'copies', 2),
         jsonb_build_object('product_id', 'a2a2a2a2-0000-0000-0000-000000000002', 'copies', 1)
       ),
       'Atpos E58', 'AA:BB:CC:DD:EE:FF', 'escpos')$sql$,
  'staff can start a print job');

SELECT is(
  (SELECT label_count FROM public.label_print_jobs ORDER BY created_at DESC LIMIT 1),
  3,
  'the job counts every label copy');

SELECT is(
  (SELECT copies FROM public.label_print_job_items
   WHERE product_id = 'a2a2a2a2-0000-0000-0000-000000000001'),
  2,
  'the item snapshot keeps the requested copies');

SELECT is(
  (SELECT barcode FROM public.label_print_job_items
   WHERE product_id = 'a2a2a2a2-0000-0000-0000-000000000001'),
  (SELECT barcode FROM public.products
   WHERE id = 'a2a2a2a2-0000-0000-0000-000000000001'),
  'the item snapshot keeps the barcode that will be printed');

SELECT throws_ok(
  $sql$INSERT INTO public.label_print_jobs (created_by)
       VALUES ('f1f1f1f1-0000-0000-0000-000000000001')$sql$,
  '42501',
  NULL,
  'direct job inserts are closed; only the RPC may write');

-- ---------------------------------------------------------------------------
-- A customer cannot see the store's print history or call the RPCs.
-- ---------------------------------------------------------------------------
SET LOCAL request.jwt.claim.sub = 'f1f1f1f1-0000-0000-0000-000000000002';
SET LOCAL request.jwt.claims = '{"sub":"f1f1f1f1-0000-0000-0000-000000000002","role":"authenticated"}';

SELECT is(
  (SELECT count(*) FROM public.label_print_jobs),
  0::bigint,
  'a customer cannot read print job history');

SELECT throws_ok(
  $sql$SELECT public.start_label_print_job(
       jsonb_build_array(
         jsonb_build_object('product_id', 'a2a2a2a2-0000-0000-0000-000000000001', 'copies', 1)
       ),
       'printer', 'address', 'escpos')$sql$,
  '42501',
  'NOT_AUTHORIZED',
  'a customer cannot start a print job');

-- ---------------------------------------------------------------------------
-- Completion must be honest: all labels or explicitly failed with the real count.
-- ---------------------------------------------------------------------------
SET LOCAL request.jwt.claim.sub = 'f1f1f1f1-0000-0000-0000-000000000001';
SET LOCAL request.jwt.claims = '{"sub":"f1f1f1f1-0000-0000-0000-000000000001","role":"authenticated"}';

SELECT throws_ok(
  $sql$SELECT public.finish_label_print_job(
       (SELECT id FROM public.label_print_jobs ORDER BY created_at DESC LIMIT 1),
       'completed', 1, NULL)$sql$,
  '22023',
  'INCOMPLETE_PRINT',
  'a partial run cannot be marked completed');

SELECT lives_ok(
  $sql$SELECT public.finish_label_print_job(
       (SELECT id FROM public.label_print_jobs ORDER BY created_at DESC LIMIT 1),
       'failed', 1, 'Paper out')$sql$,
  'a partial run can be recorded as failed with the real count');

SELECT is(
  (SELECT status || ':' || printed_count FROM public.label_print_jobs
   ORDER BY created_at DESC LIMIT 1),
  'failed:1',
  'the job keeps the honest failed status and printed count');

-- ---------------------------------------------------------------------------
-- Printing is not a sale and not a stock movement.
-- ---------------------------------------------------------------------------
RESET ROLE;
SELECT is(
  (SELECT stock_qty FROM public.products
   WHERE id = 'a2a2a2a2-0000-0000-0000-000000000001'),
  7::bigint,
  'printing labels does not change stock');

SELECT is(
  (SELECT count(*) FROM public.inventory_movements),
  (SELECT movements FROM label_test_counts),
  'printing labels writes no inventory movement');

SELECT is(
  (SELECT count(*) FROM public.orders),
  (SELECT orders FROM label_test_counts),
  'printing labels creates no order');

SELECT * FROM finish();
ROLLBACK;
