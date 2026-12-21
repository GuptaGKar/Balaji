-- Migration: 20261217000002_referrals.sql
-- Referral programme:
--   * every customer gets a personal share code (created on first summary load)
--   * a new customer can enter one code, before their first delivered order
--   * self-referral and double-referral are blocked by checks + unique constraints
--   * after the referee's first delivered order, BOTH sides receive a personal
--     single-use coupon (visible in the app coupon list) via a ledger that
--     guarantees at most one referrer reward and one referee reward per user.
-- Reward values/expiry are manager-configurable in referral_settings; defaults
-- are PROVISIONAL (documented in docs/DECISIONS.md).

BEGIN;

CREATE TABLE IF NOT EXISTS public.referral_settings (
  id boolean PRIMARY KEY DEFAULT true CHECK (id),
  enabled boolean NOT NULL DEFAULT true,
  referrer_reward_type text NOT NULL DEFAULT 'percent_off'
    CHECK (referrer_reward_type IN ('percent_off', 'rupees_off', 'free_delivery', 'free_item')),
  referrer_reward_value bigint NOT NULL DEFAULT 10 CHECK (referrer_reward_value >= 0),
  referrer_min_order_paise bigint NOT NULL DEFAULT 0 CHECK (referrer_min_order_paise >= 0),
  referrer_max_discount_paise bigint CHECK (referrer_max_discount_paise IS NULL OR referrer_max_discount_paise >= 0),
  referrer_free_item_product_ids uuid[] NOT NULL DEFAULT '{}',
  referrer_free_item_qty bigint NOT NULL DEFAULT 1 CHECK (referrer_free_item_qty > 0),
  referee_reward_type text NOT NULL DEFAULT 'percent_off'
    CHECK (referee_reward_type IN ('percent_off', 'rupees_off', 'free_delivery', 'free_item')),
  referee_reward_value bigint NOT NULL DEFAULT 10 CHECK (referee_reward_value >= 0),
  referee_min_order_paise bigint NOT NULL DEFAULT 0 CHECK (referee_min_order_paise >= 0),
  referee_max_discount_paise bigint CHECK (referee_max_discount_paise IS NULL OR referee_max_discount_paise >= 0),
  referee_free_item_product_ids uuid[] NOT NULL DEFAULT '{}',
  referee_free_item_qty bigint NOT NULL DEFAULT 1 CHECK (referee_free_item_qty > 0),
  coupon_expiry_days integer NOT NULL DEFAULT 30 CHECK (coupon_expiry_days > 0),
  updated_by uuid REFERENCES public.profiles(id) ON DELETE SET NULL,
  updated_at timestamptz NOT NULL DEFAULT now(),
  CONSTRAINT referral_settings_referrer_free_item_check
    CHECK (referrer_reward_type <> 'free_item' OR cardinality(referrer_free_item_product_ids) > 0),
  CONSTRAINT referral_settings_referee_free_item_check
    CHECK (referee_reward_type <> 'free_item' OR cardinality(referee_free_item_product_ids) > 0)
);

INSERT INTO public.referral_settings (id) VALUES (true) ON CONFLICT (id) DO NOTHING;

CREATE TABLE IF NOT EXISTS public.referral_codes (
  user_id uuid PRIMARY KEY REFERENCES public.profiles(id) ON DELETE CASCADE,
  code text NOT NULL UNIQUE CHECK (code = upper(btrim(code)) AND char_length(code) BETWEEN 6 AND 16),
  created_at timestamptz NOT NULL DEFAULT now()
);

CREATE TABLE IF NOT EXISTS public.referral_redemptions (
  id uuid PRIMARY KEY DEFAULT gen_random_uuid(),
  referrer_id uuid NOT NULL REFERENCES public.profiles(id) ON DELETE CASCADE,
  referee_id uuid NOT NULL UNIQUE REFERENCES public.profiles(id) ON DELETE CASCADE,
  code text NOT NULL,
  status text NOT NULL DEFAULT 'pending' CHECK (status IN ('pending', 'rewarded', 'cancelled')),
  created_at timestamptz NOT NULL DEFAULT now(),
  rewarded_at timestamptz,
  CONSTRAINT referral_redemptions_no_self CHECK (referrer_id <> referee_id)
);

CREATE INDEX IF NOT EXISTS idx_referral_redemptions_referrer
  ON public.referral_redemptions(referrer_id);

