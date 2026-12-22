"use client";

import { useCallback, useEffect, useMemo, useState } from "react";
import { createClient } from "@/lib/supabase";
import { formatDateTime } from "@/lib/format";
import { formatRupees, parseRupees } from "@/lib/money";
import { cn } from "@/lib/utils";
import {
  UserPlus,
  Lock,
  Loader2,
  RefreshCw,
  Save,
  RotateCcw,
  CheckCircle,
  Clock,
  XCircle,
  AlertTriangle,
  Gift,
  Users,
} from "lucide-react";
import { toast } from "sonner";

type RewardType = "percent_off" | "rupees_off" | "free_delivery" | "free_item";

type ReferralSettings = {
  id: boolean;
  enabled: boolean;
  referrer_reward_type: RewardType;
  referrer_reward_value: number;
  referrer_min_order_paise: number;
  referrer_max_discount_paise: number | null;
  referrer_free_item_product_ids: string[] | null;
  referrer_free_item_qty: number;
  referee_reward_type: RewardType;
  referee_reward_value: number;
  referee_min_order_paise: number;
  referee_max_discount_paise: number | null;
  referee_free_item_product_ids: string[] | null;
  referee_free_item_qty: number;
  coupon_expiry_days: number;
  referee_expiry_days: number | null;
  updated_by: string | null;
  updated_at: string | null;
};

type Redemption = {
  id: string;
  referrer_id: string;
  referee_id: string;
  code: string;
  status: "pending" | "rewarded" | "cancelled";
  created_at: string;
  rewarded_at: string | null;
};

type ProfileLite = {
  id: string;
  display_name: string | null;
  phone: string | null;
  login_id: string | null;
};

type ProductLite = {
  id: string;
  name: string;
  sku: string;
  active: boolean;
};

type RewardDraft = {
  type: RewardType;
  value: string;
  minRupees: string;
  maxRupees: string;
  freeItemProductIds: string[];
  freeItemQty: string;
};

type SettingsForm = {
  expiryDays: string;
  referee: RewardDraft;
};

function paiseToInput(paise: number | null): string {
  if (paise === null || paise === undefined) return "";
  return String(paise / 100);
}

function rewardValueInput(type: RewardType, value: number): string {
  if (type === "percent_off") return value > 0 ? String(value) : "";
  if (type === "rupees_off") return value > 0 ? paiseToInput(value) : "";
  return "";
}

function draftFromSettings(
  type: RewardType,
  value: number,
  minOrderPaise: number,
  maxDiscountPaise: number | null,
  freeItemIds: string[] | null,
  freeItemQty: number,
): RewardDraft {
  return {
    type,
    value: rewardValueInput(type, value),
    minRupees: paiseToInput(minOrderPaise),
    maxRupees: paiseToInput(maxDiscountPaise),
    freeItemProductIds: freeItemIds ?? [],
    freeItemQty: String(freeItemQty || 1),
  };
}

function formFromSettings(settings: ReferralSettings): SettingsForm {
  return {
    expiryDays: String(settings.referee_expiry_days ?? settings.coupon_expiry_days ?? 30),
    referee: draftFromSettings(
      settings.referee_reward_type,
      settings.referee_reward_value,
      settings.referee_min_order_paise,
      settings.referee_max_discount_paise,
      settings.referee_free_item_product_ids,
      settings.referee_free_item_qty,
    ),
  };
}

function describeReward(
  type: RewardType,
  value: number,
  minOrderPaise: number,
  maxDiscountPaise: number | null,
  freeItemIds: string[] | null,
  freeItemQty: number,
  productName: (id: string) => string,
): string {
  let main: string;
  if (type === "percent_off") {
    main = `${value}% off`;
    if (maxDiscountPaise) main += ` (cap ${formatRupees(maxDiscountPaise)})`;
  } else if (type === "rupees_off") {
    main = `${formatRupees(value)} off`;
  } else if (type === "free_delivery") {
    main = "Free delivery";
  } else {
    const names = (freeItemIds ?? []).map(productName);
    main = `Free item × ${freeItemQty}: ${names.length ? names.join(", ") : "no products"}`;
  }
  if (minOrderPaise > 0) main += ` · min basket ${formatRupees(minOrderPaise)}`;
  return main;
}

