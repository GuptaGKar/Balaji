-- Deleting an account left the customer's product requests, reviews, photos, favourites, alerts, queued
-- messages, phone tokens and referral code behind (test 040). Orders and bills keep their amounts and
-- items for accounting, as before.
--
-- Files can only be deleted through the Storage API, so their paths are queued here and the
-- cleanup-media Edge Function removes them within minutes.
BEGIN;

CREATE TABLE public.media_deletions (
  id bigint GENERATED ALWAYS AS IDENTITY PRIMARY KEY,
  bucket text NOT NULL CHECK (bucket IN ('order-images', 'order-proofs')),
  path text NOT NULL CHECK (btrim(path) <> ''),
  attempts integer NOT NULL DEFAULT 0,
  last_error text,
  requested_at timestamptz NOT NULL DEFAULT now(),
  UNIQUE (bucket, path)
);
ALTER TABLE public.media_deletions ENABLE ROW LEVEL SECURITY;
REVOKE ALL ON public.media_deletions FROM PUBLIC, anon, authenticated, service_role;
GRANT SELECT, UPDATE, DELETE ON public.media_deletions TO service_role;

-- Everything about a customer that nothing has to keep. Internal: called by delete_my_account.
CREATE FUNCTION public.purge_customer_data(p_user_id uuid)
RETURNS void
LANGUAGE plpgsql
SECURITY DEFINER
SET search_path = ''
AS $$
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
  -- The phone must not get store announcements for an account that no longer exists.
  DELETE FROM public.device_tokens WHERE user_id = p_user_id;
  DELETE FROM public.push_queue
  WHERE user_id = p_user_id
     OR order_id IN (SELECT id FROM public.orders WHERE customer_id = p_user_id);
  DELETE FROM public.referral_codes WHERE user_id = p_user_id;
  UPDATE public.coupons SET active = false, updated_at = now()
  WHERE owner_user_id = p_user_id AND active;
END;
$$;
REVOKE ALL ON FUNCTION public.purge_customer_data(uuid) FROM PUBLIC, anon, authenticated, service_role;

CREATE OR REPLACE FUNCTION public.delete_my_account(p_confirmation text)
 RETURNS jsonb
 LANGUAGE plpgsql
 SECURITY DEFINER
 SET search_path TO ''
AS $function$
DECLARE
  v_user_id uuid := auth.uid();
  v_profile public.profiles%ROWTYPE;
  v_order_count integer := 0;
  v_address_count integer := 0;