-- At most one reward per (user, role): a user can receive at most two referral
-- rewards in total - once for sharing, once for entering a code.
CREATE TABLE IF NOT EXISTS public.referral_rewards (
  id uuid PRIMARY KEY DEFAULT gen_random_uuid(),
  user_id uuid NOT NULL REFERENCES public.profiles(id) ON DELETE CASCADE,
  role text NOT NULL CHECK (role IN ('referrer', 'referee')),
  redemption_id uuid NOT NULL REFERENCES public.referral_redemptions(id) ON DELETE CASCADE,
  coupon_id uuid REFERENCES public.coupons(id) ON DELETE SET NULL,
  created_at timestamptz NOT NULL DEFAULT now(),
  UNIQUE (user_id, role)
);

-- RLS
ALTER TABLE public.referral_settings ENABLE ROW LEVEL SECURITY;
ALTER TABLE public.referral_codes ENABLE ROW LEVEL SECURITY;
ALTER TABLE public.referral_redemptions ENABLE ROW LEVEL SECURITY;
ALTER TABLE public.referral_rewards ENABLE ROW LEVEL SECURITY;

DROP POLICY IF EXISTS referral_settings_read_staff ON public.referral_settings;
CREATE POLICY referral_settings_read_staff ON public.referral_settings
  FOR SELECT TO authenticated
  USING (public.current_role() IN ('manager'::public.user_role, 'staff'::public.user_role));

DROP POLICY IF EXISTS referral_settings_update_manager ON public.referral_settings;
CREATE POLICY referral_settings_update_manager ON public.referral_settings
  FOR UPDATE TO authenticated
  USING (public.current_role() = 'manager'::public.user_role)
  WITH CHECK (public.current_role() = 'manager'::public.user_role);

DROP POLICY IF EXISTS referral_codes_select ON public.referral_codes;
CREATE POLICY referral_codes_select ON public.referral_codes
  FOR SELECT TO authenticated
  USING (
    user_id = auth.uid()
    OR public.current_role() IN ('manager'::public.user_role, 'staff'::public.user_role)
  );

DROP POLICY IF EXISTS referral_redemptions_select ON public.referral_redemptions;
CREATE POLICY referral_redemptions_select ON public.referral_redemptions
  FOR SELECT TO authenticated
  USING (
    referrer_id = auth.uid()
    OR referee_id = auth.uid()
    OR public.current_role() IN ('manager'::public.user_role, 'staff'::public.user_role)
  );

DROP POLICY IF EXISTS referral_rewards_select ON public.referral_rewards;
CREATE POLICY referral_rewards_select ON public.referral_rewards
  FOR SELECT TO authenticated
  USING (
    user_id = auth.uid()
    OR public.current_role() IN ('manager'::public.user_role, 'staff'::public.user_role)
  );

-- Explicit grants (no ALL): writes go through SECURITY DEFINER RPCs; managers
-- may update the singleton settings row from the dashboard.
GRANT SELECT ON public.referral_settings TO authenticated;
GRANT UPDATE ON public.referral_settings TO authenticated;
GRANT SELECT ON public.referral_codes TO authenticated;
GRANT SELECT ON public.referral_redemptions TO authenticated;
GRANT SELECT ON public.referral_rewards TO authenticated;
REVOKE ALL ON public.referral_settings, public.referral_codes,
  public.referral_redemptions, public.referral_rewards FROM anon;

DROP TRIGGER IF EXISTS set_updated_at_referral_settings ON public.referral_settings;
CREATE TRIGGER set_updated_at_referral_settings
  BEFORE UPDATE ON public.referral_settings
  FOR EACH ROW EXECUTE FUNCTION public.set_updated_at();

DROP TRIGGER IF EXISTS audit_referral_settings ON public.referral_settings;
CREATE TRIGGER audit_referral_settings
  AFTER INSERT OR UPDATE OR DELETE ON public.referral_settings
  FOR EACH ROW EXECUTE FUNCTION public.audit_trigger_fn();