function parseRewardDraft(
  prefix: "referrer" | "referee",
  label: string,
  draft: RewardDraft,
): Record<string, unknown> {
  const type = draft.type;
  let value = 0;

  if (type === "percent_off") {
    const num = Number(draft.value.trim());
    if (!Number.isInteger(num) || num < 1 || num > 100) {
      throw new Error(`${label} percentage must be a whole number between 1 and 100.`);
    }
    value = num;
  } else if (type === "rupees_off") {
    const parsed = parseRupees(draft.value);
    if (parsed === null || parsed <= 0) {
      throw new Error(`${label} rupee value must be greater than zero.`);
    }
    value = parsed;
  }

  if (type === "free_item" && draft.freeItemProductIds.length === 0) {
    throw new Error(`Select at least one free item product for the ${label.toLowerCase()} reward.`);
  }

  let minOrderPaise = 0;
  if (draft.minRupees.trim()) {
    const parsed = parseRupees(draft.minRupees);
    if (parsed === null) {
      throw new Error(`${label} min basket value is not a valid rupee amount.`);
    }
    minOrderPaise = parsed;
  }

  let maxDiscountPaise: number | null = null;
  if (type === "percent_off" || type === "rupees_off") {
    if (draft.maxRupees.trim()) {
      const parsed = parseRupees(draft.maxRupees);
      if (parsed === null || parsed <= 0) {
        throw new Error(`${label} max discount cap must be a valid rupee amount above zero.`);
      }
      maxDiscountPaise = parsed;
    }
  }

  let freeItemQty = 1;
  if (type === "free_item") {
    const parsed = Number(draft.freeItemQty.trim() || "1");
    if (!Number.isInteger(parsed) || parsed < 1) {
      throw new Error(`${label} free item quantity must be a whole number of at least 1.`);
    }
    freeItemQty = parsed;
  }

  return {
    [`${prefix}_reward_type`]: type,
    [`${prefix}_reward_value`]: value,
    [`${prefix}_min_order_paise`]: minOrderPaise,
    [`${prefix}_max_discount_paise`]: maxDiscountPaise,
    [`${prefix}_free_item_product_ids`]: type === "free_item" ? draft.freeItemProductIds : [],
    [`${prefix}_free_item_qty`]: freeItemQty,
  };
}

function profileLabel(profile: ProfileLite | undefined): string {
  if (!profile) return "Unknown customer";
  return (
    profile.display_name?.trim() ||
    profile.phone ||
    profile.login_id ||
    `Customer ${profile.id.slice(0, 8)}`
  );
}

const REWARD_TYPE_OPTIONS: { value: RewardType; label: string }[] = [
  { value: "percent_off", label: "Percent off" },
  { value: "rupees_off", label: "Rupees off" },
  { value: "free_delivery", label: "Free delivery" },
  { value: "free_item", label: "Free item" },
];