BEGIN
  IF v_user_id IS NULL THEN
    RETURN jsonb_build_object('error', 'UNAUTHENTICATED', 'message', 'Login required');
  END IF;

  IF upper(btrim(COALESCE(p_confirmation, ''))) <> 'DELETE' THEN
    RETURN jsonb_build_object(
      'error', 'CONFIRMATION_REQUIRED',
      'message', 'Type DELETE to confirm account deletion'
    );
  END IF;

  SELECT * INTO v_profile FROM public.profiles WHERE id = v_user_id FOR UPDATE;
  IF NOT FOUND OR NOT v_profile.is_active THEN
    RETURN jsonb_build_object('error', 'NOT_ACTIVE', 'message', 'This account is not active');
  END IF;

  -- Only customers can self-delete. Staff/rider accounts are provisioned and
  -- removed by a manager through the admin tooling.
  IF v_profile.role <> 'customer' THEN
    RETURN jsonb_build_object(
      'error', 'FORBIDDEN',
      'message', 'Staff accounts must be removed by the store manager'
    );
  END IF;

  -- Keep an in-flight delivery operable; the customer can delete once every
  -- order reaches a terminal state.
  IF EXISTS (
    SELECT 1
    FROM public.orders
    WHERE customer_id = v_user_id
      AND status NOT IN ('delivered', 'cancelled', 'rejected', 'delivery_failed')
  ) THEN
    RETURN jsonb_build_object(
      'error', 'ACTIVE_ORDERS',
      'message', 'Finish or cancel your active orders before deleting your account'
    );
  END IF;

  SELECT count(*) INTO v_order_count FROM public.orders WHERE customer_id = v_user_id;
  SELECT count(*) INTO v_address_count FROM public.addresses WHERE customer_id = v_user_id;

  -- Requests, reviews, photos, favourites, alerts, queued messages, devices and referral code.
  PERFORM public.purge_customer_data(v_user_id);

  -- Remove direct personal data. Orders and bills keep only the amounts and
  -- item snapshots needed for accounting; names, phones, notes and addresses
  -- are erased.
  DELETE FROM public.addresses WHERE customer_id = v_user_id;

  UPDATE public.orders
  SET address_snapshot = jsonb_build_object('deleted', true),
      customer_note = NULL
  WHERE customer_id = v_user_id;

  UPDATE public.bills b
  SET customer_name = NULL,
      customer_phone = NULL
  WHERE b.order_id IN (SELECT id FROM public.orders WHERE customer_id = v_user_id);

  UPDATE public.profiles
  SET display_name = 'Deleted customer',
      phone = NULL,
      login_id = NULL,
      is_active = false,
      must_change_password = false
  WHERE id = v_user_id;

  -- Free-text operational reasons can contain customer details. Keep the
  -- status transition itself but remove the free text.
  UPDATE public.order_status_events
  SET reason = NULL
  WHERE order_id IN (SELECT id FROM public.orders WHERE customer_id = v_user_id);

  -- Remove queued messages for this customer; future notification workers must
  -- not send to a deleted account.
  DELETE FROM public.notification_outbox
  WHERE order_id IN (SELECT id FROM public.orders WHERE customer_id = v_user_id);

  -- Inventory notes may repeat a customer-supplied cancellation reason.
  UPDATE public.inventory_movements
  SET note = NULL
  WHERE reference_type = 'order'
    AND reference_id IN (SELECT id FROM public.orders WHERE customer_id = v_user_id);

  -- The profile update above fires the audit trigger. Scrub profile/order/bill
  -- JSON snapshots and free-text reasons without removing the audit rows.
  UPDATE public.audit_logs
  SET before = before
        - 'display_name' - 'phone' - 'login_id' - 'address_snapshot'
        - 'customer_name' - 'customer_phone' - 'customer_note' - 'reason'
        - 'recipient_name',
      after = after
        - 'display_name' - 'phone' - 'login_id' - 'address_snapshot'
        - 'customer_name' - 'customer_phone' - 'customer_note' - 'reason'
        - 'recipient_name'
  WHERE (entity_type = 'profiles' AND entity_id = v_user_id::text)
     OR (entity_type = 'orders' AND entity_id IN (
           SELECT id::text FROM public.orders WHERE customer_id = v_user_id
         ))
     OR (entity_type = 'bills' AND entity_id IN (
           SELECT b.id::text
           FROM public.bills b
           WHERE b.order_id IN (
             SELECT id FROM public.orders WHERE customer_id = v_user_id
           )
         ));

  -- Remove credentials and sign-in identifiers. The auth row is retained only
  -- because orders reference the profile; it is banned and contains no PII.
  DELETE FROM auth.identities WHERE user_id = v_user_id;
  DELETE FROM auth.sessions WHERE user_id = v_user_id;
  UPDATE auth.users
  SET phone = NULL,
      phone_confirmed_at = NULL,
      phone_change = NULL,
      phone_change_token = NULL,
      email = NULL,
      email_confirmed_at = NULL,
      email_change = NULL,
      email_change_token_new = NULL,
      email_change_token_current = NULL,
      encrypted_password = NULL,
      raw_user_meta_data = '{}'::jsonb,
      raw_app_meta_data = '{}'::jsonb,
      banned_until = 'infinity',
      updated_at = now()
  WHERE id = v_user_id;

  INSERT INTO public.audit_logs (
    actor_id, action, entity_type, entity_id, before, after
  ) VALUES (
    v_user_id,
    'account_deleted',
    'profile',
    v_user_id::text,
    jsonb_build_object('role', v_profile.role::text),
    jsonb_build_object(
      'deleted', true,
      'orders_retained', v_order_count,
      'addresses_deleted', v_address_count
    )
  );

  RETURN jsonb_build_object(
    'success', true,
    'orders_retained', v_order_count,
    'addresses_deleted', v_address_count,
    'message', 'Your account and personal data have been deleted'
  );
END;
$function$;

-- Same caller and secret as trigger_push_drain. Silent while there is nothing to delete.
CREATE FUNCTION public.trigger_media_cleanup()
RETURNS void
LANGUAGE plpgsql
SECURITY DEFINER
SET search_path = ''
AS $$
DECLARE
  v_secret text;
BEGIN
  IF NOT EXISTS (SELECT 1 FROM public.media_deletions WHERE attempts < 10) THEN
    RETURN;
  END IF;
  SELECT decrypted_secret INTO v_secret
  FROM vault.decrypted_secrets WHERE name = 'push_webhook_secret' LIMIT 1;
  IF COALESCE(v_secret, '') = '' THEN
    RAISE WARNING 'media cleanup skipped: vault secret push_webhook_secret is missing';
    RETURN;
  END IF;
  PERFORM net.http_post(
    url := 'https://czbwwnlnmhhzketyjnzt.supabase.co/functions/v1/cleanup-media',
    headers := jsonb_build_object('Content-Type', 'application/json', 'x-push-secret', v_secret),
    body := '{}'::jsonb,
    timeout_milliseconds := 30000
  );
END;
$$;
REVOKE ALL ON FUNCTION public.trigger_media_cleanup() FROM PUBLIC, anon, authenticated, service_role;

SELECT cron.schedule('cleanup-media-every-5-minutes', '*/5 * * * *', $$SELECT public.trigger_media_cleanup()$$);

-- Accounts deleted before this update.
SELECT public.purge_customer_data(id) FROM public.profiles
WHERE role = 'customer' AND NOT is_active AND display_name = 'Deleted customer' AND phone IS NULL;

COMMIT;

NOTIFY pgrst, 'reload schema';