-- Internal helper: issue one side's reward and record the ledger entry. If a
-- concurrent delivery already recorded that (user, role), the newly-created
-- coupon is retracted so the customer never receives a duplicate.
CREATE OR REPLACE FUNCTION public.grant_referral_reward(
  p_user_id uuid,
  p_role text,
  p_redemption_id uuid,
  p_discount_type text,
  p_discount_value bigint,
  p_min_order_paise bigint,
  p_max_discount_paise bigint,
  p_free_item_product_ids uuid[],
  p_free_item_qty bigint,
  p_expiry_days integer
)
RETURNS uuid
LANGUAGE plpgsql
SECURITY DEFINER
SET search_path = ''
AS $$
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
  IF EXISTS (SELECT 1 FROM public.referral_rewards WHERE user_id = p_user_id AND role = p_role) THEN
    RETURN NULL;
  END IF;

  v_source := CASE WHEN p_role = 'referrer' THEN 'referral_referrer' ELSE 'referral_referee' END;
  v_prefix := CASE WHEN p_role = 'referrer' THEN 'REF' ELSE 'WEL' END;
  v_description := CASE WHEN p_role = 'referrer'
    THEN 'Referral reward - your friend placed their first order'
    ELSE 'Welcome reward - referral code bonus' END;

  v_coupon := public.issue_personal_coupon(
    p_user_id, v_source, v_description,
    p_discount_type, p_discount_value, p_min_order_paise, p_max_discount_paise,
    p_free_item_product_ids, p_free_item_qty, p_expiry_days, v_prefix
  );

  INSERT INTO public.referral_rewards (user_id, role, redemption_id, coupon_id)
  VALUES (p_user_id, p_role, p_redemption_id, v_coupon.id)
  ON CONFLICT (user_id, role) DO NOTHING
  RETURNING id INTO v_reward_id;

  IF v_reward_id IS NULL THEN
    DELETE FROM public.coupons WHERE id = v_coupon.id;
    RETURN NULL;
  END IF;
  RETURN v_reward_id;
END;
$$;

-- Trigger: on the referee's first delivered order, reward both sides once.
CREATE OR REPLACE FUNCTION public.process_referral_on_order_delivered()
RETURNS trigger
LANGUAGE plpgsql
SECURITY DEFINER
SET search_path = ''
AS $$
DECLARE
  v_redemption public.referral_redemptions%ROWTYPE;
  v_settings public.referral_settings%ROWTYPE;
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
    v_settings.coupon_expiry_days
  );

  -- Referrer reward (skipped quietly if they already received their one share reward)
  PERFORM public.grant_referral_reward(
    v_redemption.referrer_id, 'referrer', v_redemption.id,
    v_settings.referrer_reward_type, v_settings.referrer_reward_value,
    v_settings.referrer_min_order_paise, v_settings.referrer_max_discount_paise,
    v_settings.referrer_free_item_product_ids, v_settings.referrer_free_item_qty,
    v_settings.coupon_expiry_days
  );

  UPDATE public.referral_redemptions
  SET status = 'rewarded', rewarded_at = now()
  WHERE id = v_redemption.id;

  RETURN NEW;
EXCEPTION WHEN OTHERS THEN
  -- A reward failure must never roll back a real delivery. The redemption stays
  -- pending and the warning is visible in Postgres logs for follow-up.
  RAISE WARNING 'Referral reward processing failed for order %: %', NEW.id, SQLERRM;
  RETURN NEW;
END;
$$;

DROP TRIGGER IF EXISTS trg_referral_reward_on_delivered ON public.orders;
CREATE TRIGGER trg_referral_reward_on_delivered
  AFTER UPDATE OF status ON public.orders
  FOR EACH ROW
  WHEN (NEW.status = 'delivered'::public.order_status AND OLD.status IS DISTINCT FROM 'delivered'::public.order_status)
  EXECUTE FUNCTION public.process_referral_on_order_delivered();

-- Customer summary: returns the caller's share code (creating it on first use),
-- entry state, referral counts and issued rewards.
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

CREATE OR REPLACE FUNCTION public.enter_referral_code(p_code text)
RETURNS jsonb
LANGUAGE plpgsql
SECURITY DEFINER
SET search_path = ''
AS $$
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
    'message', 'Referral code saved. You and your friend will each get a coupon after your first delivered order.'
  );
END;
$$;

REVOKE ALL ON FUNCTION public.grant_referral_reward(uuid, text, uuid, text, bigint, bigint, bigint, uuid[], bigint, integer) FROM PUBLIC, anon, authenticated;
REVOKE ALL ON FUNCTION public.process_referral_on_order_delivered() FROM PUBLIC, anon, authenticated;
REVOKE ALL ON FUNCTION public.get_my_referral_summary() FROM PUBLIC, anon;
GRANT EXECUTE ON FUNCTION public.get_my_referral_summary() TO authenticated;
REVOKE ALL ON FUNCTION public.enter_referral_code(text) FROM PUBLIC, anon;
GRANT EXECUTE ON FUNCTION public.enter_referral_code(text) TO authenticated;

NOTIFY pgrst, 'reload schema';

COMMIT;
