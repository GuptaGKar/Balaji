-- Recommendations: each customer's Home gets a row of items worked out from orders.
--
-- * The apps need no update: get_storefront('home') already runs with the customer's own sign-in,
--   so the server puts that customer's row first. Ids only, as before: no price or stock.
-- * Starts OFF (recommendation_settings.enabled). A manager switches it on from the web.
-- * Reads only what the shop already has: orders that were not cancelled, rejected or failed.
--   Nothing new is collected on the phone.
-- * Only managers can read the report. A customer can only ever receive their own row.

BEGIN;

CREATE TABLE public.recommendation_settings (
  id boolean PRIMARY KEY DEFAULT true CHECK (id),
  enabled boolean NOT NULL DEFAULT false,
  title text NOT NULL DEFAULT 'Recommended for you' CHECK (char_length(btrim(title)) BETWEEN 1 AND 40),
  popular_title text NOT NULL DEFAULT 'Popular in our shop' CHECK (char_length(btrim(popular_title)) BETWEEN 1 AND 40),
  -- Customers with no order yet, and visitors who are not signed in, get the popular items.
  show_popular boolean NOT NULL DEFAULT true,
  item_count integer NOT NULL DEFAULT 10 CHECK (item_count BETWEEN 4 AND 20),
  refreshed_at timestamptz,
  updated_at timestamptz NOT NULL DEFAULT now(),
  updated_by uuid REFERENCES public.profiles(id) ON DELETE SET NULL
);
INSERT INTO public.recommendation_settings DEFAULT VALUES;

-- Items a manager never wants suggested.
CREATE TABLE public.recommendation_hidden_products (
  product_id uuid PRIMARY KEY REFERENCES public.products(id) ON DELETE CASCADE,
  hidden_by uuid REFERENCES public.profiles(id) ON DELETE SET NULL,
  created_at timestamptz NOT NULL DEFAULT now()
);

-- Worked out by refresh_recommendations(), replaced as a whole each time.
CREATE TABLE public.recommendation_pairs (
  product_id uuid NOT NULL REFERENCES public.products(id) ON DELETE CASCADE,
  other_id uuid NOT NULL REFERENCES public.products(id) ON DELETE CASCADE,
  orders_together integer NOT NULL,
  strength double precision NOT NULL,
  PRIMARY KEY (product_id, other_id)
);
CREATE TABLE public.recommendation_popular (
  product_id uuid PRIMARY KEY REFERENCES public.products(id) ON DELETE CASCADE,
  customers integer NOT NULL,
  orders integer NOT NULL,
  strength double precision NOT NULL
);
CREATE TABLE public.customer_recommendations (
  customer_id uuid NOT NULL REFERENCES public.profiles(id) ON DELETE CASCADE,
  product_id uuid NOT NULL REFERENCES public.products(id) ON DELETE CASCADE,
  place integer NOT NULL,
  score double precision NOT NULL,
  reason text NOT NULL CHECK (reason IN ('together', 'category', 'popular')),
  because_id uuid REFERENCES public.products(id) ON DELETE SET NULL,
  PRIMARY KEY (customer_id, product_id)
);
CREATE INDEX customer_recommendations_place_idx ON public.customer_recommendations (customer_id, place);

-- Did a suggested item get ordered afterwards? Written only while the feature is on.
CREATE TABLE public.recommendation_results (
  customer_id uuid NOT NULL REFERENCES public.profiles(id) ON DELETE CASCADE,
  product_id uuid NOT NULL REFERENCES public.products(id) ON DELETE CASCADE,
  suggested_at timestamptz NOT NULL DEFAULT now(),
  ordered_at timestamptz,
  order_id uuid REFERENCES public.orders(id) ON DELETE SET NULL,
  PRIMARY KEY (customer_id, product_id)
);

-- No direct access for anyone: only the functions below read or write these tables.
ALTER TABLE public.recommendation_settings ENABLE ROW LEVEL SECURITY;
ALTER TABLE public.recommendation_hidden_products ENABLE ROW LEVEL SECURITY;
ALTER TABLE public.recommendation_pairs ENABLE ROW LEVEL SECURITY;
ALTER TABLE public.recommendation_popular ENABLE ROW LEVEL SECURITY;
ALTER TABLE public.customer_recommendations ENABLE ROW LEVEL SECURITY;
ALTER TABLE public.recommendation_results ENABLE ROW LEVEL SECURITY;
REVOKE ALL ON public.recommendation_settings, public.recommendation_hidden_products, public.recommendation_pairs,
  public.recommendation_popular, public.customer_recommendations, public.recommendation_results FROM PUBLIC, anon, authenticated;

