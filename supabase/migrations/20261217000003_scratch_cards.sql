-- Migration: 20261217000003_scratch_cards.sql
-- Scratch cards:
--   * every N delivered orders (manager-configurable, seed N=5) earns a card;
--   * revealing a card picks a weighted reward from the manager-configured pool;
--   * the reward is issued as a personal single-use coupon owned by the customer,
--     using the existing discount types (percent off, rupees off, free delivery,
--     free item) so it appears in the app coupon list and is priced server-side.
-- Defaults (enabled, every 5 orders, 30-day expiry, one seeded 10% reward) are
-- PROVISIONAL and documented in docs/DECISIONS.md; managers edit them in the web
-- dashboard.

BEGIN;

CREATE TABLE IF NOT EXISTS public.scratch_card_settings (
  id boolean PRIMARY KEY DEFAULT true CHECK (id),
  enabled boolean NOT NULL DEFAULT true,
  orders_per_card integer NOT NULL DEFAULT 5 CHECK (orders_per_card > 0),
  reward_expiry_days integer NOT NULL DEFAULT 30 CHECK (reward_expiry_days > 0),
  updated_by uuid REFERENCES public.profiles(id) ON DELETE SET NULL,
  updated_at timestamptz NOT NULL DEFAULT now()
);

INSERT INTO public.scratch_card_settings (id) VALUES (true) ON CONFLICT (id) DO NOTHING;

CREATE TABLE IF NOT EXISTS public.scratch_card_rewards (
  id uuid PRIMARY KEY DEFAULT gen_random_uuid(),
  title text NOT NULL DEFAULT 'Reward' CHECK (char_length(btrim(title)) BETWEEN 1 AND 80),
  discount_type text NOT NULL
    CHECK (discount_type IN ('percent_off', 'rupees_off', 'free_delivery', 'free_item')),
  discount_value bigint NOT NULL DEFAULT 0 CHECK (discount_value >= 0),
  min_order_paise bigint NOT NULL DEFAULT 0 CHECK (min_order_paise >= 0),
  max_discount_paise bigint CHECK (max_discount_paise IS NULL OR max_discount_paise >= 0),
  free_item_product_ids uuid[] NOT NULL DEFAULT '{}',
  free_item_qty bigint NOT NULL DEFAULT 1 CHECK (free_item_qty > 0),
  weight integer NOT NULL DEFAULT 1 CHECK (weight > 0),
  active boolean NOT NULL DEFAULT true,
  created_at timestamptz NOT NULL DEFAULT now(),
  updated_at timestamptz NOT NULL DEFAULT now(),
  CONSTRAINT scratch_card_rewards_percent_range
    CHECK (discount_type <> 'percent_off' OR (discount_value > 0 AND discount_value <= 100)),
  CONSTRAINT scratch_card_rewards_paid_value
    CHECK (discount_type IN ('free_delivery', 'free_item') OR discount_value > 0),
  CONSTRAINT scratch_card_rewards_free_item_check
    CHECK (discount_type <> 'free_item' OR cardinality(free_item_product_ids) > 0)
);

CREATE TABLE IF NOT EXISTS public.scratch_cards (
  id uuid PRIMARY KEY DEFAULT gen_random_uuid(),
  user_id uuid NOT NULL REFERENCES public.profiles(id) ON DELETE CASCADE,
  order_id uuid NOT NULL UNIQUE REFERENCES public.orders(id) ON DELETE CASCADE,
  earned_at timestamptz NOT NULL DEFAULT now(),
  status text NOT NULL DEFAULT 'available' CHECK (status IN ('available', 'revealed')),
  reward_id uuid REFERENCES public.scratch_card_rewards(id) ON DELETE SET NULL,
  coupon_id uuid REFERENCES public.coupons(id) ON DELETE SET NULL,
  revealed_at timestamptz
);

CREATE INDEX IF NOT EXISTS idx_scratch_cards_user ON public.scratch_cards(user_id, earned_at DESC);

-- Seed one provisional reward so a fresh install has a working pool; managers
-- can edit or replace it in the dashboard.
INSERT INTO public.scratch_card_rewards (
  title, discount_type, discount_value, min_order_paise, max_discount_paise, weight, active
)
SELECT '10% off coupon', 'percent_off', 10, 0, 10000, 1, true
WHERE NOT EXISTS (SELECT 1 FROM public.scratch_card_rewards);

-- RLS
ALTER TABLE public.scratch_card_settings ENABLE ROW LEVEL SECURITY;
ALTER TABLE public.scratch_card_rewards ENABLE ROW LEVEL SECURITY;
ALTER TABLE public.scratch_cards ENABLE ROW LEVEL SECURITY;