export default function ReferralsClient({ canManage }: { canManage: boolean }) {
  const supabase = createClient();
  const [loading, setLoading] = useState(true);
  const [loadError, setLoadError] = useState("");
  const [settings, setSettings] = useState<ReferralSettings | null>(null);
  const [form, setForm] = useState<SettingsForm | null>(null);
  const [redemptions, setRedemptions] = useState<Redemption[]>([]);
  const [profiles, setProfiles] = useState<Record<string, ProfileLite>>({});
  const [products, setProducts] = useState<ProductLite[]>([]);
  const [saving, setSaving] = useState(false);
  const [saveError, setSaveError] = useState("");
  const [switching, setSwitching] = useState(false);

  const loadData = useCallback(async () => {
    setLoading(true);
    setLoadError("");
    try {
      const [settingsRes, redemptionsRes, productsRes] = await Promise.all([
        supabase.from("referral_settings").select("*").eq("id", true).single(),
        supabase
          .from("referral_redemptions")
          .select("id, referrer_id, referee_id, code, status, created_at, rewarded_at")
          .order("created_at", { ascending: false })
          .limit(300),
        supabase.from("products").select("id, name, sku, active").order("name"),
      ]);

      if (settingsRes.error) throw settingsRes.error;
      if (redemptionsRes.error) throw redemptionsRes.error;
      if (productsRes.error) throw productsRes.error;

      const loadedSettings = settingsRes.data as ReferralSettings;
      const rows = (redemptionsRes.data as Redemption[] | null) ?? [];
      const ids = Array.from(new Set(rows.flatMap((row) => [row.referrer_id, row.referee_id])));
      const nextProfiles: Record<string, ProfileLite> = {};
      if (ids.length > 0) {
        const { data: profileRows, error: profileError } = await supabase
          .from("profiles")
          .select("id, display_name, phone, login_id")
          .in("id", ids);
        if (profileError) throw profileError;
        ((profileRows as ProfileLite[] | null) ?? []).forEach((profile) => {
          nextProfiles[profile.id] = profile;
        });
      }

      setSettings(loadedSettings);
      setForm(formFromSettings(loadedSettings));
      setRedemptions(rows);
      setProfiles(nextProfiles);
      setProducts((productsRes.data as ProductLite[] | null) ?? []);
    } catch (err: unknown) {
      const message = err instanceof Error ? err.message : "Failed to load referral settings";
      setLoadError(message);
      toast.error(message);
    } finally {
      setLoading(false);
    }
  }, [supabase]);

  useEffect(() => {
    void loadData();
  }, [loadData]);

  const productMap = useMemo(() => {
    const map = new Map<string, ProductLite>();
    products.forEach((product) => map.set(product.id, product));
    return map;
  }, [products]);

  const productName = useCallback(
    (id: string) => productMap.get(id)?.name || "Product",
    [productMap],
  );

  const pendingCount = redemptions.filter((row) => row.status === "pending").length;
  const rewardedCount = redemptions.filter((row) => row.status === "rewarded").length;

  const updateReferee = (patch: Partial<RewardDraft>) => {
    setForm((current) => {
      if (!current) return current;
      return {
        ...current,
        referee: { ...current.referee, ...patch },
      };
    });
  };

  const handleSave = async (event: React.FormEvent) => {
    event.preventDefault();
    if (!form || !canManage) return;
    setSaveError("");
    try {
      const expiryDays = Number(form.expiryDays.trim());
      if (!Number.isInteger(expiryDays) || expiryDays < 1) {
        throw new Error("Coupon expiry must be a whole number of days of at least 1.");
      }
      const refereePayload = parseRewardDraft("referee", "New customer", form.referee);

      setSaving(true);
      const { data: userData } = await supabase.auth.getUser();
      const { data, error } = await supabase
        .from("referral_settings")
        .update({
          referee_expiry_days: expiryDays,
          ...refereePayload,
          updated_by: userData.user?.id ?? null,
        })
        .eq("id", true)
        .select()
        .single();
      if (error) throw error;

      const updated = data as ReferralSettings;
      setSettings(updated);
      setForm(formFromSettings(updated));
      toast.success("Referral settings saved");
    } catch (err: unknown) {
      const message = err instanceof Error ? err.message : "Could not save referral settings";
      setSaveError(message);
      toast.error(message);
    } finally {
      setSaving(false);
    }
  };

  // Its own save, so switching never depends on, or saves, half-typed rewards below.
  const switchProgramme = async (enabled: boolean) => {
    if (
      !window.confirm(
        enabled
          ? "Switch referrals on? Customers will see their code and the coupons saved on this page."
          : "Switch referrals off? No new codes can be used. Friends who already joined still get their coupons.",
      )
    )
      return;
    setSwitching(true);
    const { data: userData } = await supabase.auth.getUser();
    const { data, error } = await supabase
      .from("referral_settings")
      .update({ enabled, updated_by: userData.user?.id ?? null })
      .eq("id", true)
      .select()
      .single();
    setSwitching(false);
    if (error) {
      toast.error(`Could not switch referrals ${enabled ? "on" : "off"}. ${error.message}`);
      return;
    }
    setSettings(data as ReferralSettings);
    toast.success(`Referrals are ${enabled ? "on" : "off"}`);
  };

  if (loading) {
    return (
      <div className="flex flex-col items-center justify-center p-12 text-slate-400">
        <Loader2 className="mb-3 h-8 w-8 animate-spin text-primary-600" />
        <p className="text-sm">Loading referral programme...</p>
      </div>
    );
  }

  if (loadError || !settings || !form) {
    return (
      <div className="rounded-2xl border border-red-200 bg-red-50 p-8 text-center">
        <AlertTriangle className="mx-auto mb-3 h-10 w-10 text-red-500" />
        <h1 className="text-lg font-bold text-red-900">Could not load referrals</h1>
        <p className="mt-1 text-sm text-red-700">{loadError || "Settings are unavailable."}</p>
        <button
          type="button"
          onClick={() => void loadData()}
          className="mt-4 inline-flex items-center gap-2 rounded-xl bg-red-600 px-4 py-2 text-sm font-semibold text-white hover:bg-red-700"
        >
          <RefreshCw className="h-4 w-4" /> Retry
        </button>
      </div>
    );
  }

  return (
    <div className="space-y-6">
      <div className="flex flex-col gap-4 sm:flex-row sm:items-center sm:justify-between">
        <div>
          <h1 className="flex items-center gap-2 text-2xl font-bold tracking-tight text-slate-900">
            <UserPlus className="h-6 w-6 text-primary-600" /> Referral Programme
          </h1>
          <p className="mt-1 text-sm text-slate-500">
            Customers share their code. After the new customer&apos;s first delivered order they get
            a coupon, and the referrer gets the coupon set for their number of referrals.
          </p>
        </div>
        <button
          type="button"
          onClick={() => void loadData()}
          className="inline-flex items-center gap-2 self-start rounded-xl border border-slate-200 bg-white px-4 py-2 text-sm font-semibold text-slate-700 hover:bg-slate-50"
        >
          <RefreshCw className="h-4 w-4" /> Refresh
        </button>
      </div>

      {!canManage && (
        <div
          role="status"
          className="flex items-start gap-3 rounded-2xl border border-slate-200 bg-slate-50 p-4 text-sm text-slate-700"
        >
          <Lock className="mt-0.5 h-5 w-5 flex-shrink-0 text-slate-500" />
          <div>
            <p className="font-bold text-slate-900">Read-only referral view</p>
            <p className="text-xs text-slate-600">
              Staff accounts can view referral activity and current reward rules. Only a manager can
              change referral settings.
            </p>
          </div>
        </div>
      )}

      <section
        aria-label="Referral status"
        className={cn(
          "flex flex-col gap-4 rounded-2xl border p-5 sm:flex-row sm:items-center sm:justify-between",
          settings.enabled ? "border-green-300 bg-green-50" : "border-amber-300 bg-amber-50",
        )}
      >
        <div>
          <h2 className="text-lg font-bold text-slate-900">
            Referrals are {settings.enabled ? "on" : "off"}
          </h2>
          <p className="mt-1 text-sm text-slate-700">
            {settings.enabled
              ? "Customers can share their code and enter a friend's code in the app."
              : "Customers do not see referrals in the app. Check both rewards below, then switch on."}
          </p>
        </div>
        {canManage && (
          <button
            type="button"
            disabled={switching}
            onClick={() => void switchProgramme(!settings.enabled)}
            className={cn(
              "inline-flex min-h-11 flex-shrink-0 items-center justify-center gap-2 rounded-xl px-5 py-2 text-sm font-semibold disabled:opacity-60",
              settings.enabled
                ? "border border-slate-300 bg-white text-slate-800 hover:bg-slate-50"
                : "bg-primary-600 text-white hover:bg-primary-700",
            )}
          >
            {switching && <Loader2 className="h-4 w-4 animate-spin" />}
            {settings.enabled ? "Switch off" : "Switch on"}
          </button>
        )}
      </section>

      <div className="grid grid-cols-1 gap-4 sm:grid-cols-3">
        <div className="rounded-2xl border border-slate-200 bg-white p-5 shadow-xs">
          <div className="flex items-center justify-between text-xs font-bold uppercase tracking-wider text-slate-400">
            <span>Tracked referrals</span>
            <Users className="h-4 w-4" />
          </div>
          <p className="mt-2 text-3xl font-extrabold text-slate-900">{redemptions.length}</p>
          <p className="mt-1 text-xs text-slate-500">One entry per referred customer</p>
        </div>
        <div className="rounded-2xl border border-amber-200 bg-amber-50/60 p-5 shadow-xs">
          <div className="flex items-center justify-between text-xs font-bold uppercase tracking-wider text-amber-700">
            <span>Pending first delivery</span>
            <Clock className="h-4 w-4" />
          </div>
          <p className="mt-2 text-3xl font-extrabold text-amber-900">{pendingCount}</p>
          <p className="mt-1 text-xs text-amber-700">Rewards issue after delivery</p>
        </div>
        <div className="rounded-2xl border border-primary-200 bg-primary-50/60 p-5 shadow-xs">
          <div className="flex items-center justify-between text-xs font-bold uppercase tracking-wider text-primary-700">
            <span>Rewarded referrals</span>
            <CheckCircle className="h-4 w-4" />
          </div>
          <p className="mt-2 text-3xl font-extrabold text-primary-900">{rewardedCount}</p>
          <p className="mt-1 text-xs text-primary-700">
            Referred customer has had a delivered order
          </p>
        </div>
      </div>

      <form
        onSubmit={handleSave}
        className="space-y-5 rounded-2xl border border-slate-200 bg-white p-6 shadow-xs"
      >
        <div className="flex flex-wrap items-center justify-between gap-2 border-b border-slate-100 pb-4">
          <div>
            <h2 className="text-lg font-bold text-slate-900">New customer reward</h2>
            <p className="mt-0.5 text-xs text-slate-500">
              {settings.updated_at
                ? `Last updated ${formatDateTime(settings.updated_at)}`
                : "Default settings loaded"}
            </p>
          </div>
        </div>

        <RewardEditor
          label="New customer's coupon"
          description="Issued to the new customer who entered a code, after their first delivered order."
          side="referee"
          draft={form.referee}
          onChange={updateReferee}
          products={products}
          canManage={canManage}
        />

        <div className="grid grid-cols-1 gap-4 sm:grid-cols-2">
          <div>
            <label
              htmlFor="referral-expiry-days"
              className="mb-1 block text-xs font-semibold text-slate-700"
            >
              New customer&apos;s coupon validity (days)
            </label>
            <input
              id="referral-expiry-days"
              type="number"
              min="1"
              step="1"
              required
              disabled={!canManage}
              value={form.expiryDays}
              onChange={(event) =>
                setForm((current) =>
                  current ? { ...current, expiryDays: event.target.value } : current,
                )
              }
              className="w-full rounded-xl border border-slate-300 px-3 py-2 text-sm focus:border-primary-500 focus:outline-none focus:ring-1 focus:ring-primary-500 disabled:bg-slate-50 disabled:text-slate-500"
            />
            <p className="mt-1 text-xs text-slate-500">
              Expiry is counted from the moment the reward coupon is issued.
            </p>
          </div>
          <div className="rounded-xl border border-slate-200 bg-slate-50 p-3.5 text-xs text-slate-600">
            <p className="font-bold text-slate-800">Current rules</p>
            <p className="mt-1">
              New customer:{" "}
              {describeReward(
                settings.referee_reward_type,
                settings.referee_reward_value,
                settings.referee_min_order_paise,
                settings.referee_max_discount_paise,
                settings.referee_free_item_product_ids,
                settings.referee_free_item_qty,
                productName,
              )}
            </p>
            <p className="mt-1">Each customer can be referred once.</p>
          </div>
        </div>

        {saveError && (
          <div className="flex items-start gap-2 rounded-xl border border-red-200 bg-red-50 p-3 text-xs text-red-700">
            <AlertTriangle className="mt-0.5 h-4 w-4 flex-shrink-0" />
            <span>{saveError}</span>
          </div>
        )}

        {canManage && (
          <div className="flex items-center justify-end gap-2.5 border-t border-slate-100 pt-4">
            <button
              type="button"
              disabled={saving}
              onClick={() => {
                setForm(formFromSettings(settings));
                setSaveError("");
              }}
              className="inline-flex items-center gap-2 rounded-xl border border-slate-200 px-4 py-2 text-sm font-semibold text-slate-700 hover:bg-slate-50 disabled:opacity-60"
            >
              <RotateCcw className="h-4 w-4" /> Reset changes
            </button>
            <button
              type="submit"
              disabled={saving}
              className="inline-flex items-center gap-2 rounded-xl bg-primary-600 px-4 py-2 text-sm font-semibold text-white hover:bg-primary-700 disabled:opacity-60"
            >
              {saving ? <Loader2 className="h-4 w-4 animate-spin" /> : <Save className="h-4 w-4" />}
              Save settings
            </button>
          </div>
        )}
      </form>

      <ReferrerTiers products={products} productName={productName} canManage={canManage} />

      <div className="overflow-hidden rounded-2xl border border-slate-200 bg-white shadow-xs">
        <div className="border-b border-slate-100 px-5 py-4">
          <h2 className="text-base font-bold text-slate-900">Referral activity</h2>
          <p className="mt-0.5 text-xs text-slate-500">
            Most recent 300 code entries. A referral is rewarded once the referred customer&apos;s
            first order is delivered.
          </p>
        </div>
        {redemptions.length === 0 ? (
          <div className="p-10 text-center">
            <UserPlus className="mx-auto mb-3 h-10 w-10 text-slate-300" />
            <p className="text-sm font-semibold text-slate-700">No referral codes entered yet</p>
            <p className="mt-1 text-xs text-slate-500">
              Entries will appear here as soon as customers start sharing codes.
            </p>
          </div>
        ) : (
          <div className="overflow-x-auto">
            <table className="w-full text-left text-sm text-slate-600">
              <thead className="border-b border-slate-200 bg-slate-50 text-xs font-semibold uppercase tracking-wider text-slate-500">
                <tr>
                  <th className="px-5 py-3.5">Referrer</th>
                  <th className="px-4 py-3.5">Referred customer</th>
                  <th className="px-4 py-3.5">Code used</th>
                  <th className="px-4 py-3.5">Status</th>
                  <th className="px-4 py-3.5">Entered</th>
                  <th className="px-4 py-3.5">Rewarded</th>
                </tr>
              </thead>
              <tbody className="divide-y divide-slate-100">
                {redemptions.map((row) => (
                  <tr key={row.id} className="hover:bg-slate-50/60">
                    <td className="px-5 py-3.5 font-semibold text-slate-900">
                      {profileLabel(profiles[row.referrer_id])}
                    </td>
                    <td className="px-4 py-3.5 font-semibold text-slate-900">
                      {profileLabel(profiles[row.referee_id])}
                    </td>
                    <td className="px-4 py-3.5">
                      <span className="rounded-md border border-slate-200 bg-slate-100 px-2 py-1 font-mono text-xs font-bold text-slate-900">
                        {row.code}
                      </span>
                    </td>
                    <td className="px-4 py-3.5">
                      <StatusBadge status={row.status} />
                    </td>
                    <td className="px-4 py-3.5 text-xs text-slate-500">
                      {formatDateTime(row.created_at)}
                    </td>
                    <td className="px-4 py-3.5 text-xs text-slate-500">
                      {row.rewarded_at ? formatDateTime(row.rewarded_at) : "—"}
                    </td>
                  </tr>
                ))}
              </tbody>
            </table>
          </div>
        )}
      </div>
    </div>
  );
}