-- What was really bought: cancelled, rejected and failed orders, removed lines and free gifts do not count.
CREATE FUNCTION public.recommendation_purchases()
RETURNS TABLE (order_id uuid, customer_id uuid, product_id uuid, bought_at timestamptz)
LANGUAGE sql STABLE SECURITY DEFINER SET search_path = ''
AS $$
  SELECT DISTINCT o.id, o.customer_id, oi.product_id, o.created_at
  FROM public.orders o
  JOIN public.order_items oi ON oi.order_id = o.id
  WHERE o.status::text NOT IN ('cancelled', 'rejected', 'delivery_failed')
    AND oi.removed_at IS NULL AND NOT oi.is_free_item AND oi.product_id IS NOT NULL
$$;

-- Three simple signals: bought together with the customer's items, the customer's usual
-- categories, and what is popular in the shop. Items already bought are left to "Buy Again".
CREATE FUNCTION public.refresh_recommendations()
RETURNS integer
LANGUAGE plpgsql SECURITY DEFINER SET search_path = ''
AS $$
DECLARE
  v_settings public.recommendation_settings;
  v_customers integer;
BEGIN
  PERFORM pg_advisory_xact_lock(hashtext('refresh_recommendations'));
  SELECT * INTO v_settings FROM public.recommendation_settings;

  -- Mark suggestions that were ordered since, before the list below is replaced.
  UPDATE public.recommendation_results r
     SET ordered_at = b.bought_at, order_id = b.order_id
    FROM (SELECT DISTINCT ON (p.customer_id, p.product_id) p.*
            FROM public.recommendation_purchases() p
            JOIN public.recommendation_results x
              ON x.customer_id = p.customer_id AND x.product_id = p.product_id AND p.bought_at > x.suggested_at
           ORDER BY p.customer_id, p.product_id, p.bought_at) b
   WHERE r.customer_id = b.customer_id AND r.product_id = b.product_id AND r.ordered_at IS NULL;

  DELETE FROM public.recommendation_pairs WHERE true;
  INSERT INTO public.recommendation_pairs (product_id, other_id, orders_together, strength)
  WITH b AS (SELECT * FROM public.recommendation_purchases()),
  n AS (SELECT product_id, count(DISTINCT order_id) AS orders FROM b GROUP BY 1),
  t AS (SELECT x.product_id, y.product_id AS other_id, count(DISTINCT x.order_id)::integer AS c
          FROM b x JOIN b y ON y.order_id = x.order_id AND y.product_id <> x.product_id GROUP BY 1, 2)
  -- Seen together once may be chance, so a pair counts more the more often it repeats.
  SELECT t.product_id, t.other_id, t.c,
         (t.c / sqrt(a.orders::double precision * z.orders)) * (t.c / (t.c + 2.0))
    FROM t JOIN n a ON a.product_id = t.product_id JOIN n z ON z.product_id = t.other_id;

  -- Different customers matter more than one customer ordering often; older orders fade.
  DELETE FROM public.recommendation_popular WHERE true;
  INSERT INTO public.recommendation_popular (product_id, customers, orders, strength)
  WITH s AS (
    SELECT product_id, count(DISTINCT customer_id)::integer AS customers, count(DISTINCT order_id)::integer AS orders,
           sum(exp(-extract(epoch FROM now() - bought_at) / (86400 * 60.0))) AS recent
      FROM public.recommendation_purchases() GROUP BY 1)
  SELECT product_id, customers, orders, (customers + 0.5 * recent) / max(customers + 0.5 * recent) OVER ()
    FROM s;

  DELETE FROM public.customer_recommendations WHERE true;
  INSERT INTO public.customer_recommendations (customer_id, product_id, place, score, reason, because_id)
  WITH b AS (SELECT * FROM public.recommendation_purchases()),
  mine AS (
    SELECT b.customer_id, b.product_id,
           -- Counts fully today, half after about six weeks.
           max(exp(-extract(epoch FROM now() - b.bought_at) / (86400 * 60.0))) AS fresh
      FROM b JOIN public.profiles f ON f.id = b.customer_id AND f.is_active GROUP BY 1, 2),
  offer AS (
    SELECT p.id, p.category_id FROM public.products p
     WHERE p.active AND p.available AND p.price_paise > 0
       AND NOT EXISTS (SELECT 1 FROM public.recommendation_hidden_products h WHERE h.product_id = p.id)),
  taste AS (
    SELECT m.customer_id, p.category_id, count(*)::double precision / sum(count(*)) OVER (PARTITION BY m.customer_id) AS share
      FROM mine m JOIN public.products p ON p.id = m.product_id WHERE p.category_id IS NOT NULL GROUP BY 1, 2),
  together AS (
    SELECT m.customer_id, r.other_id AS product_id, sum(r.strength * m.fresh) AS strength,
           (array_agg(m.product_id ORDER BY r.strength * m.fresh DESC, m.product_id))[1] AS because_id
      FROM mine m JOIN public.recommendation_pairs r ON r.product_id = m.product_id GROUP BY 1, 2),
  scored AS (
    SELECT c.customer_id, o.id AS product_id, o.category_id, t.because_id,
           2.0 * least(coalesce(t.strength, 0), 1) AS s_together,
           0.8 * coalesce(k.share, 0) AS s_category,
           0.5 * coalesce(w.strength, 0) AS s_popular
      FROM (SELECT DISTINCT customer_id FROM mine) c
      CROSS JOIN offer o
      LEFT JOIN together t ON t.customer_id = c.customer_id AND t.product_id = o.id
      LEFT JOIN taste k ON k.customer_id = c.customer_id AND k.category_id = o.category_id
      LEFT JOIN public.recommendation_popular w ON w.product_id = o.id
     -- Anything they ever ordered, even in a cancelled order, is already on "Buy Again".
     WHERE NOT EXISTS (SELECT 1 FROM public.orders q JOIN public.order_items i ON i.order_id = q.id
                        WHERE q.customer_id = c.customer_id AND i.product_id = o.id)),
  varied AS (
    -- At most four from one category, so the row is not ten kinds of chips.
    SELECT s.*, s_together + s_category + s_popular AS score,
           row_number() OVER (PARTITION BY customer_id, category_id
                              ORDER BY s_together + s_category + s_popular DESC, product_id) AS nth
      FROM scored s WHERE s_together + s_category + s_popular > 0),
  placed AS (
    SELECT v.*, row_number() OVER (PARTITION BY customer_id ORDER BY score DESC, product_id) AS place
      FROM varied v WHERE nth <= 4)
  SELECT customer_id, product_id, place, score,
         CASE WHEN s_together > 0 AND s_together >= s_category AND s_together >= s_popular THEN 'together'
              WHEN s_category >= s_popular THEN 'category' ELSE 'popular' END,
         CASE WHEN s_together > 0 AND s_together >= s_category AND s_together >= s_popular THEN because_id END
    FROM placed
   -- Twice as many as shown, so the row stays full when something sells out.
   WHERE place <= 40;
  SELECT count(DISTINCT customer_id) INTO v_customers FROM public.customer_recommendations;

  IF v_settings.enabled THEN
    INSERT INTO public.recommendation_results (customer_id, product_id)
    SELECT customer_id, product_id FROM public.customer_recommendations WHERE place <= v_settings.item_count
    ON CONFLICT DO NOTHING;
  END IF;

  UPDATE public.recommendation_settings SET refreshed_at = now() WHERE id;
  RETURN v_customers;
