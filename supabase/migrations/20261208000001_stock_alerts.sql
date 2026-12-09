-- Migration: 20261208000001_stock_alerts.sql
-- "Notify me when back in stock" (owner decision 2026-12-08).
--
--   stock_alerts            one row per (customer, product) intent; owner-only RLS
--   enqueue_stock_alert_pushes  restock -> one push_queue row per waiting customer
--
-- Subscribing does not reserve stock or change any price. The alert is deleted the
-- moment it is answered, so a later restock can notify the same customer again.
-- Nothing sends here; send-push drains push_queue when it is deployed and invoked.

BEGIN;

CREATE TABLE IF NOT EXISTS public.stock_alerts (
  id uuid PRIMARY KEY DEFAULT gen_random_uuid(),
  user_id uuid NOT NULL REFERENCES public.profiles(id) ON DELETE CASCADE,
  product_id uuid NOT NULL REFERENCES public.products(id) ON DELETE CASCADE,
  created_at timestamptz NOT NULL DEFAULT now(),
  CONSTRAINT stock_alerts_user_product_unique UNIQUE (user_id, product_id)
);

CREATE INDEX IF NOT EXISTS idx_stock_alerts_product
  ON public.stock_alerts (product_id);

ALTER TABLE public.stock_alerts ENABLE ROW LEVEL SECURITY;

DROP POLICY IF EXISTS "stock_alerts_owner_all" ON public.stock_alerts;
CREATE POLICY "stock_alerts_owner_all"
  ON public.stock_alerts
  FOR ALL TO authenticated
  USING (user_id = auth.uid())
  WITH CHECK (user_id = auth.uid());

-- Supabase grants public tables to anon/authenticated by default. narrow the table to
-- exactly what the customer app does: read its own rows, add one, delete one.
REVOKE ALL ON TABLE public.stock_alerts FROM anon, authenticated;
GRANT SELECT, INSERT, DELETE ON TABLE public.stock_alerts TO authenticated;

-- A product becomes buyable again (stock >= min_qty, active, available) after being
-- unbuyable. Every waiting customer gets one queued push, and the alert is consumed.
CREATE OR REPLACE FUNCTION public.enqueue_stock_alert_pushes()
RETURNS trigger
LANGUAGE plpgsql
SECURITY DEFINER
SET search_path = ''
AS $$
DECLARE
  v_alert record;
BEGIN
  -- Only the transition into "buyable" counts. A price edit, a stock rise while
  -- already buyable, or a product going out of stock must not notify anyone.
  IF NOT (NEW.active AND NEW.available AND NEW.stock_qty >= NEW.min_qty) THEN
    RETURN NEW;
  END IF;
  IF OLD.active AND OLD.available AND OLD.stock_qty >= OLD.min_qty THEN
    RETURN NEW;
  END IF;

  FOR v_alert IN
    DELETE FROM public.stock_alerts
    WHERE product_id = NEW.id
    RETURNING user_id
  LOOP
    INSERT INTO public.push_queue (audience, user_id, title, body, data)
    VALUES (
      'customer',
      v_alert.user_id,
      'Back in stock',
      NEW.name || ' is back in stock. Tap to order.',
      jsonb_build_object(
        'type', 'stock_alert',
        'product_id', NEW.id,
        'channel', 'stock_alerts'
      )
    );
  END LOOP;

  RETURN NEW;
END;
$$;

DROP TRIGGER IF EXISTS trg_enqueue_stock_alert_pushes ON public.products;
CREATE TRIGGER trg_enqueue_stock_alert_pushes
  AFTER UPDATE OF stock_qty, min_qty, active, available ON public.products
  FOR EACH ROW EXECUTE FUNCTION public.enqueue_stock_alert_pushes();

GRANT EXECUTE ON FUNCTION public.enqueue_stock_alert_pushes() TO authenticated;

NOTIFY pgrst, 'reload schema';

COMMIT;
