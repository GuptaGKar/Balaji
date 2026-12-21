-- Search by any name a customer knows (owner request 2026-12-21): "chini" finds Sugar,
-- "chawal ka atta" finds Rice Flour.
--
-- Two sources, both edited in the admin site:
--   search_synonyms       words that mean the same thing, applied to every product;
--   products.other_names  extra names for one product, for what a shared word cannot say.
-- They only decide what a search finds. Prices, stock and orders never read them.
BEGIN;

CREATE OR REPLACE FUNCTION public.clean_search_words(p_words text[])
RETURNS text[]
LANGUAGE sql
IMMUTABLE
SET search_path = ''
AS $$
  -- Lower case, single spaces, one Unicode form, no blanks or repeats, in the order typed.
  SELECT COALESCE(array_agg(w ORDER BY first_at), '{}')
  FROM (
    SELECT w, min(at) AS first_at
    FROM unnest(COALESCE(p_words, '{}')) WITH ORDINALITY AS t(raw, at),
         LATERAL (SELECT left(btrim(regexp_replace(lower(normalize(COALESCE(raw, ''), NFC)), '\s+', ' ', 'g')), 60)) AS c(w)
    WHERE w <> ''
    GROUP BY w
  ) cleaned;
$$;
REVOKE ALL ON FUNCTION public.clean_search_words(text[]) FROM PUBLIC;
GRANT EXECUTE ON FUNCTION public.clean_search_words(text[]) TO authenticated;

CREATE TABLE IF NOT EXISTS public.search_synonyms (
  id uuid PRIMARY KEY DEFAULT gen_random_uuid(),
  words text[] NOT NULL CHECK (cardinality(words) BETWEEN 2 AND 20),
  updated_at timestamptz NOT NULL DEFAULT now()
);
ALTER TABLE public.search_synonyms ENABLE ROW LEVEL SECURITY;
REVOKE ALL ON public.search_synonyms FROM PUBLIC, anon, authenticated;
GRANT SELECT ON public.search_synonyms TO anon, authenticated;
CREATE POLICY search_synonyms_read ON public.search_synonyms
  FOR SELECT TO anon, authenticated USING (true);

ALTER TABLE public.products
  ADD COLUMN IF NOT EXISTS other_names text[] NOT NULL DEFAULT '{}';
ALTER TABLE public.products
  ADD CONSTRAINT products_other_names_limit CHECK (cardinality(other_names) <= 20);
COMMENT ON COLUMN public.products.other_names IS
  'Other names customers search for this product by. Search only; never shown on bills.';
-- products has column-level write grants, so a new column needs its own.
GRANT INSERT (other_names), UPDATE (other_names) ON public.products TO authenticated;

CREATE OR REPLACE FUNCTION public.clean_product_other_names()
RETURNS trigger
LANGUAGE plpgsql
SECURITY DEFINER
SET search_path = ''
AS $$
BEGIN
  NEW.other_names := public.clean_search_words(NEW.other_names);
  RETURN NEW;
END;
$$;
REVOKE ALL ON FUNCTION public.clean_product_other_names() FROM PUBLIC, anon, authenticated;
CREATE TRIGGER products_clean_other_names
  BEFORE INSERT OR UPDATE OF other_names ON public.products
  FOR EACH ROW EXECUTE FUNCTION public.clean_product_other_names();

/* Everything an app needs to search by other names, in one optional request. */
CREATE OR REPLACE FUNCTION public.get_search_words()
RETURNS jsonb
LANGUAGE sql
STABLE
SET search_path = ''
AS $$
  SELECT jsonb_build_object(
    'groups', COALESCE((SELECT jsonb_agg(to_jsonb(s.words) ORDER BY s.words[1])
                        FROM public.search_synonyms s), '[]'::jsonb),
    'products', COALESCE((SELECT jsonb_object_agg(p.id, to_jsonb(p.other_names))
                          FROM public.products p
                          WHERE p.active AND p.available AND cardinality(p.other_names) > 0), '{}'::jsonb));
$$;
REVOKE ALL ON FUNCTION public.get_search_words() FROM PUBLIC;
GRANT EXECUTE ON FUNCTION public.get_search_words() TO anon, authenticated;

CREATE OR REPLACE FUNCTION public.save_search_synonym(p_words text[], p_id uuid DEFAULT NULL)
RETURNS jsonb
LANGUAGE plpgsql
SECURITY DEFINER
SET search_path = ''
AS $$
DECLARE
  v_words text[] := public.clean_search_words(p_words);
  v_id uuid;