END;
$$;

-- The Home row for whoever is asking. It takes no customer id, so nobody can ask for another's.
CREATE FUNCTION public.recommendation_section()
RETURNS jsonb
LANGUAGE plpgsql STABLE SECURITY DEFINER SET search_path = ''
AS $$
DECLARE
  v_settings public.recommendation_settings;
  v_user uuid := auth.uid();
  v_ids jsonb;
  v_title text;
BEGIN
  SELECT * INTO v_settings FROM public.recommendation_settings;
  IF NOT FOUND OR NOT v_settings.enabled THEN RETURN '[]'::jsonb; END IF;

  IF v_user IS NOT NULL THEN
    v_title := v_settings.title;
    SELECT jsonb_agg(q.product_id ORDER BY q.place) INTO v_ids FROM (
      SELECT r.product_id, r.place FROM public.customer_recommendations r
        JOIN public.products p ON p.id = r.product_id
       WHERE r.customer_id = v_user AND p.active AND p.available AND p.price_paise > 0 AND p.stock_qty >= p.min_qty
         AND NOT EXISTS (SELECT 1 FROM public.recommendation_hidden_products h WHERE h.product_id = p.id)
       ORDER BY r.place LIMIT v_settings.item_count) q;
  END IF;

  -- No orders yet, or almost everything already bought: show what is popular instead.
  IF coalesce(jsonb_array_length(v_ids), 0) < 3 AND v_settings.show_popular THEN
    v_title := v_settings.popular_title;
    SELECT jsonb_agg(q.product_id ORDER BY q.strength DESC, q.product_id) INTO v_ids FROM (
      SELECT w.product_id, w.strength FROM public.recommendation_popular w
        JOIN public.products p ON p.id = w.product_id
       WHERE p.active AND p.available AND p.price_paise > 0 AND p.stock_qty >= p.min_qty
         AND NOT EXISTS (SELECT 1 FROM public.recommendation_hidden_products h WHERE h.product_id = p.id)
       ORDER BY w.strength DESC, w.product_id LIMIT v_settings.item_count) q;
  END IF;

  -- One or two lonely items look like a mistake.
  IF coalesce(jsonb_array_length(v_ids), 0) < 3 THEN RETURN '[]'::jsonb; END IF;
  RETURN jsonb_build_array(jsonb_build_object(
    'id', '5ec0aaaa-0000-4000-8000-000000000001', 'title', v_title, 'subtitle', NULL,
    'section_type', 'products', 'updated_at', v_settings.refreshed_at, 'item_ids', v_ids));
