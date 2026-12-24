-- Store staff may write to customers too, not only managers (owner's decision, 2026-12-24).
-- Riders and customers still cannot. Everything else in both functions is unchanged:
-- the length limits, the 2 minute wait, the queue and the history with the sender's id.

CREATE OR REPLACE FUNCTION public.send_broadcast_notification(p_title text, p_body text)
 RETURNS jsonb
 LANGUAGE plpgsql
 SECURITY DEFINER
 SET search_path TO ''
AS $function$
DECLARE
  v_title text := btrim(coalesce(p_title, ''));
  v_body text := btrim(coalesce(p_body, ''));
  v_devices integer;
  v_queue_id uuid;
  v_id uuid;
BEGIN
  IF public.current_role()::text NOT IN ('manager', 'staff') THEN
    RAISE EXCEPTION 'Only store staff can send store announcements' USING ERRCODE = '42501';
  END IF;

  IF char_length(v_title) NOT BETWEEN 1 AND 65 THEN
    RETURN jsonb_build_object('error', 'INVALID_TITLE',
      'message', 'The title must be 1 to 65 characters.');
  END IF;
  IF char_length(v_body) NOT BETWEEN 1 AND 240 THEN
    RETURN jsonb_build_object('error', 'INVALID_BODY',
      'message', 'The message must be 1 to 240 characters.');
  END IF;

  -- One announcement at a time, so a double click cannot notify every customer twice.
  PERFORM pg_advisory_xact_lock(hashtext('send_broadcast_notification'));
  IF EXISTS (
    SELECT 1 FROM public.broadcast_notifications
    WHERE created_at > now() - interval '2 minutes'
  ) THEN
    RETURN jsonb_build_object('error', 'TOO_SOON',
      'message', 'An announcement was sent less than 2 minutes ago. Wait a moment before sending another.');
  END IF;

  SELECT count(*) INTO v_devices FROM public.device_tokens WHERE app_flavour = 'customer';

  INSERT INTO public.push_queue (audience, user_id, title, body, data)
  VALUES ('customer', NULL, v_title, v_body,
          jsonb_build_object('channel', 'announcements', 'kind', 'broadcast'))
  RETURNING id INTO v_queue_id;

  INSERT INTO public.broadcast_notifications (title, body, push_queue_id, device_count, created_by)
  VALUES (v_title, v_body, v_queue_id, v_devices, auth.uid())
  RETURNING id INTO v_id;

  RETURN jsonb_build_object('success', true, 'id', v_id, 'device_count', v_devices);
END;
$function$;

CREATE OR REPLACE FUNCTION public.list_broadcast_notifications()
 RETURNS jsonb
 LANGUAGE plpgsql
 STABLE SECURITY DEFINER
 SET search_path TO ''
AS $function$
BEGIN
  IF public.current_role()::text NOT IN ('manager', 'staff') THEN
    RAISE EXCEPTION 'Only store staff can read store announcements' USING ERRCODE = '42501';
  END IF;

  RETURN jsonb_build_object(
    'device_count', (SELECT count(*) FROM public.device_tokens WHERE app_flavour = 'customer'),
    'items', COALESCE((
      SELECT jsonb_agg(row_to_json(t) ORDER BY t.created_at DESC)
      FROM (
        SELECT b.id, b.title, b.body, b.device_count, b.created_at,
               q.sent_at,
               CASE
                 WHEN q.sent_at IS NOT NULL AND q.last_error IS NULL THEN 'sent'
                 WHEN q.sent_at IS NOT NULL THEN 'not_sent'
                 WHEN q.attempts >= 5 THEN 'failed'
                 ELSE 'sending'
               END AS status
        FROM public.broadcast_notifications b
        LEFT JOIN public.push_queue q ON q.id = b.push_queue_id
        ORDER BY b.created_at DESC
        LIMIT 50
      ) t
    ), '[]'::jsonb)
  );
END;
$function$;

NOTIFY pgrst, 'reload schema';