BEGIN
  IF public."current_role"() IS DISTINCT FROM 'manager'::public.user_role THEN
    RETURN jsonb_build_object('error', 'FORBIDDEN', 'message', 'Only a manager can change search words.');
  END IF;
  IF cardinality(v_words) < 2 THEN
    RETURN jsonb_build_object('error', 'VALIDATION_FAILED', 'message', 'Enter at least two different names.');
  END IF;
  IF cardinality(v_words) > 20 THEN
    RETURN jsonb_build_object('error', 'VALIDATION_FAILED', 'message', 'Use up to 20 names in one list.');
  END IF;
  IF p_id IS NULL THEN
    INSERT INTO public.search_synonyms (words) VALUES (v_words) RETURNING id INTO v_id;
  ELSE
    UPDATE public.search_synonyms SET words = v_words, updated_at = now() WHERE id = p_id RETURNING id INTO v_id;
    IF v_id IS NULL THEN
      RETURN jsonb_build_object('error', 'NOT_FOUND', 'message', 'This list was already removed.');
    END IF;
  END IF;
  RETURN jsonb_build_object('id', v_id, 'words', to_jsonb(v_words));
END;
$$;
REVOKE ALL ON FUNCTION public.save_search_synonym(text[], uuid) FROM PUBLIC, anon;
GRANT EXECUTE ON FUNCTION public.save_search_synonym(text[], uuid) TO authenticated;

CREATE OR REPLACE FUNCTION public.delete_search_synonym(p_id uuid)
RETURNS jsonb
LANGUAGE plpgsql
SECURITY DEFINER
SET search_path = ''
AS $$
BEGIN
  IF public."current_role"() IS DISTINCT FROM 'manager'::public.user_role THEN
    RETURN jsonb_build_object('error', 'FORBIDDEN', 'message', 'Only a manager can change search words.');
  END IF;
  DELETE FROM public.search_synonyms WHERE id = p_id;
  RETURN jsonb_build_object('success', true);
END;
$$;
REVOKE ALL ON FUNCTION public.delete_search_synonym(uuid) FROM PUBLIC, anon;
GRANT EXECUTE ON FUNCTION public.delete_search_synonym(uuid) TO authenticated;

-- Counter billing finds products by the same words. The signature is unchanged.
CREATE OR REPLACE FUNCTION public.pos_search_products(p_query text DEFAULT ''::text)
RETURNS TABLE(id uuid, sku text, name text, quantity_type public.quantity_type, price_paise bigint, price_basis_qty bigint, unit_label text, step_qty bigint, min_qty bigint, max_qty bigint, stock_qty bigint, available boolean)
LANGUAGE plpgsql
STABLE SECURITY DEFINER
SET search_path TO ''
AS $$
DECLARE
  v_role public.user_role := public.current_role();
  v_query text := btrim(COALESCE(p_query, ''));
  v_term text := '%' || v_query || '%';
  v_word text := COALESCE((public.clean_search_words(ARRAY[v_query]))[1], '');
  v_same text[];
BEGIN
  IF v_role NOT IN ('staff', 'manager') THEN
    RAISE EXCEPTION 'FORBIDDEN: staff or manager required' USING ERRCODE = '42501';
  END IF;

  SELECT COALESCE(array_agg(DISTINCT w), '{}') INTO v_same
  FROM public.search_synonyms s, unnest(s.words) AS w
  WHERE v_word = ANY (s.words) AND w <> v_word;

  RETURN QUERY
  SELECT p.id, p.sku, p.name, p.quantity_type, p.price_paise,
         p.price_basis_qty, p.unit_label, p.step_qty, p.min_qty, p.max_qty,
         p.stock_qty, p.available
  FROM public.products p
  WHERE p.active
    AND (v_query = ''
         OR p.name ILIKE v_term
         OR p.sku ILIKE v_term
         OR EXISTS (SELECT 1 FROM unnest(p.other_names) AS o WHERE o ILIKE v_term)
         -- Whole words only, so "tel" (oil) does not also list every "foil".
         OR EXISTS (SELECT 1 FROM unnest(v_same) AS w
                    WHERE strpos(' ' || regexp_replace(lower(p.name), '[^[:alnum:]]+', ' ', 'g') || ' ', ' ' || w || ' ') > 0))
  ORDER BY p.name
  LIMIT 50;
END;
$$;