END;
$$;

CREATE OR REPLACE FUNCTION public.get_storefront(p_page text)
 RETURNS jsonb
 LANGUAGE sql
 STABLE
 SET search_path TO 'public', 'pg_temp'
AS $function$
  -- This customer's own suggestions come first; '[]' while the feature is off.
  SELECT CASE WHEN p_page = 'home' THEN public.recommendation_section() ELSE '[]'::jsonb END || coalesce(
    jsonb_agg(
      jsonb_build_object(
        'id',           s.id,
        'title',        s.title,
        'subtitle',     s.subtitle,
        'section_type', s.section_type,
        'updated_at',   s.updated_at,
        'item_ids',     i.item_ids
      ) ORDER BY s.sort_order
    ),
    '[]'::jsonb
  )
  FROM (
    SELECT sc.id, sc.title, sc.subtitle, sc.section_type, sc.updated_at, sc.sort_order
      FROM public.storefront_sections sc
     WHERE sc.page = p_page AND sc.active = true
  ) s
  LEFT JOIN LATERAL (
    SELECT coalesce(
             jsonb_agg(
               coalesce(it.product_id, it.category_id)
               ORDER BY it.sort_order
             ),
             '[]'::jsonb
           ) AS item_ids
      FROM public.storefront_section_items it
     WHERE it.section_id = s.id
  ) i ON TRUE
$function$;

