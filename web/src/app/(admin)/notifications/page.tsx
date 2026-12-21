import { createServerSupabaseClient } from "@/lib/supabase-server";
import NotificationsClient from "./NotificationsClient";

/** Managers send announcements; the database refuses anyone else as well. */
export default async function NotificationsPage() {
  const supabase = await createServerSupabaseClient();
  const {
    data: { user },
  } = await supabase.auth.getUser();

  let canManage = false;
  if (user) {
    const { data: profile } = await supabase
      .from("profiles")
      .select("role, is_active")
      .eq("id", user.id)
      .single();
    canManage = profile?.is_active === true && profile.role === "manager";
  }

  return <NotificationsClient canManage={canManage} />;
}
