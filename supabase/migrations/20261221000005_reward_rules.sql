-- Owner reward rules 2026-12-21: expiry is set per coupon on the web; the referrer's coupon
-- depends on how many referrals have been delivered; the new customer's coupon is set on the web.
-- Both programmes stay OFF until the owner switches them on.

ALTER TABLE public.scratch_card_rewards
  ADD COLUMN IF NOT EXISTS expiry_days integer CHECK (expiry_days > 0);
ALTER TABLE public.referral_settings
  ADD COLUMN IF NOT EXISTS referee_expiry_days integer CHECK (referee_expiry_days > 0);

CREATE TABLE IF NOT EXISTS public.referral_tiers (
  id uuid PRIMARY KEY DEFAULT gen_random_uuid(),
  referral_count integer NOT NULL UNIQUE CHECK (referral_count > 0),
  discount_type text NOT NULL
    CHECK (discount_type IN ('percent_off', 'rupees_off', 'free_delivery', 'free_item')),
  discount_value bigint NOT NULL DEFAULT 0 CHECK (discount_value >= 0),
  min_order_paise bigint NOT NULL DEFAULT 0 CHECK (min_order_paise >= 0),
  max_discount_paise bigint CHECK (max_discount_paise IS NULL OR max_discount_paise >= 0),
  free_item_product_ids uuid[] NOT NULL DEFAULT '{}',
  free_item_qty bigint NOT NULL DEFAULT 1 CHECK (free_item_qty > 0),
  expiry_days integer NOT NULL DEFAULT 30 CHECK (expiry_days > 0),
  active boolean NOT NULL DEFAULT true,
  created_at timestamptz NOT NULL DEFAULT now(),
  updated_at timestamptz NOT NULL DEFAULT now(),
  CONSTRAINT referral_tiers_percent_range
    CHECK (discount_type <> 'percent_off' OR (discount_value > 0 AND discount_value <= 100)),
  CONSTRAINT referral_tiers_paid_value
    CHECK (discount_type IN ('free_delivery', 'free_item') OR discount_value > 0),
  CONSTRAINT referral_tiers_free_item_check
    CHECK (discount_type <> 'free_item' OR cardinality(free_item_product_ids) > 0)
);

ALTER TABLE public.referral_tiers ENABLE ROW LEVEL SECURITY;
CREATE POLICY referral_tiers_read_staff ON public.referral_tiers
  FOR SELECT TO authenticated
  USING (public.current_role() IN ('manager'::public.user_role, 'staff'::public.user_role));
CREATE POLICY referral_tiers_manager_all ON public.referral_tiers
  FOR ALL TO authenticated
  USING (public.current_role() = 'manager'::public.user_role)
  WITH CHECK (public.current_role() = 'manager'::public.user_role);
REVOKE ALL ON public.referral_tiers FROM anon, authenticated;
GRANT SELECT, INSERT, UPDATE, DELETE ON public.referral_tiers TO authenticated;

CREATE TRIGGER set_updated_at_referral_tiers
  BEFORE UPDATE ON public.referral_tiers
  FOR EACH ROW EXECUTE FUNCTION public.set_updated_at();
CREATE TRIGGER audit_referral_tiers
  AFTER INSERT OR UPDATE OR DELETE ON public.referral_tiers
  FOR EACH ROW EXECUTE FUNCTION public.audit_trigger_fn();

-- The old single referrer reward becomes the coupon for the first referral.
INSERT INTO public.referral_tiers (referral_count, discount_type, discount_value, min_order_paise,
  max_discount_paise, free_item_product_ids, free_item_qty, expiry_days)
SELECT 1, referrer_reward_type, referrer_reward_value, referrer_min_order_paise,
  referrer_max_discount_paise, referrer_free_item_product_ids, referrer_free_item_qty, coupon_expiry_days
FROM public.referral_settings
ON CONFLICT (referral_count) DO NOTHING;

ALTER TABLE public.referral_rewards
  ADD COLUMN IF NOT EXISTS tier_count integer NOT NULL DEFAULT 0 CHECK (tier_count >= 0);
UPDATE public.referral_rewards SET tier_count = 1 WHERE role = 'referrer';
ALTER TABLE public.referral_rewards DROP CONSTRAINT IF EXISTS referral_rewards_user_id_role_key;
ALTER TABLE public.referral_rewards
  ADD CONSTRAINT referral_rewards_user_role_tier_key UNIQUE (user_id, role, tier_count);

DROP FUNCTION IF EXISTS public.grant_referral_reward(uuid, text, uuid, text, bigint, bigint, bigint, uuid[], bigint, integer);