DROP POLICY IF EXISTS scratch_card_settings_read_staff ON public.scratch_card_settings;
CREATE POLICY scratch_card_settings_read_staff ON public.scratch_card_settings
  FOR SELECT TO authenticated
  USING (public.current_role() IN ('manager'::public.user_role, 'staff'::public.user_role));

DROP POLICY IF EXISTS scratch_card_settings_update_manager ON public.scratch_card_settings;
CREATE POLICY scratch_card_settings_update_manager ON public.scratch_card_settings
  FOR UPDATE TO authenticated
  USING (public.current_role() = 'manager'::public.user_role)
  WITH CHECK (public.current_role() = 'manager'::public.user_role);

DROP POLICY IF EXISTS scratch_card_rewards_read_staff ON public.scratch_card_rewards;
CREATE POLICY scratch_card_rewards_read_staff ON public.scratch_card_rewards
  FOR SELECT TO authenticated
  USING (public.current_role() IN ('manager'::public.user_role, 'staff'::public.user_role));

DROP POLICY IF EXISTS scratch_card_rewards_manager_all ON public.scratch_card_rewards;
CREATE POLICY scratch_card_rewards_manager_all ON public.scratch_card_rewards
  FOR ALL TO authenticated
  USING (public.current_role() = 'manager'::public.user_role)
  WITH CHECK (public.current_role() = 'manager'::public.user_role);

DROP POLICY IF EXISTS scratch_cards_select ON public.scratch_cards;
CREATE POLICY scratch_cards_select ON public.scratch_cards
  FOR SELECT TO authenticated
  USING (
    user_id = auth.uid()
    OR public.current_role() IN ('manager'::public.user_role, 'staff'::public.user_role)
  );

-- Explicit grants (no ALL). Customers/rewards writes go through SECURITY DEFINER RPCs.
GRANT SELECT ON public.scratch_card_settings TO authenticated;
GRANT UPDATE ON public.scratch_card_settings TO authenticated;
GRANT SELECT, INSERT, UPDATE, DELETE ON public.scratch_card_rewards TO authenticated;
GRANT SELECT ON public.scratch_cards TO authenticated;
REVOKE ALL ON public.scratch_card_settings, public.scratch_card_rewards,
  public.scratch_cards FROM anon;

DROP TRIGGER IF EXISTS set_updated_at_scratch_card_settings ON public.scratch_card_settings;
CREATE TRIGGER set_updated_at_scratch_card_settings
  BEFORE UPDATE ON public.scratch_card_settings
  FOR EACH ROW EXECUTE FUNCTION public.set_updated_at();

DROP TRIGGER IF EXISTS set_updated_at_scratch_card_rewards ON public.scratch_card_rewards;
CREATE TRIGGER set_updated_at_scratch_card_rewards
  BEFORE UPDATE ON public.scratch_card_rewards
  FOR EACH ROW EXECUTE FUNCTION public.set_updated_at();

DROP TRIGGER IF EXISTS audit_scratch_card_settings ON public.scratch_card_settings;
CREATE TRIGGER audit_scratch_card_settings
  AFTER INSERT OR UPDATE OR DELETE ON public.scratch_card_settings
  FOR EACH ROW EXECUTE FUNCTION public.audit_trigger_fn();

DROP TRIGGER IF EXISTS audit_scratch_card_rewards ON public.scratch_card_rewards;
CREATE TRIGGER audit_scratch_card_rewards
  AFTER INSERT OR UPDATE OR DELETE ON public.scratch_card_rewards
  FOR EACH ROW EXECUTE FUNCTION public.audit_trigger_fn();

-- Trigger: earn one card on every Nth delivered order (order_id unique makes it
-- exactly-once even if a transition is somehow replayed).
CREATE OR REPLACE FUNCTION public.earn_scratch_card_on_delivered()
RETURNS trigger
LANGUAGE plpgsql
SECURITY DEFINER
SET search_path = ''
AS $$
DECLARE
  v_settings public.scratch_card_settings%ROWTYPE;
  v_delivered_count bigint;
BEGIN
  IF NEW.status <> 'delivered'::public.order_status THEN
    RETURN NEW;
  END IF;

  SELECT * INTO v_settings FROM public.scratch_card_settings WHERE id = true;
  IF NOT FOUND OR NOT v_settings.enabled THEN
    RETURN NEW;
  END IF;

  SELECT count(*) INTO v_delivered_count
  FROM public.orders
  WHERE customer_id = NEW.customer_id
    AND status = 'delivered'::public.order_status;

  IF v_delivered_count > 0 AND v_delivered_count % v_settings.orders_per_card = 0 THEN
    INSERT INTO public.scratch_cards (user_id, order_id)
    VALUES (NEW.customer_id, NEW.id)
    ON CONFLICT (order_id) DO NOTHING;
  END IF;

  RETURN NEW;
