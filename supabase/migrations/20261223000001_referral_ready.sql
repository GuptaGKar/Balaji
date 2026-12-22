-- Referral programme, made ready to switch on (owner request 2026-12-21).
--   * the summary says what a friend gets and what each number of friends earns;
--   * both sides get a notification when their coupon is issued;
--   * a reward that failed to issue is tried again at the friend's next delivery;
--   * a code copied with spaces works, and two customers cannot refer each other.
-- Reward rules and amounts are unchanged, and this does not switch the programme on.
BEGIN;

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

  INSERT INTO public.push_queue (audience, user_id, title, body, data)
  VALUES (
    'customer', p_user_id,
    CASE WHEN p_role = 'referrer' THEN 'You earned a referral coupon' ELSE 'Your welcome coupon is ready' END,
    CASE WHEN p_role = 'referrer' THEN 'Your friend''s order was delivered. ' ELSE '' END
      || 'Use coupon ' || v_coupon.code || ' in your basket.',
    jsonb_build_object('type', 'referral_reward')
  );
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

  -- A code can only be entered before the first delivery, so a redemption still pending at a
  -- later delivery is one whose reward failed: try it again instead of losing it.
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
  -- pending, is tried again at the next delivery, and the warning is in the Postgres logs.
  RAISE WARNING 'Referral reward processing failed for order %: %', NEW.id, SQLERRM;
  RETURN NEW;
END;
$function$;

CREATE OR REPLACE FUNCTION public.get_my_referral_summary()
 RETURNS jsonb
 LANGUAGE plpgsql
 SECURITY DEFINER
 SET search_path TO ''
AS $function$
DECLARE
  v_uid uuid := auth.uid();
  v_profile public.profiles%ROWTYPE;
  v_settings public.referral_settings%ROWTYPE;
  v_code text;
  v_attempt integer := 0;
  v_alphabet CONSTANT text := 'ABCDEFGHJKLMNPQRSTUVWXYZ23456789';
  v_redemption public.referral_redemptions%ROWTYPE;
  v_rewards jsonb := '[]'::jsonb;
  v_has_delivered boolean;
  v_friend_offer jsonb;
  v_offers jsonb := '[]'::jsonb;
