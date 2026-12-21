-- ===========================================================================
-- Migration: 20261214000001_barcode_label_printing.sql
--
-- Barcode label printing for the Balaji Staff app.
--
-- * One persistent barcode per sellable row. `products` is already
--   one-row-per-SKU (each variant / pack size is its own row), so the
--   barcode lives on `products` and no second catalogue is introduced.
-- * Internal barcodes are 12 numeric digits, allocated by a sequence. The
--   sequence never reuses a value, and printing the same product again
--   returns the existing barcode instead of generating a new one.
-- * Print jobs are server-side metadata only. Printing a label must never
--   touch stock, create a sale, or write an inventory movement.
-- * Staff and managers may read their store's print history. Every write
--   goes through a SECURITY DEFINER RPC that re-checks the role.
-- ===========================================================================

BEGIN;

-- 1. Persistent barcode ------------------------------------------------------
ALTER TABLE public.products
  ADD COLUMN IF NOT EXISTS barcode text;

COMMENT ON COLUMN public.products.barcode IS
  'Persistent scannable barcode (internal 12 digits, or an imported barcode). '
  'Assigned once through ensure_product_barcodes(); never regenerated on print.';

CREATE UNIQUE INDEX IF NOT EXISTS idx_products_barcode_unique
  ON public.products (barcode)
  WHERE barcode IS NOT NULL;

-- Internal barcode numbers start at 200000000001 (12 digits, "2" prefix).
-- A sequence is monotonic, so a number is never reused even if a barcode is
-- later cleared from a product.
CREATE SEQUENCE IF NOT EXISTS public.label_barcode_seq
  START WITH 200000000001
  MAXVALUE 299999999999
  NO CYCLE;

-- 2. Barcode assignment RPC --------------------------------------------------
-- Idempotent: returns the barcode the product already has, or assigns the
-- next sequence number. Unknown product ids are skipped, not invented.
CREATE OR REPLACE FUNCTION public.ensure_product_barcodes(p_product_ids uuid[])
RETURNS TABLE (product_id uuid, barcode text)
LANGUAGE plpgsql
SECURITY DEFINER
SET search_path = ''
AS $$
DECLARE
  v_role text := public.current_role()::text;
  v_id uuid;
  v_barcode text;
BEGIN
  IF v_role NOT IN ('staff', 'manager') THEN
    RAISE EXCEPTION 'NOT_AUTHORIZED' USING ERRCODE = '42501';
  END IF;

  IF p_product_ids IS NULL OR cardinality(p_product_ids) = 0 THEN
    RETURN;
  END IF;

  FOREACH v_id IN ARRAY p_product_ids LOOP
    SELECT p.barcode INTO v_barcode
    FROM public.products p
    WHERE p.id = v_id
    FOR UPDATE;

    IF NOT FOUND THEN
      CONTINUE;
    END IF;

    IF v_barcode IS NULL THEN
      UPDATE public.products
      SET barcode = nextval('public.label_barcode_seq')::text
      WHERE id = v_id;

      SELECT p.barcode INTO v_barcode
      FROM public.products p
      WHERE p.id = v_id;
    END IF;

    product_id := v_id;
    barcode := v_barcode;
    RETURN NEXT;
  END LOOP;
END;
$$;

COMMENT ON FUNCTION public.ensure_product_barcodes(uuid[]) IS
  'Staff/manager: assign the next internal barcode to products that have none. '
  'Returns the existing barcode for products that already have one.';

-- 3. Print job metadata ------------------------------------------------------
CREATE TABLE IF NOT EXISTS public.label_print_jobs (
  id uuid PRIMARY KEY DEFAULT gen_random_uuid(),
  created_by uuid REFERENCES public.profiles(id) ON DELETE SET NULL,
  printer_name text,
  printer_address text,
  protocol text NOT NULL DEFAULT 'escpos'
    CHECK (protocol IN ('escpos', 'tspl')),
  status text NOT NULL DEFAULT 'started'
    CHECK (status IN ('started', 'completed', 'failed', 'cancelled')),
  label_count integer NOT NULL DEFAULT 0 CHECK (label_count >= 0),
  printed_count integer NOT NULL DEFAULT 0 CHECK (printed_count >= 0),
  error text,
  created_at timestamptz NOT NULL DEFAULT now(),
  finished_at timestamptz,
  CONSTRAINT chk_label_print_jobs_counts
    CHECK (printed_count <= label_count)
);

CREATE INDEX IF NOT EXISTS idx_label_print_jobs_created
  ON public.label_print_jobs (created_at DESC);