type ReferralTier = {
  id: string;
  referral_count: number;
  discount_type: RewardType;
  discount_value: number;
  min_order_paise: number;
  max_discount_paise: number | null;
  free_item_product_ids: string[] | null;
  free_item_qty: number;
  expiry_days: number;
  active: boolean;
};

const EMPTY_DRAFT: RewardDraft = {
  type: "percent_off",
  value: "",
  minRupees: "",
  maxRupees: "",
  freeItemProductIds: [],
  freeItemQty: "1",
};

/** Coupons the referrer earns: one per number of delivered referrals. */
function ReferrerTiers({
  products,
  productName,
  canManage,
}: {
  products: ProductLite[];
  productName: (id: string) => string;
  canManage: boolean;
}) {
  const [supabase] = useState(createClient);
  const [tiers, setTiers] = useState<ReferralTier[] | null>(null);
  const [error, setError] = useState("");
  const [count, setCount] = useState("");
  const [days, setDays] = useState("30");
  const [draft, setDraft] = useState<RewardDraft>(EMPTY_DRAFT);
  const [busy, setBusy] = useState(false);

  const load = useCallback(async () => {
    const { data, error: loadError } = await supabase
      .from("referral_tiers")
      .select("*")
      .order("referral_count");
    if (loadError) {
      setError(loadError.message);
      return;
    }
    setError("");
    setTiers(data as ReferralTier[]);
  }, [supabase]);

  useEffect(() => {
    void load();
  }, [load]);

  const edit = (tier: ReferralTier) => {
    setCount(String(tier.referral_count));
    setDays(String(tier.expiry_days));
    setDraft(
      draftFromSettings(
        tier.discount_type,
        tier.discount_value,
        tier.min_order_paise,
        tier.max_discount_paise,
        tier.free_item_product_ids,
        tier.free_item_qty,
      ),
    );
  };

  const save = async (event: React.FormEvent) => {
    event.preventDefault();
    setError("");
    try {
      const referralCount = Number(count.trim());
      const expiryDays = Number(days.trim());
      if (!Number.isInteger(referralCount) || referralCount < 1) {
        throw new Error("Number of referrals must be a whole number of at least 1.");
      }
      if (!Number.isInteger(expiryDays) || expiryDays < 1) {
        throw new Error("Coupon validity must be a whole number of days of at least 1.");
      }
      const parsed = parseRewardDraft("referrer", "Referrer", draft);
      setBusy(true);
      const { error: saveError } = await supabase.from("referral_tiers").upsert(
        {
          referral_count: referralCount,
          discount_type: parsed.referrer_reward_type,
          discount_value: parsed.referrer_reward_value,
          min_order_paise: parsed.referrer_min_order_paise,
          max_discount_paise: parsed.referrer_max_discount_paise,
          free_item_product_ids: parsed.referrer_free_item_product_ids,
          free_item_qty: parsed.referrer_free_item_qty,
          expiry_days: expiryDays,
          active: true,
        },
        { onConflict: "referral_count" },
      );
      if (saveError) throw new Error(saveError.message);
      toast.success(`Coupon for ${referralCount} referral(s) saved`);
      setCount("");
      setDraft(EMPTY_DRAFT);
      await load();
    } catch (err: unknown) {
      setError(err instanceof Error ? err.message : "Could not save the coupon");
    } finally {
      setBusy(false);
    }
  };

  const remove = async (tier: ReferralTier) => {
    if (
      !window.confirm(
        `Delete the coupon for ${tier.referral_count} referral(s)? Coupons already given stay valid.`,
      )
    )
      return;
    setBusy(true);
    const { error: removeError } = await supabase.from("referral_tiers").delete().eq("id", tier.id);
    setBusy(false);
    if (removeError) setError(removeError.message);
    else await load();
  };

  return (
    <div className="space-y-4 rounded-2xl border border-slate-200 bg-white p-6 shadow-xs">
      <div>
        <h2 className="text-lg font-bold text-slate-900">Referrer coupons</h2>
        <p className="mt-0.5 text-xs text-slate-500">
          The coupon is issued when a customer reaches exactly that number of delivered referrals.
          Numbers without a coupon give nothing.
        </p>
      </div>

      {error && (
        <p
          role="alert"
          className="rounded-xl border border-red-200 bg-red-50 p-3 text-xs text-red-700"
        >
          {error}
        </p>
      )}

      {tiers === null ? (
        <p className="text-sm text-slate-500">{error ? "Not loaded." : "Loading..."}</p>
      ) : tiers.length === 0 ? (
        <p className="text-sm text-slate-500">
          No referrer coupons yet, so customers who share earn nothing.
        </p>
      ) : (
        <ul className="divide-y divide-slate-100">
          {tiers.map((tier) => (
            <li key={tier.id} className="flex flex-wrap items-center justify-between gap-2 py-3">
              <p className="text-sm text-slate-700">
                <span className="font-bold text-slate-900">
                  {tier.referral_count} referral(s):{" "}
                </span>
                {describeReward(
                  tier.discount_type,
                  tier.discount_value,
                  tier.min_order_paise,
                  tier.max_discount_paise,
                  tier.free_item_product_ids,
                  tier.free_item_qty,
                  productName,
                )}{" "}
                · valid {tier.expiry_days} days
              </p>
              {canManage && (
                <div className="flex gap-3 text-xs font-semibold">
                  <button type="button" onClick={() => edit(tier)} className="text-primary-700">
                    Edit
                  </button>
                  <button
                    type="button"
                    disabled={busy}
                    onClick={() => void remove(tier)}
                    className="text-red-600 disabled:opacity-60"
                  >
                    Delete
                  </button>
                </div>
              )}
            </li>
          ))}
        </ul>
      )}

      {canManage && (
        <form onSubmit={save} className="space-y-4 border-t border-slate-100 pt-4">
          <div className="grid grid-cols-1 gap-4 sm:grid-cols-2">
            <label className="block text-xs font-semibold text-slate-700">
              Number of referrals
              <input
                type="number"
                min="1"
                step="1"
                required
                value={count}
                onChange={(event) => setCount(event.target.value)}
                className="mt-1 w-full rounded-xl border border-slate-300 px-3 py-2 text-sm"
              />
            </label>
            <label className="block text-xs font-semibold text-slate-700">
              Coupon validity (days)
              <input
                type="number"
                min="1"
                step="1"
                required
                value={days}
                onChange={(event) => setDays(event.target.value)}
                className="mt-1 w-full rounded-xl border border-slate-300 px-3 py-2 text-sm"
              />
            </label>
          </div>
          <RewardEditor
            label="Referrer's coupon"
            description="Saving a number that already has a coupon replaces it."
            side="referrer"
            draft={draft}
            onChange={(patch) => setDraft((current) => ({ ...current, ...patch }))}
            products={products}
            canManage={canManage}
          />
          <button
            type="submit"
            disabled={busy}
            className="inline-flex items-center gap-2 rounded-xl bg-primary-600 px-4 py-2 text-sm font-semibold text-white hover:bg-primary-700 disabled:opacity-60"
          >
            {busy ? <Loader2 className="h-4 w-4 animate-spin" /> : <Save className="h-4 w-4" />}
            Save referrer coupon
          </button>
        </form>
      )}
    </div>
  );
}

