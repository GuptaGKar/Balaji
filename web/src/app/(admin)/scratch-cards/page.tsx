import { createServerSupabaseClient } from "@/lib/supabase-server";
import ScratchCardsClient from "./ScratchCardsClient";

/**
 * Resolve the role on the server so staff only see a read-only view. RLS stays
 * the enforcement point (settings and reward-pool writes are manager-only).
 */
export default async function ScratchCardsPage() {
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

  return <ScratchCardsClient canManage={canManage} />;
}