BEGIN
  IF v_uid IS NULL THEN
    RETURN jsonb_build_object('error', 'UNAUTHENTICATED', 'message', 'Login required');
  END IF;
  SELECT * INTO v_profile FROM public.profiles WHERE id = v_uid;
  IF NOT FOUND OR NOT v_profile.is_active OR v_profile.role <> 'customer' THEN
    RETURN jsonb_build_object('error', 'FORBIDDEN', 'message', 'Customer access required');
  END IF;

  SELECT * INTO v_settings FROM public.referral_settings WHERE id = true;
  IF NOT FOUND THEN
    INSERT INTO public.referral_settings (id) VALUES (true) ON CONFLICT (id) DO NOTHING;
    SELECT * INTO v_settings FROM public.referral_settings WHERE id = true;
  END IF;

  SELECT code INTO v_code FROM public.referral_codes WHERE user_id = v_uid;
  IF v_code IS NULL THEN
    LOOP
      v_code := 'BPS' || (
        SELECT string_agg(substr(v_alphabet, (floor(random() * length(v_alphabet)) + 1)::integer, 1), '')
        FROM generate_series(1, 6)
      );
      EXIT WHEN NOT EXISTS (SELECT 1 FROM public.referral_codes WHERE code = v_code);
      v_attempt := v_attempt + 1;
      IF v_attempt > 25 THEN
        RAISE EXCEPTION 'Could not allocate a unique referral code';
      END IF;
    END LOOP;
    INSERT INTO public.referral_codes (user_id, code) VALUES (v_uid, v_code)
    ON CONFLICT (user_id) DO NOTHING;
    SELECT code INTO v_code FROM public.referral_codes WHERE user_id = v_uid;
  END IF;

  v_has_delivered := EXISTS (
    SELECT 1 FROM public.orders WHERE customer_id = v_uid AND status = 'delivered'::public.order_status
  );

  SELECT * INTO v_redemption FROM public.referral_redemptions WHERE referee_id = v_uid;

  SELECT COALESCE(jsonb_agg(jsonb_build_object(
    'role', r.role,
    'coupon_code', c.code,
    'description', c.description,
    'discount_type', c.discount_type,
    'discount_value', c.discount_value,
    'min_order_paise', c.min_order_paise,
    'max_discount_paise', c.max_discount_paise,
    'expires_at', c.expires_at,
    'times_used', c.times_used,
    'usage_limit', c.usage_limit,
    'created_at', r.created_at
  ) ORDER BY r.created_at), '[]'::jsonb)
  INTO v_rewards
  FROM public.referral_rewards r
  LEFT JOIN public.coupons c ON c.id = r.coupon_id
  WHERE r.user_id = v_uid;

  -- What sharing is worth. Nothing is promised while the programme is off.
  IF v_settings.enabled THEN
    v_friend_offer := jsonb_build_object(
      'discount_type', v_settings.referee_reward_type,
      'discount_value', v_settings.referee_reward_value,
      'min_order_paise', v_settings.referee_min_order_paise,
      'max_discount_paise', v_settings.referee_max_discount_paise,
      'free_item_names', (SELECT COALESCE(jsonb_agg(name ORDER BY name), '[]'::jsonb)
        FROM public.products WHERE id = ANY (v_settings.referee_free_item_product_ids))
    );
    SELECT COALESCE(jsonb_agg(jsonb_build_object(
      'referral_count', t.referral_count,
      'discount_type', t.discount_type,
      'discount_value', t.discount_value,
      'min_order_paise', t.min_order_paise,
      'max_discount_paise', t.max_discount_paise,
      'free_item_names', (SELECT COALESCE(jsonb_agg(name ORDER BY name), '[]'::jsonb)
        FROM public.products WHERE id = ANY (t.free_item_product_ids))
    ) ORDER BY t.referral_count), '[]'::jsonb)
    INTO v_offers
    FROM public.referral_tiers t WHERE t.active;
  END IF;

  RETURN jsonb_build_object(
    'enabled', v_settings.enabled,
    'friend_offer', v_friend_offer,
    'offers', v_offers,
    'code', v_code,
    'can_enter_code', v_settings.enabled AND v_redemption.id IS NULL AND NOT v_has_delivered,
    'has_delivered_order', v_has_delivered,
    'entered_code', v_redemption.code,
    'redemption_status', v_redemption.status,
    'entered_at', v_redemption.created_at,
    'rewarded_at', v_redemption.rewarded_at,
    'pending_referrals', (SELECT count(*) FROM public.referral_redemptions WHERE referrer_id = v_uid AND status = 'pending'),
    'rewarded_referrals', (SELECT count(*) FROM public.referral_redemptions WHERE referrer_id = v_uid AND status = 'rewarded'),
    'referrer_reward_issued', EXISTS (SELECT 1 FROM public.referral_rewards WHERE user_id = v_uid AND role = 'referrer'),
    'referee_reward_issued', EXISTS (SELECT 1 FROM public.referral_rewards WHERE user_id = v_uid AND role = 'referee'),
    'rewards', v_rewards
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
  -- Codes are letters and digits; spaces and dashes come along when a message is copied.
  v_clean text := upper(regexp_replace(COALESCE(p_code, ''), '[^A-Za-z0-9]', '', 'g'));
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

  -- Two people cannot each have brought in the other.
  IF EXISTS (
    SELECT 1 FROM public.referral_redemptions WHERE referrer_id = v_uid AND referee_id = v_referrer
  ) THEN
    RETURN jsonb_build_object('error', 'FRIEND_USED_YOURS', 'message', 'This friend joined with your code, so you cannot use theirs.');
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

NOTIFY pgrst, 'reload schema';

COMMIT;