CREATE OR REPLACE FUNCTION public.grant_referral_reward(p_user_id uuid, p_role text, p_redemption_id uuid, p_discount_type text, p_discount_value bigint, p_min_order_paise bigint, p_max_discount_paise bigint, p_free_item_product_ids uuid[], p_free_item_qty bigint, p_expiry_days integer, p_tier_count integer DEFAULT 0)
 RETURNS uuid
 LANGUAGE plpgsql
 SECURITY DEFINER
 SET search_path TO ''
AS $function$
DECLARE
  v_coupon public.coupons%ROWTYPE;
  v_reward_id uuid;
  v_source text;
  v_description text;
  v_prefix text;
BEGIN
  IF p_role NOT IN ('referrer', 'referee') THEN
    RAISE EXCEPTION 'Invalid referral role: %', p_role;
  END IF;
  IF p_discount_type = 'free_item' AND cardinality(COALESCE(p_free_item_product_ids, '{}'::uuid[])) = 0 THEN
    RAISE EXCEPTION 'Referral reward is configured as a free item without any gift products';
  END IF;
  IF EXISTS (SELECT 1 FROM public.referral_rewards WHERE user_id = p_user_id AND role = p_role AND tier_count = p_tier_count) THEN
    RETURN NULL;
  END IF;

  v_source := CASE WHEN p_role = 'referrer' THEN 'referral_referrer' ELSE 'referral_referee' END;
  v_prefix := CASE WHEN p_role = 'referrer' THEN 'REF' ELSE 'WEL' END;
  v_description := CASE WHEN p_role = 'referrer'
    THEN 'Referral reward - ' || p_tier_count || CASE WHEN p_tier_count = 1 THEN ' friend' ELSE ' friends' END || ' referred'
    ELSE 'Welcome reward - referral code bonus' END;

  v_coupon := public.issue_personal_coupon(
    p_user_id, v_source, v_description,
    p_discount_type, p_discount_value, p_min_order_paise, p_max_discount_paise,
    p_free_item_product_ids, p_free_item_qty, p_expiry_days, v_prefix
  );

  INSERT INTO public.referral_rewards (user_id, role, redemption_id, coupon_id, tier_count)
  VALUES (p_user_id, p_role, p_redemption_id, v_coupon.id, p_tier_count)
  ON CONFLICT (user_id, role, tier_count) DO NOTHING
  RETURNING id INTO v_reward_id;

  IF v_reward_id IS NULL THEN
    DELETE FROM public.coupons WHERE id = v_coupon.id;
    RETURN NULL;
  END IF;
  RETURN v_reward_id;
END;
$function$;

CREATE OR REPLACE FUNCTION public.process_referral_on_order_delivered()
 RETURNS trigger
 LANGUAGE plpgsql
 SECURITY DEFINER
 SET search_path TO ''
AS $function$
DECLARE
  v_redemption public.referral_redemptions%ROWTYPE;
  v_settings public.referral_settings%ROWTYPE;
  v_tier public.referral_tiers%ROWTYPE;
  v_referred integer;
BEGIN
  IF NEW.status <> 'delivered'::public.order_status THEN
    RETURN NEW;
  END IF;

  -- Only the customer's first delivered order can trigger a referral reward.
  IF EXISTS (
    SELECT 1 FROM public.orders o
    WHERE o.customer_id = NEW.customer_id
      AND o.status = 'delivered'::public.order_status
      AND o.id <> NEW.id
  ) THEN
    RETURN NEW;
  END IF;

  SELECT * INTO v_redemption
  FROM public.referral_redemptions
  WHERE referee_id = NEW.customer_id AND status = 'pending'
  FOR UPDATE;
  IF NOT FOUND THEN
    RETURN NEW;
  END IF;

  SELECT * INTO v_settings FROM public.referral_settings WHERE id = true;
  IF NOT FOUND THEN
    RETURN NEW;
  END IF;

  -- Referee reward
  PERFORM public.grant_referral_reward(
    v_redemption.referee_id, 'referee', v_redemption.id,
    v_settings.referee_reward_type, v_settings.referee_reward_value,
    v_settings.referee_min_order_paise, v_settings.referee_max_discount_paise,
    v_settings.referee_free_item_product_ids, v_settings.referee_free_item_qty,
    COALESCE(v_settings.referee_expiry_days, v_settings.coupon_expiry_days)
  );

  UPDATE public.referral_redemptions
  SET status = 'rewarded', rewarded_at = now()
  WHERE id = v_redemption.id;

  -- Referrer: the coupon set for exactly this many delivered referrals, if any.
  -- The lock makes two friends' deliveries count one after the other.
  PERFORM pg_advisory_xact_lock(hashtextextended('referral:' || v_redemption.referrer_id::text, 0));
  SELECT count(*) INTO v_referred
  FROM public.referral_redemptions
  WHERE referrer_id = v_redemption.referrer_id AND status = 'rewarded';

  SELECT * INTO v_tier FROM public.referral_tiers WHERE referral_count = v_referred AND active;
  IF FOUND THEN
    PERFORM public.grant_referral_reward(
      v_redemption.referrer_id, 'referrer', v_redemption.id,
      v_tier.discount_type, v_tier.discount_value,
      v_tier.min_order_paise, v_tier.max_discount_paise,
      v_tier.free_item_product_ids, v_tier.free_item_qty,
      v_tier.expiry_days, v_tier.referral_count
    );
  END IF;

  RETURN NEW;
