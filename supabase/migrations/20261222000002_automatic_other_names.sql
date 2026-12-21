-- Automatic other names (owner request 2026-12-21): "Harpic" is also "toilet cleaner".
--
-- search_synonyms says two words mean the same thing. A rule is one-way: products whose name has
-- one of `match` are also known by `names`, but searching "harpic" must not list every cleaner.
-- The admin site suggests these names while a product is typed and for products without any; the
-- manager can change them, and what is saved is the ordinary products.other_names.
BEGIN;

CREATE TABLE IF NOT EXISTS public.auto_name_rules (
  id uuid PRIMARY KEY DEFAULT gen_random_uuid(),
  match text[] NOT NULL CHECK (cardinality(match) BETWEEN 1 AND 20),
  names text[] NOT NULL CHECK (cardinality(names) BETWEEN 1 AND 20),
  updated_at timestamptz NOT NULL DEFAULT now()
);
ALTER TABLE public.auto_name_rules ENABLE ROW LEVEL SECURITY;
REVOKE ALL ON public.auto_name_rules FROM PUBLIC, anon, authenticated;
GRANT SELECT ON public.auto_name_rules TO authenticated;
CREATE POLICY auto_name_rules_read_staff ON public.auto_name_rules
  FOR SELECT TO authenticated
  USING ((SELECT public."current_role"())::text IN ('staff', 'manager'));

CREATE OR REPLACE FUNCTION public.save_auto_name_rule(p_match text[], p_names text[], p_id uuid DEFAULT NULL)
RETURNS jsonb
LANGUAGE plpgsql
SECURITY DEFINER
SET search_path = ''
AS $$
DECLARE
  v_match text[] := public.clean_search_words(p_match);
  v_names text[] := public.clean_search_words(p_names);
  v_id uuid;
BEGIN
  IF public."current_role"() IS DISTINCT FROM 'manager'::public.user_role THEN
    RETURN jsonb_build_object('error', 'FORBIDDEN', 'message', 'Only a manager can change automatic names.');
  END IF;
  IF cardinality(v_match) NOT BETWEEN 1 AND 20 OR cardinality(v_names) NOT BETWEEN 1 AND 20 THEN
    RETURN jsonb_build_object('error', 'VALIDATION_FAILED',
      'message', 'Fill both boxes, with up to 20 names in each.');
  END IF;
  IF p_id IS NULL THEN
    INSERT INTO public.auto_name_rules (match, names) VALUES (v_match, v_names) RETURNING id INTO v_id;
  ELSE
    UPDATE public.auto_name_rules SET match = v_match, names = v_names, updated_at = now()
    WHERE id = p_id RETURNING id INTO v_id;
    IF v_id IS NULL THEN
      RETURN jsonb_build_object('error', 'NOT_FOUND', 'message', 'This rule was already removed.');
    END IF;
  END IF;
  RETURN jsonb_build_object('id', v_id);
END;
$$;
REVOKE ALL ON FUNCTION public.save_auto_name_rule(text[], text[], uuid) FROM PUBLIC, anon;
GRANT EXECUTE ON FUNCTION public.save_auto_name_rule(text[], text[], uuid) TO authenticated;

CREATE OR REPLACE FUNCTION public.delete_auto_name_rule(p_id uuid)
RETURNS jsonb
LANGUAGE plpgsql
SECURITY DEFINER
SET search_path = ''
AS $$
BEGIN
  IF public."current_role"() IS DISTINCT FROM 'manager'::public.user_role THEN
    RETURN jsonb_build_object('error', 'FORBIDDEN', 'message', 'Only a manager can change automatic names.');
  END IF;
  DELETE FROM public.auto_name_rules WHERE id = p_id;
  RETURN jsonb_build_object('success', true);
END;
$$;
REVOKE ALL ON FUNCTION public.delete_auto_name_rule(uuid) FROM PUBLIC, anon;
GRANT EXECUTE ON FUNCTION public.delete_auto_name_rule(uuid) TO authenticated;

