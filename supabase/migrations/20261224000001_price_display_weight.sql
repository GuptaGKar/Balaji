-- Show a loose item's price for a small weight (owner request 2026-12-22): cardamom at
-- "₹50 / 10 g" instead of "₹5,000 / kg".
--
-- Display only. price_paise and price_basis_qty are unchanged and stay the only things a quote,
-- an order, a bill or a report reads; no function reads this column.
BEGIN;

ALTER TABLE public.products
  ADD COLUMN price_display_qty integer NULL;
ALTER TABLE public.products
  ADD CONSTRAINT products_price_display_qty_check
  CHECK (price_display_qty IS NULL OR price_display_qty BETWEEN 1 AND 1000);
COMMENT ON COLUMN public.products.price_display_qty IS
  'Grams the customer app shows a loose item''s price for. NULL shows it for price_basis_qty. Ignored for packed goods. Never used in a calculation of what is charged.';

-- products has column-level write grants, so a new column needs its own.
GRANT INSERT (price_display_qty), UPDATE (price_display_qty) ON public.products TO authenticated;

COMMIT;

NOTIFY pgrst, 'reload schema';