EXCEPTION WHEN OTHERS THEN
  -- A reward failure must never roll back a real delivery. The redemption stays
  -- pending and the warning is visible in Postgres logs for follow-up.
  RAISE WARNING 'Referral reward processing failed for order %: %', NEW.id, SQLERRM;
  RETURN NEW;
END;
$function$;

CREATE OR REPLACE FUNCTION public.scratch_my_card(p_card_id uuid)
 RETURNS jsonb
 LANGUAGE plpgsql
 SECURITY DEFINER
 SET search_path TO ''
AS $function$
DECLARE
  v_uid uuid := auth.uid();
  v_profile public.profiles%ROWTYPE;
  v_card public.scratch_cards%ROWTYPE;
  v_settings public.scratch_card_settings%ROWTYPE;
  v_reward public.scratch_card_rewards%ROWTYPE;
  v_coupon public.coupons%ROWTYPE;
  v_expiry_days integer;
BEGIN
  IF v_uid IS NULL THEN
    RETURN jsonb_build_object('error', 'UNAUTHENTICATED', 'message', 'Login required');
  END IF;
  SELECT * INTO v_profile FROM public.profiles WHERE id = v_uid;
  IF NOT FOUND OR NOT v_profile.is_active OR v_profile.role <> 'customer' THEN
    RETURN jsonb_build_object('error', 'FORBIDDEN', 'message', 'Customer access required');
  END IF;

  SELECT * INTO v_card FROM public.scratch_cards WHERE id = p_card_id FOR UPDATE;
  IF NOT FOUND THEN
    RETURN jsonb_build_object('error', 'NOT_FOUND', 'message', 'Scratch card not found');
  END IF;
  IF v_card.user_id <> v_uid THEN
    RETURN jsonb_build_object('error', 'FORBIDDEN', 'message', 'This scratch card does not belong to you');
  END IF;

  -- Idempotent reveal: a retry of the same request returns the same reward.
  IF v_card.status = 'revealed' THEN
    IF v_card.reward_id IS NOT NULL THEN
      SELECT * INTO v_reward FROM public.scratch_card_rewards WHERE id = v_card.reward_id;
    END IF;
    IF v_card.coupon_id IS NOT NULL THEN
      SELECT * INTO v_coupon FROM public.coupons WHERE id = v_card.coupon_id;
    END IF;
    RETURN jsonb_build_object(
      'success', true,
      'already_revealed', true,
      'card_id', v_card.id,
      'coupon_code', v_coupon.code,
      'coupon_expires_at', v_coupon.expires_at,
      'reward_title', v_reward.title,
      'reward_discount_type', v_reward.discount_type,
      'reward_discount_value', v_reward.discount_value,
      'reward_min_order_paise', v_reward.min_order_paise,
      'reward_max_discount_paise', v_reward.max_discount_paise
    );
  END IF;

  SELECT * INTO v_settings FROM public.scratch_card_settings WHERE id = true;
  v_expiry_days := COALESCE(v_settings.reward_expiry_days, 30);
  -- A reward's own expiry, chosen on the web, wins over the programme default.

  -- Weighted random choice from the active, usable reward pool.
  SELECT * INTO v_reward
  FROM public.scratch_card_rewards
  WHERE active = true
    AND (discount_type <> 'free_item' OR cardinality(free_item_product_ids) > 0)
  ORDER BY -ln(GREATEST(random(), 1e-9)) / weight::double precision
  LIMIT 1;

  IF NOT FOUND THEN
    RETURN jsonb_build_object('error', 'NO_REWARDS',
      'message', 'No scratch card rewards are available right now. Please try again later.');
  END IF;

  v_expiry_days := COALESCE(v_reward.expiry_days, v_expiry_days);

  v_coupon := public.issue_personal_coupon(
    v_uid,
    'scratch_card',
    'Scratch card reward: ' || v_reward.title,
    v_reward.discount_type,
    v_reward.discount_value,
    v_reward.min_order_paise,
    v_reward.max_discount_paise,
    v_reward.free_item_product_ids,
    v_reward.free_item_qty,
    v_expiry_days,
    'SCR'
  );

  UPDATE public.scratch_cards
  SET status = 'revealed',
      reward_id = v_reward.id,
      coupon_id = v_coupon.id,
      revealed_at = now()
  WHERE id = v_card.id;

  INSERT INTO public.audit_logs (actor_id, action, entity_type, entity_id, after, request_id)
  VALUES (
    v_uid, 'REVEAL_SCRATCH_CARD', 'scratch_cards', v_card.id::text,
    jsonb_build_object(
      'reward_id', v_reward.id,
      'reward_title', v_reward.title,
      'coupon_code', v_coupon.code
    ),
    current_setting('request.id', true)
  );

  RETURN jsonb_build_object(
    'success', true,
    'already_revealed', false,
    'card_id', v_card.id,
    'coupon_code', v_coupon.code,
    'coupon_expires_at', v_coupon.expires_at,
    'reward_title', v_reward.title,
    'reward_discount_type', v_reward.discount_type,
    'reward_discount_value', v_reward.discount_value,
    'reward_min_order_paise', v_reward.min_order_paise,
    'reward_max_discount_paise', v_reward.max_discount_paise
  );