-- Everything the web page shows, in one read.
CREATE FUNCTION public.get_recommendation_report()
RETURNS jsonb
LANGUAGE plpgsql STABLE SECURITY DEFINER SET search_path = ''
AS $$
BEGIN
  IF public.current_role()::text <> 'manager' THEN
    RAISE EXCEPTION 'Only a manager can see recommendations' USING ERRCODE = '42501';
  END IF;
  RETURN jsonb_build_object(
    'settings', (SELECT to_jsonb(s) - 'id' - 'updated_by' FROM public.recommendation_settings s),
    'numbers', jsonb_build_object(
      'orders', (SELECT count(DISTINCT order_id) FROM public.recommendation_purchases()),
      'customers', (SELECT count(DISTINCT customer_id) FROM public.recommendation_purchases()),
      'suggested', (SELECT count(*) FROM public.recommendation_results),
      'suggested_customers', (SELECT count(DISTINCT customer_id) FROM public.recommendation_results),
      'ordered', (SELECT count(*) FROM public.recommendation_results WHERE ordered_at IS NOT NULL)),
    'popular', coalesce((SELECT jsonb_agg(to_jsonb(t) ORDER BY t.strength DESC, t.name) FROM (
      SELECT w.product_id, btrim(p.name) AS name, p.image_path, w.customers, w.orders, w.strength,
             EXISTS (SELECT 1 FROM public.recommendation_hidden_products h WHERE h.product_id = p.id) AS hidden
        FROM public.recommendation_popular w JOIN public.products p ON p.id = w.product_id
       ORDER BY w.strength DESC, p.name LIMIT 15) t), '[]'::jsonb),
    'pairs', coalesce((SELECT jsonb_agg(to_jsonb(t) ORDER BY t.orders_together DESC, t.strength DESC, t.name) FROM (
      SELECT btrim(a.name) AS name, btrim(b.name) AS other, r.orders_together, r.strength
        FROM public.recommendation_pairs r JOIN public.products a ON a.id = r.product_id JOIN public.products b ON b.id = r.other_id
       WHERE r.product_id < r.other_id AND r.orders_together >= 2
       ORDER BY r.orders_together DESC, r.strength DESC, a.name LIMIT 20) t), '[]'::jsonb),
    'hidden', coalesce((SELECT jsonb_agg(jsonb_build_object('product_id', p.id, 'name', btrim(p.name)) ORDER BY p.name)
      FROM public.recommendation_hidden_products h JOIN public.products p ON p.id = h.product_id), '[]'::jsonb),
    'customers', coalesce((SELECT jsonb_agg(to_jsonb(t) ORDER BY t.last_order DESC) FROM (
      SELECT c.customer_id, coalesce(nullif(btrim(f.display_name), ''), 'Customer') AS name, c.orders, c.last_order,
             (SELECT jsonb_agg(jsonb_build_object('name', x.name, 'times', x.times) ORDER BY x.times DESC, x.name) FROM (
                SELECT btrim(p.name) AS name, count(*) AS times FROM public.recommendation_purchases() b
                  JOIN public.products p ON p.id = b.product_id WHERE b.customer_id = c.customer_id
                 GROUP BY 1 ORDER BY 2 DESC, 1 LIMIT 5) x) AS buys,
             coalesce((SELECT jsonb_agg(jsonb_build_object('product_id', p.id, 'name', btrim(p.name), 'reason', r.reason,
                                                  'because', btrim(z.name), 'category', k.name) ORDER BY r.place)
                FROM public.customer_recommendations r JOIN public.products p ON p.id = r.product_id
                LEFT JOIN public.products z ON z.id = r.because_id LEFT JOIN public.categories k ON k.id = p.category_id
               WHERE r.customer_id = c.customer_id AND r.place <= (SELECT item_count FROM public.recommendation_settings)), '[]'::jsonb) AS suggestions
        FROM (SELECT customer_id, count(DISTINCT order_id) AS orders, max(bought_at) AS last_order
                FROM public.recommendation_purchases() GROUP BY 1 ORDER BY 3 DESC LIMIT 100) c
        JOIN public.profiles f ON f.id = c.customer_id AND f.is_active) t), '[]'::jsonb));
END;
$$;

CREATE FUNCTION public.save_recommendation_settings(
  p_enabled boolean, p_title text, p_popular_title text, p_show_popular boolean, p_item_count integer)
RETURNS jsonb
LANGUAGE plpgsql SECURITY DEFINER SET search_path = ''
AS $$
BEGIN
  IF public.current_role()::text <> 'manager' THEN
    RAISE EXCEPTION 'Only a manager can change recommendations' USING ERRCODE = '42501';
  END IF;
  IF char_length(btrim(coalesce(p_title, ''))) NOT BETWEEN 1 AND 40
     OR char_length(btrim(coalesce(p_popular_title, ''))) NOT BETWEEN 1 AND 40 THEN
    RETURN jsonb_build_object('error', 'INVALID_TITLE', 'message', 'Each heading must be 1 to 40 characters.');
  END IF;
  IF p_item_count IS NULL OR p_item_count NOT BETWEEN 4 AND 20 THEN
    RETURN jsonb_build_object('error', 'INVALID_COUNT', 'message', 'Show between 4 and 20 items.');
  END IF;
  UPDATE public.recommendation_settings
     SET enabled = coalesce(p_enabled, false), title = btrim(p_title), popular_title = btrim(p_popular_title),
         show_popular = coalesce(p_show_popular, true), item_count = p_item_count, updated_at = now(), updated_by = auth.uid()
   WHERE id;
  PERFORM public.refresh_recommendations();
  RETURN jsonb_build_object('success', true);
END;
$$;

CREATE FUNCTION public.set_recommendation_hidden(p_product_id uuid, p_hidden boolean)
RETURNS jsonb
LANGUAGE plpgsql SECURITY DEFINER SET search_path = ''
AS $$
BEGIN
  IF public.current_role()::text <> 'manager' THEN
    RAISE EXCEPTION 'Only a manager can change recommendations' USING ERRCODE = '42501';
  END IF;
  IF NOT EXISTS (SELECT 1 FROM public.products WHERE id = p_product_id) THEN
    RETURN jsonb_build_object('error', 'NOT_FOUND', 'message', 'This item no longer exists.');
  END IF;
  IF p_hidden THEN
    INSERT INTO public.recommendation_hidden_products (product_id, hidden_by) VALUES (p_product_id, auth.uid()) ON CONFLICT DO NOTHING;
  ELSE
    DELETE FROM public.recommendation_hidden_products WHERE product_id = p_product_id;
  END IF;
  PERFORM public.refresh_recommendations();
  RETURN jsonb_build_object('success', true);