CREATE TABLE IF NOT EXISTS public.label_print_job_items (
  id uuid PRIMARY KEY DEFAULT gen_random_uuid(),
  job_id uuid NOT NULL REFERENCES public.label_print_jobs(id) ON DELETE CASCADE,
  product_id uuid REFERENCES public.products(id) ON DELETE SET NULL,
  product_name text NOT NULL,
  variant_label text,
  barcode text NOT NULL,
  unit_price_paise bigint NOT NULL CHECK (unit_price_paise >= 0),
  mrp_paise bigint CHECK (mrp_paise IS NULL OR mrp_paise >= 0),
  copies integer NOT NULL CHECK (copies > 0),
  sort_order integer NOT NULL DEFAULT 0
);

CREATE INDEX IF NOT EXISTS idx_label_print_job_items_job
  ON public.label_print_job_items (job_id, sort_order);

-- 4. Start / finish RPCs -----------------------------------------------------
CREATE OR REPLACE FUNCTION public.start_label_print_job(
  p_items jsonb,
  p_printer_name text DEFAULT NULL,
  p_printer_address text DEFAULT NULL,
  p_protocol text DEFAULT 'escpos'
)
RETURNS uuid
LANGUAGE plpgsql
SECURITY DEFINER
SET search_path = ''
AS $$
DECLARE
  v_role text := public.current_role()::text;
  v_job_id uuid;
  v_item jsonb;
  v_product public.products%ROWTYPE;
  v_copies integer;
  v_total integer := 0;
  v_order integer := 0;
BEGIN
  IF v_role NOT IN ('staff', 'manager') THEN
    RAISE EXCEPTION 'NOT_AUTHORIZED' USING ERRCODE = '42501';
  END IF;

  IF p_items IS NULL OR jsonb_typeof(p_items) <> 'array'
      OR jsonb_array_length(p_items) = 0 THEN
    RAISE EXCEPTION 'NO_ITEMS' USING ERRCODE = '22023';
  END IF;

  IF p_protocol NOT IN ('escpos', 'tspl') THEN
    RAISE EXCEPTION 'UNKNOWN_PROTOCOL' USING ERRCODE = '22023';
  END IF;

  INSERT INTO public.label_print_jobs (
    created_by, printer_name, printer_address, protocol, status, label_count
  ) VALUES (
    auth.uid(),
    nullif(btrim(coalesce(p_printer_name, '')), ''),
    nullif(btrim(coalesce(p_printer_address, '')), ''),
    p_protocol,
    'started',
    0
  )
  RETURNING id INTO v_job_id;

  FOR v_item IN SELECT value FROM jsonb_array_elements(p_items) LOOP
    v_copies := coalesce((v_item ->> 'copies')::integer, 0);
    IF v_copies < 1 OR v_copies > 200 THEN
      RAISE EXCEPTION 'INVALID_COPIES' USING ERRCODE = '22023';
    END IF;

    SELECT * INTO v_product
    FROM public.products
    WHERE id = (v_item ->> 'product_id')::uuid;

    IF NOT FOUND THEN
      RAISE EXCEPTION 'PRODUCT_NOT_FOUND' USING ERRCODE = '22023';
    END IF;
    IF v_product.barcode IS NULL OR btrim(v_product.barcode) = '' THEN
      RAISE EXCEPTION 'BARCODE_MISSING' USING ERRCODE = '22023';
    END IF;

    INSERT INTO public.label_print_job_items (
      job_id, product_id, product_name, variant_label, barcode,
      unit_price_paise, mrp_paise, copies, sort_order
    ) VALUES (
      v_job_id,
      v_product.id,
      v_product.name,
      coalesce(v_product.variant_label, v_product.pack_size_label, v_product.unit_label),
      v_product.barcode,
      v_product.price_paise,
      v_product.mrp_paise,
      v_copies,
      v_order
    );

    v_total := v_total + v_copies;
    v_order := v_order + 1;
  END LOOP;

  IF v_total > 500 THEN
    RAISE EXCEPTION 'TOO_MANY_LABELS' USING ERRCODE = '22023';
  END IF;

  UPDATE public.label_print_jobs
  SET label_count = v_total
  WHERE id = v_job_id;

  RETURN v_job_id;
END;
$$;

COMMENT ON FUNCTION public.start_label_print_job(jsonb, text, text, text) IS
  'Creates the print-job record and item snapshots. Never touches stock or sales.';

