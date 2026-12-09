-- Migration: 20261208000002_stock_alert_guard.sql
-- Refuse a restock alert that could never be answered honestly:
--   * an unknown, archived or manually unavailable product
--   * a product that is already buyable (stock >= min_qty)
--
-- Without this, a client could subscribe while a product was in stock and be
-- notified on a much later restock, for no reason. The customer app only shows
-- the button when a pack is out of stock, but clients are untrusted.

BEGIN;

CREATE OR REPLACE FUNCTION public.validate_stock_alert()
RETURNS trigger
LANGUAGE plpgsql
SECURITY DEFINER
SET search_path = ''
AS $$
DECLARE
  v_product public.products%ROWTYPE;
BEGIN
  SELECT * INTO v_product
  FROM public.products
  WHERE id = NEW.product_id;

  IF NOT FOUND OR NOT v_product.active OR NOT v_product.available THEN
    RAISE EXCEPTION 'PRODUCT_UNAVAILABLE' USING ERRCODE = 'P0001';
  END IF;
  IF v_product.stock_qty >= v_product.min_qty THEN
    RAISE EXCEPTION 'PRODUCT_IN_STOCK' USING ERRCODE = 'P0001';
  END IF;

  RETURN NEW;
END;
$$;

DROP TRIGGER IF EXISTS trg_validate_stock_alert ON public.stock_alerts;
CREATE TRIGGER trg_validate_stock_alert
  BEFORE INSERT ON public.stock_alerts
  FOR EACH ROW EXECUTE FUNCTION public.validate_stock_alert();

GRANT EXECUTE ON FUNCTION public.validate_stock_alert() TO authenticated;

NOTIFY pgrst, 'reload schema';

COMMIT;
