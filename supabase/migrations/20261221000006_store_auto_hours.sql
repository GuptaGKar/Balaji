-- Open and close the store automatically at the hours set on the web dashboard.
--
-- Owner request 2026-12-21: the opening and closing times saved on the web should open and
-- close the store by themselves, and the staff app should show it.
--
-- How it behaves:
--   * Hours are store_settings.weekly_hours.operating_hours ["08:00 AM", "08:00 PM"] in the
--     store's timezone. A closing time earlier than the opening time runs past midnight.
--   * A cron job runs every minute and only acts when the schedule itself changes state
--     (opening time or closing time is reached). A manual open/close from the staff app or
--     the web therefore holds until the next opening or closing time.
--   * Turning the feature on, or changing the hours or timezone, applies the schedule at once.
--   * Unreadable hours do nothing: the store is never closed because of a typo.

BEGIN;

ALTER TABLE public.store_settings
  ADD COLUMN IF NOT EXISTS auto_open_close boolean NOT NULL DEFAULT false,
  ADD COLUMN IF NOT EXISTS auto_hours_last_state boolean;

COMMENT ON COLUMN public.store_settings.auto_open_close IS
  'When true, the store opens and closes at weekly_hours.operating_hours (store timezone).';
COMMENT ON COLUMN public.store_settings.auto_hours_last_state IS
  'Open/closed state the schedule last applied. Internal: lets a manual change hold until the next boundary.';

-- "08:00 AM", "8:00 pm", "8 PM", "20:00" -> time. NULL for anything unreadable.
CREATE OR REPLACE FUNCTION public.parse_store_time(p_text text)
RETURNS time
LANGUAGE plpgsql
IMMUTABLE
SET search_path = ''
AS $$
DECLARE
  v text := lower(btrim(coalesce(p_text, '')));
BEGIN
  IF v = '' THEN
    RETURN NULL;
  END IF;
  -- "8 pm" / "8pm" have no minutes, which the time type will not read.
  v := regexp_replace(v, '^(\d{1,2})\s*(am|pm)$', '\1:00 \2');
  RETURN v::time;
EXCEPTION WHEN others THEN
  RETURN NULL;
END;
$$;

-- Whether the schedule says "open" at p_at. NULL when the hours or timezone are unusable.
CREATE OR REPLACE FUNCTION public.store_hours_open_at(
  p_hours jsonb,
  p_timezone text,
  p_at timestamptz DEFAULT now()
)
RETURNS boolean
LANGUAGE plpgsql
STABLE
SET search_path = ''
AS $$
DECLARE
  v_open time := public.parse_store_time(p_hours -> 'operating_hours' ->> 0);
  v_close time := public.parse_store_time(p_hours -> 'operating_hours' ->> 1);
  v_tz text := coalesce(nullif(btrim(p_timezone), ''), 'Asia/Kolkata');
  v_local time;
BEGIN
  IF v_open IS NULL OR v_close IS NULL OR v_open = v_close THEN
    RETURN NULL;
  END IF;
  IF NOT public.is_valid_timezone(v_tz) THEN
    RETURN NULL;
  END IF;
  v_local := (p_at AT TIME ZONE v_tz)::time;
  IF v_open < v_close THEN
    RETURN v_local >= v_open AND v_local < v_close;
  END IF;
  -- Overnight hours, e.g. 06:00 PM to 02:00 AM.
  RETURN v_local >= v_open OR v_local < v_close;
END;
$$;

-- Turning the feature on, or changing the hours or timezone, applies the schedule right away.
CREATE OR REPLACE FUNCTION public.store_settings_apply_hours_on_change()
RETURNS trigger
LANGUAGE plpgsql
SET search_path = ''
AS $$
DECLARE
  v_should boolean;
BEGIN
  IF NEW.auto_open_close
     AND (NEW.auto_open_close IS DISTINCT FROM OLD.auto_open_close
          OR (NEW.weekly_hours -> 'operating_hours') IS DISTINCT FROM (OLD.weekly_hours -> 'operating_hours')
          OR NEW.timezone IS DISTINCT FROM OLD.timezone) THEN
    v_should := public.store_hours_open_at(NEW.weekly_hours, NEW.timezone, now());
    NEW.auto_hours_last_state := v_should;
    IF v_should IS NOT NULL THEN
      NEW.store_open := v_should;
    END IF;
  ELSIF NOT NEW.auto_open_close THEN
    NEW.auto_hours_last_state := NULL;
  END IF;
  RETURN NEW;
END;
$$;

DROP TRIGGER IF EXISTS store_settings_apply_hours ON public.store_settings;
CREATE TRIGGER store_settings_apply_hours
  BEFORE UPDATE ON public.store_settings
  FOR EACH ROW
  EXECUTE FUNCTION public.store_settings_apply_hours_on_change();

