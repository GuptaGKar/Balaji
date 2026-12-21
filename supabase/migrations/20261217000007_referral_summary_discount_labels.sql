-- Migration: 20261217000007_referral_summary_discount_labels.sql
-- The customer app shows referral rewards in the same style as the coupon picker:
-- percent rewards below 20% are displayed as a rupee amount off using the
-- configured cap. Include the reward coupon's cap and minimum order in the
-- referral summary so the app can render that label without extra queries.
-- Only the JSON payload of get_my_referral_summary changes; all checks and
-- side effects are unchanged from 20261217000002_referrals.sql.

BEGIN;

CREATE OR REPLACE FUNCTION public.get_my_referral_summary()
RETURNS jsonb
LANGUAGE plpgsql
SECURITY DEFINER
SET search_path = ''
AS $$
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

  RETURN jsonb_build_object(
    'enabled', v_settings.enabled,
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
$$;

REVOKE ALL ON FUNCTION public.get_my_referral_summary() FROM PUBLIC, anon;
GRANT EXECUTE ON FUNCTION public.get_my_referral_summary() TO authenticated;

NOTIFY pgrst, 'reload schema';

COMMIT;