END;
$function$;

CREATE OR REPLACE FUNCTION public.enter_referral_code(p_code text)
 RETURNS jsonb
 LANGUAGE plpgsql
 SECURITY DEFINER
 SET search_path TO ''
AS $function$
DECLARE
  v_uid uuid := auth.uid();
  v_profile public.profiles%ROWTYPE;
  v_settings public.referral_settings%ROWTYPE;
  v_clean text := upper(btrim(COALESCE(p_code, '')));
  v_referrer uuid;
  v_redemption_id uuid;
BEGIN
  IF v_uid IS NULL THEN
    RETURN jsonb_build_object('error', 'UNAUTHENTICATED', 'message', 'Login required');
  END IF;
  SELECT * INTO v_profile FROM public.profiles WHERE id = v_uid;
  IF NOT FOUND OR NOT v_profile.is_active OR v_profile.role <> 'customer' THEN
    RETURN jsonb_build_object('error', 'FORBIDDEN', 'message', 'Customer access required');
  END IF;

  SELECT * INTO v_settings FROM public.referral_settings WHERE id = true;
  IF NOT FOUND OR NOT v_settings.enabled THEN
    RETURN jsonb_build_object('error', 'REFERRAL_DISABLED', 'message', 'The referral programme is currently unavailable.');
  END IF;

  IF char_length(v_clean) < 4 THEN
    RETURN jsonb_build_object('error', 'INVALID_CODE', 'message', 'Enter a valid referral code.');
  END IF;

  SELECT user_id INTO v_referrer FROM public.referral_codes WHERE code = v_clean;
  IF v_referrer IS NULL OR NOT EXISTS (
    SELECT 1 FROM public.profiles WHERE id = v_referrer AND is_active
  ) THEN
    RETURN jsonb_build_object('error', 'INVALID_CODE', 'message', 'Referral code not found.');
  END IF;

  IF v_referrer = v_uid THEN
    RETURN jsonb_build_object('error', 'SELF_REFERRAL', 'message', 'You cannot use your own referral code.');
  END IF;

  IF EXISTS (SELECT 1 FROM public.referral_redemptions WHERE referee_id = v_uid) THEN
    RETURN jsonb_build_object('error', 'ALREADY_REFERRED', 'message', 'You have already entered a referral code.');
  END IF;

  IF EXISTS (
    SELECT 1 FROM public.orders WHERE customer_id = v_uid AND status = 'delivered'::public.order_status
  ) THEN
    RETURN jsonb_build_object('error', 'NOT_ELIGIBLE', 'message', 'Referral codes can only be entered before your first delivered order.');
  END IF;

  BEGIN
    INSERT INTO public.referral_redemptions (referrer_id, referee_id, code)
    VALUES (v_referrer, v_uid, v_clean)
    RETURNING id INTO v_redemption_id;
  EXCEPTION WHEN unique_violation THEN
    RETURN jsonb_build_object('error', 'ALREADY_REFERRED', 'message', 'You have already entered a referral code.');
  END;

  INSERT INTO public.audit_logs (actor_id, action, entity_type, entity_id, after, request_id)
  VALUES (
    v_uid, 'ENTER_REFERRAL_CODE', 'referral_redemptions', v_redemption_id::text,
    jsonb_build_object('code', v_clean, 'status', 'pending'),
    current_setting('request.id', true)
  );

  RETURN jsonb_build_object(
    'success', true,
    'redemption_id', v_redemption_id,
    'status', 'pending',
    'message', 'Referral code saved. You will get a coupon after your first delivered order.'
  );
END;
$function$;

REVOKE ALL ON FUNCTION public.grant_referral_reward(uuid, text, uuid, text, bigint, bigint, bigint, uuid[], bigint, integer, integer) FROM PUBLIC, anon, authenticated;

NOTIFY pgrst, 'reload schema';