EXCEPTION WHEN OTHERS THEN
  RAISE WARNING 'Scratch card earning failed for order %: %', NEW.id, SQLERRM;
  RETURN NEW;
END;
$$;

DROP TRIGGER IF EXISTS trg_scratch_card_on_delivered ON public.orders;
CREATE TRIGGER trg_scratch_card_on_delivered
  AFTER UPDATE OF status ON public.orders
  FOR EACH ROW
  WHEN (NEW.status = 'delivered'::public.order_status AND OLD.status IS DISTINCT FROM 'delivered'::public.order_status)
  EXECUTE FUNCTION public.earn_scratch_card_on_delivered();

CREATE OR REPLACE FUNCTION public.get_my_scratch_cards()
RETURNS jsonb
LANGUAGE plpgsql
SECURITY DEFINER
SET search_path = ''
AS $$
DECLARE
  v_uid uuid := auth.uid();
  v_profile public.profiles%ROWTYPE;
  v_settings public.scratch_card_settings%ROWTYPE;
  v_delivered_count bigint := 0;
  v_available_count integer := 0;
  v_cards jsonb := '[]'::jsonb;
  v_next_in integer := NULL;
BEGIN
  IF v_uid IS NULL THEN
    RETURN jsonb_build_object('error', 'UNAUTHENTICATED', 'message', 'Login required');
  END IF;
  SELECT * INTO v_profile FROM public.profiles WHERE id = v_uid;
  IF NOT FOUND OR NOT v_profile.is_active OR v_profile.role <> 'customer' THEN
    RETURN jsonb_build_object('error', 'FORBIDDEN', 'message', 'Customer access required');
  END IF;

  SELECT * INTO v_settings FROM public.scratch_card_settings WHERE id = true;
  IF NOT FOUND THEN
    INSERT INTO public.scratch_card_settings (id) VALUES (true) ON CONFLICT (id) DO NOTHING;
    SELECT * INTO v_settings FROM public.scratch_card_settings WHERE id = true;
  END IF;

  SELECT count(*) INTO v_delivered_count
  FROM public.orders
  WHERE customer_id = v_uid AND status = 'delivered'::public.order_status;

  SELECT count(*) INTO v_available_count
  FROM public.scratch_cards
  WHERE user_id = v_uid AND status = 'available';

  IF v_settings.enabled THEN
    v_next_in := v_settings.orders_per_card - (v_delivered_count % v_settings.orders_per_card);
    IF v_next_in <= 0 OR v_next_in > v_settings.orders_per_card THEN
      v_next_in := v_settings.orders_per_card;
    END IF;
  END IF;

  SELECT COALESCE(jsonb_agg(jsonb_build_object(
    'id', sc.id,
    'earned_at', sc.earned_at,
    'status', sc.status,
    'revealed_at', sc.revealed_at,
    'reward_title', r.title,
    'reward_discount_type', r.discount_type,
    'reward_discount_value', r.discount_value,
    'reward_min_order_paise', r.min_order_paise,
    'reward_max_discount_paise', r.max_discount_paise,
    'coupon_code', cp.code,
    'coupon_description', cp.description,
    'coupon_expires_at', cp.expires_at,
    'coupon_times_used', cp.times_used,
    'coupon_usage_limit', cp.usage_limit
  ) ORDER BY sc.earned_at DESC), '[]'::jsonb)
  INTO v_cards
  FROM public.scratch_cards sc
  LEFT JOIN public.scratch_card_rewards r ON r.id = sc.reward_id
  LEFT JOIN public.coupons cp ON cp.id = sc.coupon_id
  WHERE sc.user_id = v_uid;

  RETURN jsonb_build_object(
    'enabled', v_settings.enabled,
    'orders_per_card', v_settings.orders_per_card,
    'reward_expiry_days', v_settings.reward_expiry_days,
    'delivered_count', v_delivered_count,
    'available_count', v_available_count,
    'orders_until_next', v_next_in,
    'cards', v_cards
  );
END;
$$;

CREATE OR REPLACE FUNCTION public.scratch_my_card(p_card_id uuid)
RETURNS jsonb
LANGUAGE plpgsql
SECURITY DEFINER
SET search_path = ''
AS $$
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
$$;

REVOKE ALL ON FUNCTION public.earn_scratch_card_on_delivered() FROM PUBLIC, anon, authenticated;
REVOKE ALL ON FUNCTION public.get_my_scratch_cards() FROM PUBLIC, anon;
GRANT EXECUTE ON FUNCTION public.get_my_scratch_cards() TO authenticated;
REVOKE ALL ON FUNCTION public.scratch_my_card(uuid) FROM PUBLIC, anon;
GRANT EXECUTE ON FUNCTION public.scratch_my_card(uuid) TO authenticated;

NOTIFY pgrst, 'reload schema';

COMMIT;
