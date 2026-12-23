// Supabase Edge Function: cleanup-media
// Deletes the files queued in public.media_deletions when a customer deletes their account.
// Called every five minutes by public.trigger_media_cleanup(), and only while files are waiting.
//
// Secret: PUSH_WEBHOOK_SECRET (the one send-push uses); callers send it in x-push-secret.
// Deploy: supabase functions deploy cleanup-media --no-verify-jwt

import { createClient } from "npm:@supabase/supabase-js@2";

type Row = { id: number; bucket: string; path: string; attempts: number };

Deno.serve(async (req) => {
  const secret = Deno.env.get("PUSH_WEBHOOK_SECRET");
  if (!secret || req.headers.get("x-push-secret") !== secret) {
    return new Response("Forbidden", { status: 403 });
  }

  const supabase = createClient(
    Deno.env.get("SUPABASE_URL")!,
    Deno.env.get("SUPABASE_SERVICE_ROLE_KEY")!,
  );
  const { data, error } = await supabase
    .from("media_deletions")
    .select("id, bucket, path, attempts")
    .lt("attempts", 10)
    .order("id")
    .limit(200);
  if (error) return Response.json({ error: error.message }, { status: 500 });

  let deleted = 0;
  let failed = 0;
  for (const bucket of new Set((data as Row[]).map((row) => row.bucket))) {
    const rows = (data as Row[]).filter((row) => row.bucket === bucket);
    // A file that is already gone is not an error, so a repeated run is harmless.
    const { error: removeError } = await supabase.storage
      .from(bucket)
      .remove(rows.map((row) => row.path));
    if (removeError) {
      failed += rows.length;
      for (const row of rows) {
        await supabase
          .from("media_deletions")
          .update({ attempts: row.attempts + 1, last_error: removeError.message.slice(0, 300) })
          .eq("id", row.id);
      }
      continue;
    }
    const { error: doneError } = await supabase
      .from("media_deletions")
      .delete()
      .in("id", rows.map((row) => row.id));
    if (doneError) failed += rows.length;
    else deleted += rows.length;
  }
  // Counts only: the paths contain customer ids.
  return Response.json({ deleted, failed });
});