-- Called by cron every minute. Acts only when the schedule crosses an opening or closing time.
CREATE OR REPLACE FUNCTION public.apply_store_hours(p_at timestamptz DEFAULT now())
RETURNS jsonb
LANGUAGE plpgsql
SECURITY DEFINER
SET search_path = ''
AS $$
DECLARE
  v_settings public.store_settings%ROWTYPE;
  v_should boolean;
BEGIN
  SELECT * INTO v_settings FROM public.store_settings LIMIT 1 FOR UPDATE;
  IF NOT FOUND OR NOT v_settings.auto_open_close THEN
    RETURN jsonb_build_object('changed', false, 'reason', 'automatic hours are off');
  END IF;

  v_should := public.store_hours_open_at(v_settings.weekly_hours, v_settings.timezone, p_at);
  IF v_should IS NULL THEN
    RETURN jsonb_build_object('changed', false, 'reason', 'opening hours are not readable');
  END IF;
  IF v_settings.auto_hours_last_state IS NOT DISTINCT FROM v_should THEN
    RETURN jsonb_build_object('changed', false, 'store_open', v_settings.store_open);
  END IF;

  UPDATE public.store_settings
     SET store_open = v_should,
         auto_hours_last_state = v_should
   WHERE id = v_settings.id;

  RETURN jsonb_build_object(
    'changed', v_settings.store_open IS DISTINCT FROM v_should,
    'store_open', v_should
  );
END;
$$;

REVOKE ALL ON FUNCTION public.apply_store_hours(timestamptz) FROM PUBLIC, anon, authenticated;

-- Manager switch for the web dashboard.
CREATE OR REPLACE FUNCTION public.set_store_auto_hours(p_enabled boolean)
RETURNS jsonb
LANGUAGE plpgsql
SECURITY DEFINER
SET search_path = ''
AS $$
DECLARE
  v_settings public.store_settings%ROWTYPE;
BEGIN
  IF public.current_role()::text <> 'manager' THEN
    RAISE EXCEPTION 'Only a manager can change automatic store hours' USING ERRCODE = '42501';
  END IF;
  IF p_enabled IS NULL THEN
    RAISE EXCEPTION 'p_enabled is required' USING ERRCODE = '22023';
  END IF;

  UPDATE public.store_settings
     SET auto_open_close = p_enabled
   WHERE id = (SELECT id FROM public.store_settings LIMIT 1)
  RETURNING * INTO v_settings;

  IF p_enabled AND public.store_hours_open_at(v_settings.weekly_hours, v_settings.timezone) IS NULL THEN
    RETURN jsonb_build_object(
      'error', 'INVALID_HOURS',
      'message', 'Automatic hours are on, but the opening and closing times could not be read. Use a format like 08:00 AM.',
      'auto_open_close', true,
      'store_open', v_settings.store_open
    );
  END IF;

  RETURN jsonb_build_object(
    'success', true,
    'auto_open_close', v_settings.auto_open_close,
    'store_open', v_settings.store_open
  );
END;
$$;

REVOKE ALL ON FUNCTION public.set_store_auto_hours(boolean) FROM PUBLIC, anon;
GRANT EXECUTE ON FUNCTION public.set_store_auto_hours(boolean) TO authenticated;

-- Staff app: same signature, more fields.
CREATE OR REPLACE FUNCTION public.staff_store_status()
RETURNS jsonb
LANGUAGE plpgsql
STABLE
SECURITY DEFINER
SET search_path = ''
AS $$
DECLARE
  v_settings public.store_settings%ROWTYPE;
BEGIN
  IF public.current_role()::text NOT IN ('staff', 'manager') THEN
    RAISE EXCEPTION 'Only store staff can read the store status' USING ERRCODE = '42501';
  END IF;

  SELECT * INTO v_settings FROM public.store_settings LIMIT 1;

  RETURN jsonb_build_object(
    'store_open', COALESCE(v_settings.store_open, true),
    'auto_open_close', COALESCE(v_settings.auto_open_close, false),
    'opens_at', v_settings.weekly_hours -> 'operating_hours' ->> 0,
    'closes_at', v_settings.weekly_hours -> 'operating_hours' ->> 1,
    'hours_valid', public.store_hours_open_at(v_settings.weekly_hours, v_settings.timezone) IS NOT NULL
  );
END;
$$;

REVOKE ALL ON FUNCTION public.staff_store_status() FROM PUBLIC, anon;
GRANT EXECUTE ON FUNCTION public.staff_store_status() TO authenticated;

SELECT cron.unschedule('store-hours-every-minute')
WHERE EXISTS (SELECT 1 FROM cron.job WHERE jobname = 'store-hours-every-minute');

SELECT cron.schedule(
  'store-hours-every-minute',
  '* * * * *',
  'SELECT public.apply_store_hours()'
);

-- The owner asked for this behaviour, so it starts on. Turn it off on the web Settings page.
UPDATE public.store_settings SET auto_open_close = true;

NOTIFY pgrst, 'reload schema';

COMMIT;
