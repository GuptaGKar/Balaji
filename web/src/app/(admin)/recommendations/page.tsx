import { createServerSupabaseClient } from "@/lib/supabase-server";
import RecommendationsClient from "./RecommendationsClient";

/** Managers see how suggestions are worked out; the database refuses anyone else as well. */
export default async function RecommendationsPage() {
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

  return <RecommendationsClient canManage={canManage} />;
}