function StatusBadge({ status }: { status: Redemption["status"] }) {
  if (status === "rewarded") {
    return (
      <span className="inline-flex items-center gap-1 rounded-full border border-primary-200 bg-primary-50 px-2.5 py-0.5 text-xs font-semibold text-primary-700">
        <CheckCircle className="h-3 w-3" /> Rewarded
      </span>
    );
  }
  if (status === "pending") {
    return (
      <span className="inline-flex items-center gap-1 rounded-full border border-amber-200 bg-amber-50 px-2.5 py-0.5 text-xs font-semibold text-amber-700">
        <Clock className="h-3 w-3" /> Pending delivery
      </span>
    );
  }
  return (
    <span className="inline-flex items-center gap-1 rounded-full border border-slate-200 bg-slate-100 px-2.5 py-0.5 text-xs font-semibold text-slate-600">
      <XCircle className="h-3 w-3" /> Cancelled
    </span>
  );
}

function RewardEditor({
  label,
  description,
  side,
  draft,
  onChange,
  products,
  canManage,
}: {
  label: string;
  description: string;
  side: "referrer" | "referee";
  draft: RewardDraft;
  onChange: (patch: Partial<RewardDraft>) => void;
  products: ProductLite[];
  canManage: boolean;
}) {
  const [productSearch, setProductSearch] = useState("");
  const idPrefix = `referral-${side}`;

  const selectableProducts = useMemo(
    () =>
      products.filter((product) => product.active || draft.freeItemProductIds.includes(product.id)),
    [products, draft.freeItemProductIds],
  );
  const filteredProducts = useMemo(() => {
    const term = productSearch.trim().toLowerCase();
    if (!term) return selectableProducts;
    return selectableProducts.filter(
      (product) =>
        product.name.toLowerCase().includes(term) || product.sku.toLowerCase().includes(term),
    );
  }, [productSearch, selectableProducts]);

  const toggleProduct = (productId: string) => {
    onChange({
      freeItemProductIds: draft.freeItemProductIds.includes(productId)
        ? draft.freeItemProductIds.filter((id) => id !== productId)
        : [...draft.freeItemProductIds, productId],
    });
  };

  const isPercent = draft.type === "percent_off";
  const isRupees = draft.type === "rupees_off";
  const isFreeItem = draft.type === "free_item";

  return (
    <fieldset className="space-y-3 rounded-2xl border border-slate-200 bg-slate-50/60 p-4">
      <legend className="sr-only">{label}</legend>
      <div>
        <h3 className="text-sm font-bold text-slate-900">{label}</h3>
        <p className="mt-0.5 text-xs text-slate-500">{description}</p>
      </div>

      <div>
        <label
          htmlFor={`${idPrefix}-type`}
          className="mb-1 block text-xs font-semibold text-slate-700"
        >
          Reward type
        </label>
        <select
          id={`${idPrefix}-type`}
          value={draft.type}
          disabled={!canManage}
          onChange={(event) => {
            const nextType = event.target.value as RewardType;
            onChange({
              type: nextType,
              value: "",
              maxRupees:
                nextType === "percent_off" || nextType === "rupees_off" ? draft.maxRupees : "",
            });
          }}
          className="w-full rounded-xl border border-slate-300 bg-white px-3 py-2 text-sm focus:border-primary-500 focus:outline-none focus:ring-1 focus:ring-primary-500 disabled:bg-slate-100 disabled:text-slate-500"
        >
          {REWARD_TYPE_OPTIONS.map((option) => (
            <option key={option.value} value={option.value}>
              {option.label}
            </option>
          ))}
        </select>
      </div>

      {(isPercent || isRupees) && (
        <div>
          <label
            htmlFor={`${idPrefix}-value`}
            className="mb-1 block text-xs font-semibold text-slate-700"
          >
            {isPercent ? "Discount percentage (%)" : "Discount amount (₹)"}
          </label>
          <input
            id={`${idPrefix}-value`}
            type="number"
            min={isPercent ? "1" : "0.5"}
            max={isPercent ? "100" : undefined}
            step="any"
            disabled={!canManage}
            value={draft.value}
            onChange={(event) => onChange({ value: event.target.value })}
            placeholder={isPercent ? "e.g. 10" : "e.g. 50"}
            className="w-full rounded-xl border border-slate-300 bg-white px-3 py-2 text-sm focus:border-primary-500 focus:outline-none focus:ring-1 focus:ring-primary-500 disabled:bg-slate-100 disabled:text-slate-500"
          />
        </div>
      )}

      {isFreeItem && (
        <div className="space-y-2 rounded-xl border border-rose-200 bg-rose-50/50 p-3">
          <div className="flex items-center gap-1.5 text-xs font-bold text-rose-900">
            <Gift className="h-3.5 w-3.5" /> Gift options ({draft.freeItemProductIds.length}{" "}
            selected)
          </div>
          <div>
            <label
              htmlFor={`${idPrefix}-free-qty`}
              className="mb-1 block text-xs font-semibold text-rose-900"
            >
              Free quantity per gift
            </label>
            <input
              id={`${idPrefix}-free-qty`}
              type="number"
              min="1"
              step="1"
              disabled={!canManage}
              value={draft.freeItemQty}
              onChange={(event) => onChange({ freeItemQty: event.target.value })}
              className="w-full rounded-lg border border-rose-200 bg-white px-3 py-1.5 text-sm focus:border-rose-500 focus:outline-none focus:ring-1 focus:ring-rose-500 disabled:bg-slate-100 disabled:text-slate-500"
            />
            <p className="mt-1 text-[11px] text-rose-700/80">
              Packs for packed items, grams for loose/weighted items.
            </p>
          </div>
          <input
            type="text"
            aria-label={`Search gift products for ${label}`}
            placeholder="Search products by name or SKU..."
            value={productSearch}
            onChange={(event) => setProductSearch(event.target.value)}
            className="w-full rounded-lg border border-rose-200 bg-white px-3 py-1.5 text-xs focus:border-rose-500 focus:outline-none focus:ring-1 focus:ring-rose-500"
          />
          <div className="max-h-40 divide-y divide-rose-100 overflow-y-auto rounded-lg border border-rose-200 bg-white">
            {filteredProducts.length === 0 ? (
              <p className="p-3 text-center text-xs text-slate-400">No products found.</p>
            ) : (
              filteredProducts.map((product) => {
                const selected = draft.freeItemProductIds.includes(product.id);
                return (
                  <label
                    key={product.id}
                    className={cn(
                      "flex items-center gap-2 px-3 py-2 text-xs",
                      selected
                        ? "bg-rose-50/70 font-semibold text-rose-950"
                        : "text-slate-700 hover:bg-slate-50",
                      canManage ? "cursor-pointer" : "cursor-default",
                    )}
                  >
                    <input
                      type="checkbox"
                      checked={selected}
                      disabled={!canManage || (!product.active && !selected)}
                      onChange={() => toggleProduct(product.id)}
                      className="rounded border-rose-300 text-rose-600 focus:ring-rose-500"
                    />
                    <span className="truncate">{product.name}</span>
                    {!product.active && (
                      <span className="ml-auto shrink-0 text-[10px] font-semibold text-slate-400">
                        Inactive
                      </span>
                    )}
                  </label>
                );
              })
            )}
          </div>
        </div>
      )}

      <div className="grid grid-cols-2 gap-3">
        <div>
          <label
            htmlFor={`${idPrefix}-min`}
            className="mb-1 block text-xs font-semibold text-slate-700"
          >
            Min basket value (₹)
          </label>
          <input
            id={`${idPrefix}-min`}
            type="number"
            min="0"
            step="any"
            disabled={!canManage}
            value={draft.minRupees}
            onChange={(event) => onChange({ minRupees: event.target.value })}
            placeholder="0"
            className="w-full rounded-xl border border-slate-300 bg-white px-3 py-2 text-sm focus:border-primary-500 focus:outline-none focus:ring-1 focus:ring-primary-500 disabled:bg-slate-100 disabled:text-slate-500"
          />
        </div>
        {(isPercent || isRupees) && (
          <div>
            <label
              htmlFor={`${idPrefix}-max`}
              className="mb-1 block text-xs font-semibold text-slate-700"
            >
              Max discount cap (₹)
            </label>
            <input
              id={`${idPrefix}-max`}
              type="number"
              min="0"
              step="any"
              disabled={!canManage}
              value={draft.maxRupees}
              onChange={(event) => onChange({ maxRupees: event.target.value })}
              placeholder="No cap"
              className="w-full rounded-xl border border-slate-300 bg-white px-3 py-2 text-sm focus:border-primary-500 focus:outline-none focus:ring-1 focus:ring-primary-500 disabled:bg-slate-100 disabled:text-slate-500"
            />
          </div>
        )}
      </div>
    </fieldset>
  );
}