-- Saves names for many products at once: {"<product id>": ["name", ...], ...}. With
-- p_only_empty, a product that someone named in the meantime is left alone.
CREATE OR REPLACE FUNCTION public.save_product_other_names(p_names jsonb, p_only_empty boolean DEFAULT false)
RETURNS jsonb
LANGUAGE plpgsql
SECURITY DEFINER
SET search_path = ''
AS $$
DECLARE
  v_saved integer;
BEGIN
  IF public."current_role"() IS DISTINCT FROM 'manager'::public.user_role THEN
    RETURN jsonb_build_object('error', 'FORBIDDEN', 'message', 'Only a manager can change product names.');
  END IF;
  IF jsonb_typeof(p_names) IS DISTINCT FROM 'object' THEN
    RETURN jsonb_build_object('error', 'VALIDATION_FAILED', 'message', 'Nothing to save.');
  END IF;
  IF EXISTS (SELECT 1 FROM jsonb_each(p_names) AS e
             WHERE CASE WHEN jsonb_typeof(e.value) = 'array' THEN jsonb_array_length(e.value) > 20 ELSE true END) THEN
    RETURN jsonb_build_object('error', 'VALIDATION_FAILED', 'message', 'Use up to 20 other names for a product.');
  END IF;
  UPDATE public.products p
  SET other_names = ARRAY(SELECT jsonb_array_elements_text(e.value)), updated_at = now()
  FROM jsonb_each(p_names) AS e
  WHERE p.id::text = e.key
    AND (NOT p_only_empty OR cardinality(p.other_names) = 0);
  GET DIAGNOSTICS v_saved = ROW_COUNT;
  RETURN jsonb_build_object('saved', v_saved);
END;
$$;
REVOKE ALL ON FUNCTION public.save_product_other_names(jsonb, boolean) FROM PUBLIC, anon;
GRANT EXECUTE ON FUNCTION public.save_product_other_names(jsonb, boolean) TO authenticated;