-- A starting list for this catalogue. Each line is words for the same thing, not merely similar
-- things: "shakkar" is jaggery powder here, so it is not listed with sugar.
INSERT INTO public.search_synonyms (words)
SELECT public.clean_search_words(v.words) FROM (VALUES
  (ARRAY['sugar', 'chini', 'cheeni', 'चीनी']),
  (ARRAY['powdered sugar', 'bura', 'boora', 'बूरा']),
  (ARRAY['khand', 'khaand', 'खांड']),
  (ARRAY['jaggery', 'gud', 'gur', 'गुड़']),
  (ARRAY['jaggery powder', 'shakkar', 'शक्कर']),
  (ARRAY['salt', 'namak', 'नमक']),
  (ARRAY['rock salt', 'sendha namak', 'vrat ka namak', 'सेंधा नमक']),
  (ARRAY['baking soda', 'khane ka soda', 'meetha soda', 'खाने का सोडा']),
  (ARRAY['flour', 'atta', 'aata', 'आटा']),
  (ARRAY['wheat', 'gehu', 'gehun', 'गेहूं', 'गेहूँ']),
  (ARRAY['wheat flour', 'gehu ka atta', 'gehun ka atta', 'chakki atta', 'गेहूं का आटा']),
  (ARRAY['rice', 'chawal', 'chaval', 'चावल']),
  (ARRAY['rice flour', 'chawal ka atta', 'चावल का आटा']),
  (ARRAY['gram flour', 'chickpea flour', 'besan', 'बेसन']),
  (ARRAY['refined flour', 'all purpose flour', 'maida', 'मैदा']),
  (ARRAY['semolina', 'suji', 'sooji', 'rava', 'rawa', 'सूजी']),
  (ARRAY['maize flour', 'makki flour', 'makki ka atta', 'मक्की का आटा']),
  (ARRAY['millet flour', 'bajra atta', 'bajre ka atta', 'बाजरे का आटा']),
  (ARRAY['buckwheat flour', 'kuttu ka atta', 'कुट्टू का आटा']),
  (ARRAY['arrowroot', 'ararot', 'arharot', 'अरारोट']),
  (ARRAY['sago', 'tapioca', 'sabudana', 'sabut dana', 'साबूदाना']),
  (ARRAY['broken wheat', 'dalia', 'daliya', 'दलिया']),
  (ARRAY['flattened rice', 'poha', 'पोहा']),
  (ARRAY['vermicelli', 'seviyan', 'sevai', 'semiya', 'jawe', 'सेवई']),
  (ARRAY['macaroni', 'macroni', 'मैकरोनी']),
  (ARRAY['lentils', 'dal', 'daal', 'दाल']),
  (ARRAY['pigeon pea', 'toor dal', 'tur dal', 'arhar dal', 'arhar', 'अरहर दाल']),
  (ARRAY['chickpeas', 'chole', 'chhole', 'kabuli chana', 'छोले']),
  (ARRAY['black chickpeas', 'kala chana', 'काला चना']),
  (ARRAY['split chickpeas', 'chana dal', 'चना दाल']),
  (ARRAY['kidney beans', 'rajma', 'राजमा']),
  (ARRAY['green gram', 'moong', 'mung', 'मूंग']),
  (ARRAY['black gram', 'urad', 'उड़द']),
  (ARRAY['red lentil', 'masoor', 'masur', 'malka', 'मसूर']),
  (ARRAY['peas', 'matar', 'mutter', 'मटर']),
  (ARRAY['soya chunks', 'soya badi', 'soyabean badiya', 'सोया बड़ी']),
  (ARRAY['milk', 'doodh', 'dudh', 'दूध']),
  (ARRAY['curd', 'yogurt', 'dahi', 'दही']),
  (ARRAY['cottage cheese', 'paneer', 'panneer', 'पनीर']),
  (ARRAY['butter', 'makhan', 'मक्खन']),
  (ARRAY['clarified butter', 'ghee', 'घी']),
  (ARRAY['oil', 'tel', 'तेल']),
  (ARRAY['mustard oil', 'sarson ka tel', 'sarso ka tel', 'सरसों का तेल']),
  (ARRAY['groundnut oil', 'peanut oil', 'mungfali ka tel', 'मूंगफली का तेल']),
  (ARRAY['mustard', 'sarson', 'sarso', 'rai', 'सरसों', 'राई']),
  (ARRAY['peanuts', 'groundnut', 'mungfali', 'moongfali', 'मूंगफली']),
  (ARRAY['almonds', 'badam', 'बादाम']),
  (ARRAY['cashew', 'kaju', 'काजू']),
  (ARRAY['raisins', 'kishmish', 'किशमिश']),
  (ARRAY['dates', 'khajur', 'khajoor', 'खजूर']),
  (ARRAY['dry dates', 'chuwara', 'chuara', 'chhuhara', 'छुहारा']),
  (ARRAY['coconut', 'nariyal', 'नारियल']),
  (ARRAY['desiccated coconut', 'coconut powder', 'gole ka burada', 'nariyal ka burada', 'नारियल का बुरादा']),
  (ARRAY['fox nuts', 'makhana', 'मखाना']),
  (ARRAY['melon seeds', 'magaz', 'मगज']),
  (ARRAY['sesame', 'til', 'तिल']),
  (ARRAY['tea', 'chai', 'chai patti', 'चाय']),
  (ARRAY['coffee', 'कॉफी']),
  (ARRAY['bread', 'double roti', 'ब्रेड']),
  (ARRAY['biscuits', 'biscuit', 'cookies', 'बिस्कुट']),
  (ARRAY['toffee', 'candy', 'टॉफी']),
  (ARRAY['potato', 'aloo', 'aaloo', 'alu', 'आलू']),
  (ARRAY['onion', 'pyaz', 'pyaaz', 'kanda', 'प्याज']),
  (ARRAY['garlic', 'lahsun', 'lehsun', 'लहसुन']),
  (ARRAY['tomato', 'tamatar', 'टमाटर']),
  (ARRAY['ginger', 'adrak', 'अदरक']),
  (ARRAY['lemon', 'nimbu', 'नींबू']),
  (ARRAY['banana', 'kela', 'केला']),
  (ARRAY['eggs', 'anda', 'ande', 'अंडा']),
  (ARRAY['chilli', 'chili', 'mirch', 'मिर्च']),
  (ARRAY['green chilli', 'hari mirch', 'हरी मिर्च']),
  (ARRAY['red chilli', 'lal mirch', 'mirch laal', 'लाल मिर्च']),
  (ARRAY['coriander', 'dhaniya', 'dhania', 'धनिया']),
  (ARRAY['cumin', 'jeera', 'zeera', 'जीरा']),
  (ARRAY['turmeric', 'haldi', 'हल्दी']),
  (ARRAY['black pepper', 'kali mirch', 'काली मिर्च']),
  (ARRAY['cloves', 'clove', 'laung', 'लौंग']),
  (ARRAY['cardamom', 'elaichi', 'ilaichi', 'इलायची']),
  (ARRAY['black cardamom', 'badi elaichi', 'बड़ी इलायची']),
  (ARRAY['cinnamon', 'dalchini', 'दालचीनी']),
  (ARRAY['nutmeg', 'jaifal', 'jayfal', 'जायफल']),
  (ARRAY['mace', 'javitri', 'jaivitri', 'जावित्री']),
  (ARRAY['carom seeds', 'ajwain', 'अजवाइन']),
  (ARRAY['fennel', 'saunf', 'सौंफ']),
  (ARRAY['fenugreek', 'methi', 'मेथी']),
  (ARRAY['asafoetida', 'hing', 'heeng', 'हींग']),
  (ARRAY['tamarind', 'imli', 'इमली']),
  (ARRAY['dry mango powder', 'amchur', 'अमचूर']),
  (ARRAY['long pepper', 'pipal', 'पीपल']),
  (ARRAY['spices', 'masala', 'masale', 'मसाला']),
  (ARRAY['pickle', 'achar', 'aachar', 'अचार']),
  (ARRAY['papad', 'poppadom', 'पापड़']),
  (ARRAY['vinegar', 'sirka', 'सिरका']),
  (ARRAY['gooseberry', 'amla', 'आंवला']),
  (ARRAY['soap', 'sabun', 'साबुन']),
  (ARRAY['detergent', 'washing powder', 'kapde dhone ka powder', 'कपड़े धोने का पाउडर']),
  (ARRAY['dishwash', 'bartan ka sabun', 'बर्तन का साबुन']),
  (ARRAY['floor cleaner', 'floor cleanser', 'phenyl', 'फिनाइल']),
  (ARRAY['toothpaste', 'dant manjan', 'टूथपेस्ट']),
  (ARRAY['shampoo', 'hair cleanser', 'शैम्पू']),
  (ARRAY['mosquito', 'machhar', 'मच्छर']),
  (ARRAY['matchbox', 'machis', 'maachis', 'माचिस']),
  (ARRAY['incense sticks', 'prayer sticks', 'agarbatti', 'अगरबत्ती']),
  (ARRAY['battery', 'cell', 'बैटरी'])
) AS v(words)
WHERE NOT EXISTS (SELECT 1 FROM public.search_synonyms);

-- Packs of wheat flour named only by brand.
UPDATE public.products
SET other_names = ARRAY['gehu ka atta', 'wheat flour', 'गेहूं का आटा']
WHERE cardinality(other_names) = 0
  AND (name ILIKE 'Aashirvaad Atta%' OR name ILIKE 'Fortune Chakki%Atta%');

NOTIFY pgrst, 'reload schema';

COMMIT;