-- Completion is only accepted when every label was actually written to the
-- printer. A device that failed halfway must report failed with the real
-- printed_count, or the retry would skip labels that never came out.
CREATE OR REPLACE FUNCTION public.finish_label_print_job(
  p_job_id uuid,
  p_status text,
  p_printed_count integer,
  p_error text DEFAULT NULL
)
RETURNS void
LANGUAGE plpgsql
SECURITY DEFINER
SET search_path = ''
AS $$
DECLARE
  v_role text := public.current_role()::text;
  v_job public.label_print_jobs%ROWTYPE;
BEGIN
  IF v_role NOT IN ('staff', 'manager') THEN
    RAISE EXCEPTION 'NOT_AUTHORIZED' USING ERRCODE = '42501';
  END IF;

  IF p_status NOT IN ('completed', 'failed', 'cancelled') THEN
    RAISE EXCEPTION 'UNKNOWN_STATUS' USING ERRCODE = '22023';
  END IF;

  SELECT * INTO v_job
  FROM public.label_print_jobs
  WHERE id = p_job_id
  FOR UPDATE;

  IF NOT FOUND THEN
    RAISE EXCEPTION 'JOB_NOT_FOUND' USING ERRCODE = '22023';
  END IF;
  IF v_job.status = 'completed' THEN
    RAISE EXCEPTION 'JOB_ALREADY_COMPLETED' USING ERRCODE = '22023';
  END IF;
  IF v_job.created_by IS DISTINCT FROM auth.uid() AND v_role <> 'manager' THEN
    RAISE EXCEPTION 'NOT_JOB_OWNER' USING ERRCODE = '42501';
  END IF;
  IF p_status = 'completed' AND coalesce(p_printed_count, 0) <> v_job.label_count THEN
    RAISE EXCEPTION 'INCOMPLETE_PRINT' USING ERRCODE = '22023';
  END IF;

  UPDATE public.label_print_jobs
  SET status = p_status,
      printed_count = greatest(0, least(coalesce(p_printed_count, 0), label_count)),
      error = left(nullif(btrim(coalesce(p_error, '')), ''), 500),
      finished_at = now()
  WHERE id = p_job_id;
END;
$$;

COMMENT ON FUNCTION public.finish_label_print_job(uuid, text, integer, text) IS
  'Records the honest outcome of a print run. completed requires printed_count = label_count.';

-- 5. RLS and grants ----------------------------------------------------------
ALTER TABLE public.label_print_jobs ENABLE ROW LEVEL SECURITY;
ALTER TABLE public.label_print_job_items ENABLE ROW LEVEL SECURITY;

DROP POLICY IF EXISTS "label_print_jobs_read_staff" ON public.label_print_jobs;
CREATE POLICY "label_print_jobs_read_staff" ON public.label_print_jobs
  FOR SELECT TO authenticated
  USING (public.current_role()::text IN ('staff', 'manager'));

DROP POLICY IF EXISTS "label_print_job_items_read_staff" ON public.label_print_job_items;
CREATE POLICY "label_print_job_items_read_staff" ON public.label_print_job_items
  FOR SELECT TO authenticated
  USING (public.current_role()::text IN ('staff', 'manager'));

-- Direct writes stay closed: the RPCs above are the only insert/update path.
GRANT SELECT ON public.label_print_jobs TO authenticated;
GRANT SELECT ON public.label_print_job_items TO authenticated;

GRANT EXECUTE ON FUNCTION public.ensure_product_barcodes(uuid[]) TO authenticated;
GRANT EXECUTE ON FUNCTION public.start_label_print_job(jsonb, text, text, text) TO authenticated;
GRANT EXECUTE ON FUNCTION public.finish_label_print_job(uuid, text, integer, text) TO authenticated;

NOTIFY pgrst, 'reload schema';

COMMIT;

-- Rollback (manual):
--   DROP FUNCTION IF EXISTS public.finish_label_print_job(uuid, text, integer, text);
--   DROP FUNCTION IF EXISTS public.start_label_print_job(jsonb, text, text, text);
--   DROP FUNCTION IF EXISTS public.ensure_product_barcodes(uuid[]);
--   DROP TABLE IF EXISTS public.label_print_job_items;
--   DROP TABLE IF EXISTS public.label_print_jobs;
--   DROP SEQUENCE IF EXISTS public.label_barcode_seq;
--   DROP INDEX IF EXISTS public.idx_products_barcode_unique;
--   ALTER TABLE public.products DROP COLUMN IF EXISTS barcode;
