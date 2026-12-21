import { createServerSupabaseClient } from "@/lib/supabase-server";
import ReferralsClient from "./ReferralsClient";

/**
 * Resolve the role on the server so staff only see a read-only view. RLS stays
 * the enforcement point (settings update is manager-only).
 */
export default async function ReferralsPage() {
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

  return <ReferralsClient canManage={canManage} />;
}