INSERT INTO public.auto_name_rules (match, names)
SELECT public.clean_search_words(v.match), public.clean_search_words(v.names) FROM (VALUES
  (ARRAY['harpic toilet', 'toilet cleaner'], ARRAY['toilet cleaner', 'toilet saaf karne wala', 'toilet liquid']),
  (ARRAY['harpic bathroom', 'bathroom cleaner'], ARRAY['bathroom cleaner', 'tiles cleaner', 'bathroom saaf karne wala']),
  (ARRAY['colin', 'glass cleaner'], ARRAY['glass cleaner', 'sheesha cleaner', 'kaanch saaf karne wala']),
  (ARRAY['vim', 'exo', 'pitambari'], ARRAY['bartan dhone wala', 'bartan ka sabun', 'dish wash']),
  (ARRAY['gainda', 'phenyl', 'lizol'], ARRAY['floor cleaner', 'pocha liquid', 'pocha lagane wala']),
  (ARRAY['all out', 'good knight', 'mortein', 'odomos'], ARRAY['mosquito repellent', 'machhar bhagane wala', 'machhar ki dawa']),
  (ARRAY['red hit', 'hit', 'baygon'], ARRAY['cockroach spray', 'kakroch spray', 'keede marne ka spray']),
  (ARRAY['comfort'], ARRAY['fabric softener', 'kapde softener', 'kapdo ki khushboo']),
  (ARRAY['ezee', 'matic liquid'], ARRAY['liquid detergent', 'kapde dhone ka liquid', 'washing liquid']),
  (ARRAY['fabric whitener', 'ujala', 'vanish'], ARRAY['neel', 'whitener', 'safed kapde']),
  (ARRAY['ariel', 'tide', 'detergent powder'], ARRAY['washing powder', 'kapde dhone ka powder', 'sarf']),
  (ARRAY['detergent bar', 'rin bar'], ARRAY['kapde dhone ka sabun', 'washing soap']),
  (ARRAY['aluminium foil', 'silver foil'], ARRAY['foil paper', 'silver foil', 'roti wrap']),
  (ARRAY['duracell', 'eveready', 'nippo'], ARRAY['remote cell', 'battery cell', 'ghadi ka cell']),
  (ARRAY['bulb'], ARRAY['light', 'balb', 'bijli ka bulb']),
  (ARRAY['napkin', 'tissue'], ARRAY['tissue paper', 'napkin paper']),
  (ARRAY['havan samagri'], ARRAY['hawan samagri', 'puja samagri', 'hawan ka saman']),
  (ARRAY['sambrani', 'guggal', 'dhoop'], ARRAY['dhoop', 'dhoopbatti', 'loban', 'guggul']),
  (ARRAY['pampers', 'huggies', 'mamypoko'], ARRAY['diaper', 'baby diaper', 'nappy']),
  (ARRAY['razor'], ARRAY['shaving razor', 'ustra', 'dadhi banane wala']),
  (ARRAY['face wash'], ARRAY['facewash', 'muh dhone wala', 'chehra dhone wala']),
  (ARRAY['hand wash'], ARRAY['handwash', 'haath dhone wala']),
  (ARRAY['navratan oil', 'hair oil'], ARRAY['hair oil', 'thanda tel', 'baalon ka tel', 'sir ka tel']),
  (ARRAY['shampoo', 'hair cleanser'], ARRAY['baal dhone wala', 'kesh shampoo']),
  (ARRAY['shampoo conditioner', 'hair conditioner'], ARRAY['hair conditioner']),
  (ARRAY['toothpaste'], ARRAY['paste', 'daant saaf karne wala', 'dant manjan']),
  (ARRAY['toothbrush'], ARRAY['brush', 'daant ka brush']),
  (ARRAY['dettol icy', 'dettol original', 'dove soap', 'lux', 'lifebuoy', 'godrej no 1', 'hamam', 'margo', 'pears', 'kanti body cleanser'], ARRAY['nahane ka sabun', 'bath soap', 'body soap']),
  (ARRAY['baby soap'], ARRAY['bachon ka sabun', 'baby sabun']),
  (ARRAY['gulcond', 'glucon', 'glucond'], ARRAY['glucose', 'glucon d', 'energy drink']),
  (ARRAY['sharbat', 'rose syrup'], ARRAY['gulab sharbat', 'rose sharbat', 'sherbet']),
  (ARRAY['amla juice'], ARRAY['amla ras', 'amle ka juice']),
  (ARRAY['custard powder'], ARRAY['custard']),
  (ARRAY['dairy whitener', 'milk powder'], ARRAY['milk powder', 'doodh powder', 'powder wala doodh']),
  (ARRAY['maggi 70 g', 'noodles', 'yippee'], ARRAY['noodles', 'instant noodles', '2 minute noodles', 'nudals']),
  (ARRAY['maggi masala'], ARRAY['magic masala', 'noodle masala']),
  (ARRAY['oregano'], ARRAY['pizza masala', 'pizza seasoning']),
  (ARRAY['mixed fruit jam', 'kissan jam', 'kisaan jam'], ARRAY['fruit jam', 'bread jam', 'jaam']),
  (ARRAY['burger buns', 'burger bun'], ARRAY['bun', 'pav', 'burger bread']),
  (ARRAY['brown bread'], ARRAY['atta bread']),
  (ARRAY['nescafe', 'bru'], ARRAY['instant coffee', 'coffee powder', 'kofi']),
  (ARRAY['mango pickle'], ARRAY['aam ka achar', 'aam achar']),
  (ARRAY['mixed pickle'], ARRAY['mix achar', 'mixed achar']),
  (ARRAY['chilli pickle'], ARRAY['mirch ka achar', 'hari mirch achar']),
  (ARRAY['murabba'], ARRAY['amle ka murabba', 'meetha amla']),
  (ARRAY['sabutdana papad'], ARRAY['sabudana papad', 'sago papad', 'vrat papad']),
  (ARRAY['chilli sauce'], ARRAY['chilli sos', 'mirchi sauce', 'chinese sauce']),
  (ARRAY['soya sauce'], ARRAY['soy sauce', 'soya sos', 'chinese sauce']),
  (ARRAY['snack sauce', 'ketchup', 'tomato sauce'], ARRAY['tomato sauce', 'ketchup', 'tamatar sauce']),
  (ARRAY['schezwan'], ARRAY['schezwan masala', 'chinese masala']),
  (ARRAY['soup'], ARRAY['soup packet', 'instant soup']),
  (ARRAY['peanut butter'], ARRAY['mungfali butter', 'peanut spread']),
  (ARRAY['oats'], ARRAY['jai', 'oatmeal']),
  (ARRAY['rusk'], ARRAY['toast', 'chai toast']),
  (ARRAY['butter bite', 'little hearts'], ARRAY['biscuit', 'cookies']),
  (ARRAY['chocopie'], ARRAY['choco pie', 'chocolate cake']),
  (ARRAY['dairy milk', '5 star', 'cadbury', 'kitkat', 'munch'], ARRAY['chocolate', 'choclate', 'chaklet']),
  (ARRAY['eclairs', 'alpenliebe', 'kismi', 'mango bite', 'mentos', 'londonderry', 'mazelo', 'fusion blueberry', 'choco hazelnut'], ARRAY['toffee', 'candy', 'meethi goli']),
  (ARRAY['lays', 'uncle chips', 'uncle spicy'], ARRAY['chips', 'aloo chips', 'potato chips', 'wafers']),
  (ARRAY['kurkure', 'mad angles', 'takatak'], ARRAY['chips', 'namkeen', 'snacks']),
  (ARRAY['bhujia'], ARRAY['bhujiya', 'sev', 'namkeen']),
  (ARRAY['all time mixture', 'lajawab mixture', 'shahi mixture', 'navratan mixture', 'navrattan', 'panchrattan', 'gathiya', 'bikano moong daal', 'haldiram moong dal'], ARRAY['namkeen', 'mixture', 'dalmoth']),
  (ARRAY['soan papdi'], ARRAY['sohan papdi', 'mithai', 'sweets']),
  (ARRAY['pani puri'], ARRAY['golgappa', 'gol gappe', 'puchka', 'batashe']),
  (ARRAY['kasuri methi'], ARRAY['kasoori methi', 'methi leaves']),
  (ARRAY['chhole masala'], ARRAY['chana masala', 'chole masala']),
  (ARRAY['paneer masala'], ARRAY['paneer sabji masala', 'sabzi masala']),
  (ARRAY['chicken masala'], ARRAY['meat masala', 'non veg masala']),
  (ARRAY['kali sarso'], ARRAY['black mustard seeds', 'kaali sarson']),
  (ARRAY['pili sarso'], ARRAY['yellow mustard seeds', 'peeli sarson']),
  (ARRAY['basmati', 'dawat'], ARRAY['basmati chawal', 'biryani rice', 'biryani chawal', 'pulao rice']),
  (ARRAY['tukda', 'mogra'], ARRAY['broken rice', 'toota chawal', 'tukda chawal']),
  (ARRAY['sona masoori'], ARRAY['sona masuri', 'chawal', 'rice']),
  (ARRAY['gud raab'], ARRAY['liquid jaggery', 'raab']),
  (ARRAY['soyabean chura'], ARRAY['soya granules', 'soya keema']),
  (ARRAY['desi masri'], ARRAY['masoor', 'masoor dal', 'kali masoor']),
  (ARRAY['moong chilka'], ARRAY['chilke wali moong dal', 'split green gram']),
  (ARRAY['soybean oil', 'refined oil'], ARRAY['refined oil', 'soya oil', 'khane ka tel', 'cooking oil']),
  (ARRAY['mustard oil', 'groundnut oil'], ARRAY['khane ka tel', 'cooking oil']),
  (ARRAY['desi ghee'], ARRAY['deshi ghee', 'asli ghee']),
  (ARRAY['cow s ghee', 'cow ghee'], ARRAY['gaay ka ghee', 'deshi ghee']),
  (ARRAY['saunf supari', 'supari mixture'], ARRAY['mouth freshener', 'mukhwas']),
  (ARRAY['soya mini chunks', 'nutrela'], ARRAY['soyabean badi', 'meal maker', 'soya vadi']),
  (ARRAY['sabut supari'], ARRAY['whole betel nut', 'puja supari'])
) AS v(match, names)
WHERE NOT EXISTS (SELECT 1 FROM public.auto_name_rules);

NOTIFY pgrst, 'reload schema';

COMMIT;