END;
$$;

CREATE OR REPLACE FUNCTION public.purge_customer_data(p_user_id uuid)
 RETURNS void
 LANGUAGE plpgsql
 SECURITY DEFINER
 SET search_path TO ''
AS $function$
BEGIN
  INSERT INTO public.media_deletions (bucket, path)
  SELECT m.bucket, m.path
  FROM (
    SELECT 'order-images' AS bucket, o.image_path AS path
      FROM public.orders o WHERE o.customer_id = p_user_id
    UNION
    SELECT 'order-images', r.photo_path
      FROM public.product_requests r WHERE r.customer_id = p_user_id
    UNION
    SELECT 'order-proofs', p.path
      FROM public.order_proofs p JOIN public.orders o ON o.id = p.order_id
     WHERE o.customer_id = p_user_id
    UNION
    -- Uploads that were never attached to anything.
    SELECT s.bucket_id, s.name
      FROM storage.objects s
     WHERE s.bucket_id IN ('order-images', 'order-proofs')
       AND (storage.foldername(s.name))[1] = p_user_id::text
  ) m
  WHERE NULLIF(btrim(m.path), '') IS NOT NULL
  ON CONFLICT (bucket, path) DO NOTHING;

  UPDATE public.orders SET image_path = NULL
  WHERE customer_id = p_user_id AND image_path IS NOT NULL;
  DELETE FROM public.order_proofs
  WHERE order_id IN (SELECT id FROM public.orders WHERE customer_id = p_user_id);

  DELETE FROM public.product_requests WHERE customer_id = p_user_id;
  DELETE FROM public.order_reviews WHERE customer_id = p_user_id;
  DELETE FROM public.favourites WHERE customer_id = p_user_id;
  DELETE FROM public.stock_alerts WHERE user_id = p_user_id;
  DELETE FROM public.customer_recommendations WHERE customer_id = p_user_id;
  DELETE FROM public.recommendation_results WHERE customer_id = p_user_id;
  -- The phone must not get store announcements for an account that no longer exists.
  DELETE FROM public.device_tokens WHERE user_id = p_user_id;
  DELETE FROM public.push_queue
  WHERE user_id = p_user_id
     OR order_id IN (SELECT id FROM public.orders WHERE customer_id = p_user_id);
  DELETE FROM public.referral_codes WHERE user_id = p_user_id;
  UPDATE public.coupons SET active = false, updated_at = now()
  WHERE owner_user_id = p_user_id AND active;
END;
$function$;

REVOKE ALL ON FUNCTION public.recommendation_purchases() FROM PUBLIC, anon, authenticated;
REVOKE ALL ON FUNCTION public.refresh_recommendations() FROM PUBLIC, anon, authenticated;
REVOKE ALL ON FUNCTION public.recommendation_section() FROM PUBLIC;
GRANT EXECUTE ON FUNCTION public.recommendation_section() TO anon, authenticated;
REVOKE ALL ON FUNCTION public.get_recommendation_report() FROM PUBLIC, anon;
GRANT EXECUTE ON FUNCTION public.get_recommendation_report() TO authenticated;
REVOKE ALL ON FUNCTION public.save_recommendation_settings(boolean, text, text, boolean, integer) FROM PUBLIC, anon;
GRANT EXECUTE ON FUNCTION public.save_recommendation_settings(boolean, text, text, boolean, integer) TO authenticated;
REVOKE ALL ON FUNCTION public.set_recommendation_hidden(uuid, boolean) FROM PUBLIC, anon;
GRANT EXECUTE ON FUNCTION public.set_recommendation_hidden(uuid, boolean) TO authenticated;

SELECT cron.unschedule('refresh-recommendations-hourly')
WHERE EXISTS (SELECT 1 FROM cron.job WHERE jobname = 'refresh-recommendations-hourly');
SELECT cron.schedule('refresh-recommendations-hourly', '7 * * * *', 'SELECT public.refresh_recommendations()');

-- Fill the report straight away. Customers see nothing until a manager switches it on.
SELECT public.refresh_recommendations();

NOTIFY pgrst, 'reload schema';

COMMIT;
