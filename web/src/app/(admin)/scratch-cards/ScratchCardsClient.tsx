"use client";

import { useCallback, useEffect, useMemo, useState } from "react";
import { createClient } from "@/lib/supabase";
import { formatDateTime } from "@/lib/format";
import { formatRupees, parseRupees } from "@/lib/money";
import { cn } from "@/lib/utils";
import {
  Gift,
  Lock,
  Loader2,
  RefreshCw,
  Save,
  Plus,
  Pencil,
  Trash2,
  CheckCircle,
  XCircle,
  AlertTriangle,
  Sparkles,
  Clock,
  X,
  Search,
  Ticket,
} from "lucide-react";
import { Toaster, toast } from "sonner";

type RewardType = "percent_off" | "rupees_off" | "free_delivery" | "free_item";

type ScratchSettings = {
  id: boolean;
  enabled: boolean;
  orders_per_card: number;
  reward_expiry_days: number;
  updated_by: string | null;
  updated_at: string | null;
};

type ScratchReward = {
  id: string;
  title: string;
  discount_type: RewardType;
  discount_value: number;
  min_order_paise: number;
  max_discount_paise: number | null;
  free_item_product_ids: string[] | null;
  free_item_qty: number;
  weight: number;
  expiry_days: number | null;
  active: boolean;
  created_at: string;
  updated_at: string;
};

type ScratchCard = {
  id: string;
  user_id: string;
  order_id: string;
  earned_at: string;
  status: "available" | "revealed";
  reward_id: string | null;
  coupon_id: string | null;
  revealed_at: string | null;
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

type OrderLite = {
  id: string;
  public_order_number: string;
};

type CouponLite = {
  id: string;
  code: string;
  expires_at: string | null;
  times_used: number;
  usage_limit: number | null;
};

type SettingsForm = {
  enabled: boolean;
  ordersPerCard: string;
  expiryDays: string;
};

type RewardForm = {
  title: string;
  type: RewardType;
  value: string;
  minRupees: string;
  maxRupees: string;
  freeItemProductIds: string[];
  freeItemQty: string;
  weight: string;
  expiryDays: string;
  active: boolean;
};

const REWARD_TYPE_OPTIONS: { value: RewardType; label: string }[] = [
  { value: "percent_off", label: "Percent off" },
  { value: "rupees_off", label: "Rupees off" },
  { value: "free_delivery", label: "Free delivery" },
  { value: "free_item", label: "Free item" },
];

function paiseToInput(paise: number | null): string {
  if (paise === null || paise === undefined) return "";
  return String(paise / 100);
}

function emptyRewardForm(): RewardForm {
  return {
    title: "",
    type: "percent_off",
    value: "",
    minRupees: "",
    maxRupees: "",
    freeItemProductIds: [],
    freeItemQty: "1",
    weight: "1",
    expiryDays: "",
    active: true,
  };
}

function rewardToForm(reward: ScratchReward): RewardForm {
  return {
    title: reward.title,
    type: reward.discount_type,
    value:
      reward.discount_type === "percent_off"
        ? String(reward.discount_value || "")
        : reward.discount_type === "rupees_off"
          ? paiseToInput(reward.discount_value)
          : "",
    minRupees: paiseToInput(reward.min_order_paise),
    maxRupees: paiseToInput(reward.max_discount_paise),
    freeItemProductIds: reward.free_item_product_ids ?? [],
    freeItemQty: String(reward.free_item_qty || 1),
    weight: String(reward.weight || 1),
    expiryDays: reward.expiry_days ? String(reward.expiry_days) : "",
    active: reward.active,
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

function profileLabel(profile: ProfileLite | undefined): string {
  if (!profile) return "Unknown customer";
  return (
    profile.display_name?.trim() ||
    profile.phone ||
    profile.login_id ||
    `Customer ${profile.id.slice(0, 8)}`
  );
}

export default function ScratchCardsClient({ canManage }: { canManage: boolean }) {
  const supabase = createClient();
  const [loading, setLoading] = useState(true);
  const [loadError, setLoadError] = useState("");
  const [settings, setSettings] = useState<ScratchSettings | null>(null);
  const [settingsForm, setSettingsForm] = useState<SettingsForm | null>(null);
  const [rewards, setRewards] = useState<ScratchReward[]>([]);
  const [cards, setCards] = useState<ScratchCard[]>([]);
  const [profiles, setProfiles] = useState<Record<string, ProfileLite>>({});
  const [orders, setOrders] = useState<Record<string, OrderLite>>({});
  const [coupons, setCoupons] = useState<Record<string, CouponLite>>({});
  const [products, setProducts] = useState<ProductLite[]>([]);

  const [savingSettings, setSavingSettings] = useState(false);
  const [settingsError, setSettingsError] = useState("");

  const [rewardModalOpen, setRewardModalOpen] = useState(false);
  const [editingRewardId, setEditingRewardId] = useState<string | null>(null);
  const [rewardForm, setRewardForm] = useState<RewardForm>(emptyRewardForm());
  const [rewardError, setRewardError] = useState("");
  const [savingReward, setSavingReward] = useState(false);
  const [busyRewardId, setBusyRewardId] = useState<string | null>(null);
  const [giftSearch, setGiftSearch] = useState("");

  const loadData = useCallback(async () => {
    setLoading(true);
    setLoadError("");
    try {
      const [settingsRes, rewardsRes, cardsRes, productsRes] = await Promise.all([
        supabase.from("scratch_card_settings").select("*").eq("id", true).single(),
        supabase
          .from("scratch_card_rewards")
          .select(
            "id, title, discount_type, discount_value, min_order_paise, max_discount_paise, free_item_product_ids, free_item_qty, weight, expiry_days, active, created_at, updated_at",
          )
          .order("created_at", { ascending: false }),
        supabase
          .from("scratch_cards")
          .select("id, user_id, order_id, earned_at, status, reward_id, coupon_id, revealed_at")
          .order("earned_at", { ascending: false })
          .limit(300),
        supabase.from("products").select("id, name, sku, active").order("name"),
      ]);

      if (settingsRes.error) throw settingsRes.error;
      if (rewardsRes.error) throw rewardsRes.error;
      if (cardsRes.error) throw cardsRes.error;
      if (productsRes.error) throw productsRes.error;

      const loadedSettings = settingsRes.data as ScratchSettings;
      const cardRows = (cardsRes.data as ScratchCard[] | null) ?? [];

      const userIds = Array.from(new Set(cardRows.map((card) => card.user_id)));
      const orderIds = Array.from(new Set(cardRows.map((card) => card.order_id)));
      const couponIds = Array.from(
        new Set(cardRows.map((card) => card.coupon_id).filter((id): id is string => Boolean(id))),
      );

      const [profileRes, orderRes] = await Promise.all([
        userIds.length > 0
          ? supabase.from("profiles").select("id, display_name, phone, login_id").in("id", userIds)
          : Promise.resolve({ data: [], error: null }),
        orderIds.length > 0
          ? supabase.from("orders").select("id, public_order_number").in("id", orderIds)
          : Promise.resolve({ data: [], error: null }),
      ]);

      const nextProfiles: Record<string, ProfileLite> = {};
      ((profileRes.data as ProfileLite[] | null) ?? []).forEach((profile) => {
        nextProfiles[profile.id] = profile;
      });
      const nextOrders: Record<string, OrderLite> = {};
      ((orderRes.data as OrderLite[] | null) ?? []).forEach((order) => {
        nextOrders[order.id] = order;
      });

      let nextCoupons: Record<string, CouponLite> = {};
      if (canManage && couponIds.length > 0) {
        const { data: couponRows } = await supabase
          .from("coupons")
          .select("id, code, expires_at, times_used, usage_limit")
          .in("id", couponIds);
        nextCoupons = {};
        ((couponRows as CouponLite[] | null) ?? []).forEach((coupon) => {
          nextCoupons[coupon.id] = coupon;
        });
      }

      setSettings(loadedSettings);
      setSettingsForm({
        enabled: loadedSettings.enabled,
        ordersPerCard: String(loadedSettings.orders_per_card ?? 5),
        expiryDays: String(loadedSettings.reward_expiry_days ?? 30),
      });
      setRewards((rewardsRes.data as ScratchReward[] | null) ?? []);
      setCards(cardRows);
      setProfiles(nextProfiles);
      setOrders(nextOrders);
      setCoupons(nextCoupons);
      setProducts((productsRes.data as ProductLite[] | null) ?? []);
    } catch (err: unknown) {
      const message = err instanceof Error ? err.message : "Failed to load scratch card settings";
      setLoadError(message);
      toast.error(message);
    } finally {
      setLoading(false);
    }
  }, [canManage, supabase]);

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

  const rewardMap = useMemo(() => {
    const map = new Map<string, ScratchReward>();
    rewards.forEach((reward) => map.set(reward.id, reward));
    return map;
  }, [rewards]);

  const availableCount = cards.filter((card) => card.status === "available").length;
  const revealedCount = cards.filter((card) => card.status === "revealed").length;
  const activeRewardCount = rewards.filter((reward) => reward.active).length;

  const handleSaveSettings = async (event: React.FormEvent) => {
    event.preventDefault();
    if (!settingsForm || !canManage) return;
    setSettingsError("");
    try {
      const ordersPerCard = Number(settingsForm.ordersPerCard.trim());
      if (!Number.isInteger(ordersPerCard) || ordersPerCard < 1) {
        throw new Error("Orders per card must be a whole number of at least 1.");
      }
      const expiryDays = Number(settingsForm.expiryDays.trim());
      if (!Number.isInteger(expiryDays) || expiryDays < 1) {
        throw new Error("Reward coupon validity must be a whole number of days of at least 1.");
      }

      setSavingSettings(true);
      const { data: userData } = await supabase.auth.getUser();
      const { data, error } = await supabase
        .from("scratch_card_settings")
        .update({
          enabled: settingsForm.enabled,
          orders_per_card: ordersPerCard,
          reward_expiry_days: expiryDays,
          updated_by: userData.user?.id ?? null,
        })
        .eq("id", true)
        .select()
        .single();
      if (error) throw error;

      const updated = data as ScratchSettings;
      setSettings(updated);
      setSettingsForm({
        enabled: updated.enabled,
        ordersPerCard: String(updated.orders_per_card),
        expiryDays: String(updated.reward_expiry_days),
      });
      toast.success("Scratch card settings saved");
    } catch (err: unknown) {
      const message = err instanceof Error ? err.message : "Could not save scratch card settings";
      setSettingsError(message);
      toast.error(message);
    } finally {
      setSavingSettings(false);
    }
  };

  const openNewReward = () => {
    setEditingRewardId(null);
    setRewardForm(emptyRewardForm());
    setRewardError("");
    setGiftSearch("");
    setRewardModalOpen(true);
  };

  const openEditReward = (reward: ScratchReward) => {
    setEditingRewardId(reward.id);
    setRewardForm(rewardToForm(reward));
    setRewardError("");
    setGiftSearch("");
    setRewardModalOpen(true);
  };

  const buildRewardPayload = () => {
    const title = rewardForm.title.trim();
    if (!title || title.length > 80) {
      throw new Error("Reward title must be between 1 and 80 characters.");
    }

    const type = rewardForm.type;
    let value = 0;
    if (type === "percent_off") {
      const parsed = Number(rewardForm.value.trim());
      if (!Number.isInteger(parsed) || parsed <= 0 || parsed > 100) {
        throw new Error("Percentage reward must be a whole number between 1 and 100.");
      }
      value = parsed;
    } else if (type === "rupees_off") {
      const parsed = parseRupees(rewardForm.value);
      if (parsed === null || parsed <= 0) {
        throw new Error("Rupee reward must be a valid amount above zero.");
      }
      value = parsed;
    }

    if (type === "free_item" && rewardForm.freeItemProductIds.length === 0) {
      throw new Error("Select at least one free item product for this reward.");
    }

    let minOrderPaise = 0;
    if (rewardForm.minRupees.trim()) {
      const parsed = parseRupees(rewardForm.minRupees);
      if (parsed === null) throw new Error("Min basket value is not a valid rupee amount.");
      minOrderPaise = parsed;
    }

    let maxDiscountPaise: number | null = null;
    if (type === "percent_off" || type === "rupees_off") {
      if (rewardForm.maxRupees.trim()) {
        const parsed = parseRupees(rewardForm.maxRupees);
        if (parsed === null || parsed <= 0) {
          throw new Error("Max discount cap must be a valid rupee amount above zero.");
        }
        maxDiscountPaise = parsed;
      }
    }

    let freeItemQty = 1;
    if (type === "free_item") {
      const parsed = Number(rewardForm.freeItemQty.trim() || "1");
      if (!Number.isInteger(parsed) || parsed < 1) {
        throw new Error("Free item quantity must be a whole number of at least 1.");
      }
      freeItemQty = parsed;
    }

    const weight = Number(rewardForm.weight.trim() || "1");
    if (!Number.isInteger(weight) || weight < 1) {
      throw new Error("Weight must be a whole number of at least 1.");
    }

    const expiryText = rewardForm.expiryDays.trim();
    const expiryDays = expiryText ? Number(expiryText) : null;
    if (expiryDays !== null && (!Number.isInteger(expiryDays) || expiryDays < 1)) {
      throw new Error("Coupon validity must be a whole number of days of at least 1.");
    }

    return {
      title,
      discount_type: type,
      discount_value: value,
      min_order_paise: minOrderPaise,
      max_discount_paise: maxDiscountPaise,
      free_item_product_ids: type === "free_item" ? rewardForm.freeItemProductIds : [],
      free_item_qty: freeItemQty,
      weight,
      expiry_days: expiryDays,
      active: rewardForm.active,
    };
  };

  const handleSaveReward = async (event: React.FormEvent) => {
    event.preventDefault();
    if (!canManage) return;
    setRewardError("");
    try {
      const payload = buildRewardPayload();
      setSavingReward(true);
      if (editingRewardId) {
        const { data, error } = await supabase
          .from("scratch_card_rewards")
          .update(payload)
          .eq("id", editingRewardId)
          .select()
          .single();
        if (error) throw error;
        const updated = data as ScratchReward;
        setRewards((current) =>
          current.map((reward) => (reward.id === updated.id ? updated : reward)),
        );
        toast.success("Scratch card reward updated");
      } else {
        const { data, error } = await supabase
          .from("scratch_card_rewards")
          .insert(payload)
          .select()
          .single();
        if (error) throw error;
        const created = data as ScratchReward;
        setRewards((current) => [created, ...current]);
        toast.success("Scratch card reward added");
      }
      setRewardModalOpen(false);
      setEditingRewardId(null);
      setRewardForm(emptyRewardForm());
    } catch (err: unknown) {
      const message = err instanceof Error ? err.message : "Could not save the reward";
      setRewardError(message);
      toast.error(message);
    } finally {
      setSavingReward(false);
    }
  };

  const handleToggleReward = async (reward: ScratchReward) => {
    if (!canManage) return;
    setBusyRewardId(reward.id);
    try {
      const { data, error } = await supabase
        .from("scratch_card_rewards")
        .update({ active: !reward.active })
        .eq("id", reward.id)
        .select()
        .single();
      if (error) throw error;
      const updated = data as ScratchReward;
      setRewards((current) => current.map((item) => (item.id === updated.id ? updated : item)));
      toast.success(`Reward ${updated.active ? "enabled" : "disabled"}`);
    } catch (err: unknown) {
      toast.error(err instanceof Error ? err.message : "Could not update the reward");
    } finally {
      setBusyRewardId(null);
    }
  };

  const handleDeleteReward = async (reward: ScratchReward) => {
    if (!canManage) return;
    if (
      !window.confirm(
        `Delete reward "${reward.title}"? Issued scratch cards keep their coupon, but this reward will no longer be picked.`,
      )
    ) {
      return;
    }
    setBusyRewardId(reward.id);
    try {
      const { error } = await supabase.from("scratch_card_rewards").delete().eq("id", reward.id);
      if (error) throw error;
      setRewards((current) => current.filter((item) => item.id !== reward.id));
      toast.success("Scratch card reward deleted");
    } catch (err: unknown) {
      toast.error(err instanceof Error ? err.message : "Could not delete the reward");
    } finally {
      setBusyRewardId(null);
    }
  };

  const toggleGiftProduct = (productId: string) => {
    setRewardForm((current) => ({
      ...current,
      freeItemProductIds: current.freeItemProductIds.includes(productId)
        ? current.freeItemProductIds.filter((id) => id !== productId)
        : [...current.freeItemProductIds, productId],
    }));
  };

  const giftProducts = useMemo(() => {
    const term = giftSearch.trim().toLowerCase();
    return products
      .filter((product) => product.active || rewardForm.freeItemProductIds.includes(product.id))
      .filter(
        (product) =>
          !term ||
          product.name.toLowerCase().includes(term) ||
          product.sku.toLowerCase().includes(term),
      );
  }, [products, giftSearch, rewardForm.freeItemProductIds]);

  if (loading) {
    return (
      <div className="flex flex-col items-center justify-center p-12 text-slate-400">
        <Loader2 className="mb-3 h-8 w-8 animate-spin text-primary-600" />
        <p className="text-sm">Loading scratch cards...</p>
      </div>
    );
  }

  if (loadError || !settings || !settingsForm) {
    return (
      <div className="rounded-2xl border border-red-200 bg-red-50 p-8 text-center">
        <AlertTriangle className="mx-auto mb-3 h-10 w-10 text-red-500" />
        <h1 className="text-lg font-bold text-red-900">Could not load scratch cards</h1>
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
      <Toaster position="top-right" richColors />

      <div className="flex flex-col gap-4 sm:flex-row sm:items-center sm:justify-between">
        <div>
          <h1 className="flex items-center gap-2 text-2xl font-bold tracking-tight text-slate-900">
            <Gift className="h-6 w-6 text-primary-600" /> Scratch Cards
          </h1>
          <p className="mt-1 text-sm text-slate-500">
            Customers earn a scratch card every N delivered orders and reveal one reward from the
            active pool as a personal single-use coupon.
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
            <p className="font-bold text-slate-900">Read-only scratch card view</p>
            <p className="text-xs text-slate-600">
              Staff accounts can view settings, the reward pool and issued cards. Only a manager can
              change settings or manage rewards.
            </p>
          </div>
        </div>
      )}

      <div className="grid grid-cols-1 gap-4 sm:grid-cols-2 lg:grid-cols-4">
        <StatCard
          label="Cards earned"
          value={cards.length}
          hint="Latest 300 shown below"
          icon={<Ticket className="h-4 w-4" />}
        />
        <StatCard
          label="Ready to scratch"
          value={availableCount}
          hint="Waiting for the customer"
          icon={<Gift className="h-4 w-4" />}
          tone="amber"
        />
        <StatCard
          label="Rewards revealed"
          value={revealedCount}
          hint="Coupons issued"
          icon={<Sparkles className="h-4 w-4" />}
          tone="emerald"
        />
        <StatCard
          label="Active rewards"
          value={activeRewardCount}
          hint={`${rewards.length} in the pool`}
          icon={<CheckCircle className="h-4 w-4" />}
        />
      </div>

      <form
        onSubmit={handleSaveSettings}
        className="space-y-4 rounded-2xl border border-slate-200 bg-white p-6 shadow-xs"
      >
        <div className="flex flex-wrap items-center justify-between gap-2 border-b border-slate-100 pb-4">
          <div>
            <h2 className="text-lg font-bold text-slate-900">Programme settings</h2>
            <p className="mt-0.5 text-xs text-slate-500">
              {settings.updated_at
                ? `Last updated ${formatDateTime(settings.updated_at)}`
                : "Default settings loaded"}
            </p>
          </div>
          <label className="inline-flex cursor-pointer items-center gap-2 rounded-xl border border-slate-200 bg-slate-50 px-3 py-2 text-sm font-semibold text-slate-700">
            <input
              type="checkbox"
              checked={settingsForm.enabled}
              disabled={!canManage}
              onChange={(event) =>
                setSettingsForm((current) =>
                  current ? { ...current, enabled: event.target.checked } : current,
                )
              }
              className="rounded border-slate-300 text-primary-600 focus:ring-primary-500"
            />
            Scratch cards enabled
          </label>
        </div>

        <div className="grid grid-cols-1 gap-4 sm:grid-cols-2">
          <div>
            <label
              htmlFor="scratch-orders-per-card"
              className="mb-1 block text-xs font-semibold text-slate-700"
            >
              Delivered orders per card
            </label>
            <input
              id="scratch-orders-per-card"
              type="number"
              min="1"
              step="1"
              required
              disabled={!canManage}
              value={settingsForm.ordersPerCard}
              onChange={(event) =>
                setSettingsForm((current) =>
                  current ? { ...current, ordersPerCard: event.target.value } : current,
                )
              }
              className="w-full rounded-xl border border-slate-300 px-3 py-2 text-sm focus:border-primary-500 focus:outline-none focus:ring-1 focus:ring-primary-500 disabled:bg-slate-50 disabled:text-slate-500"
            />
            <p className="mt-1 text-xs text-slate-500">
              A customer earns one card each time their delivered-order count reaches a multiple of
              this number.
            </p>
          </div>
          <div>
            <label
              htmlFor="scratch-expiry-days"
              className="mb-1 block text-xs font-semibold text-slate-700"
            >
              Default coupon validity (days)
            </label>
            <input
              id="scratch-expiry-days"
              type="number"
              min="1"
              step="1"
              required
              disabled={!canManage}
              value={settingsForm.expiryDays}
              onChange={(event) =>
                setSettingsForm((current) =>
                  current ? { ...current, expiryDays: event.target.value } : current,
                )
              }
              className="w-full rounded-xl border border-slate-300 px-3 py-2 text-sm focus:border-primary-500 focus:outline-none focus:ring-1 focus:ring-primary-500 disabled:bg-slate-50 disabled:text-slate-500"
            />
            <p className="mt-1 text-xs text-slate-500">
              Used by rewards without their own validity. Counted from the moment the card is
              revealed.
            </p>
          </div>
        </div>

        {settingsError && (
          <div className="flex items-start gap-2 rounded-xl border border-red-200 bg-red-50 p-3 text-xs text-red-700">
            <AlertTriangle className="mt-0.5 h-4 w-4 flex-shrink-0" />
            <span>{settingsError}</span>
          </div>
        )}

        {canManage && (
          <div className="flex items-center justify-end gap-2.5 border-t border-slate-100 pt-4">
            <button
              type="submit"
              disabled={savingSettings}
              className="inline-flex items-center gap-2 rounded-xl bg-primary-600 px-4 py-2 text-sm font-semibold text-white hover:bg-primary-700 disabled:opacity-60"
            >
              {savingSettings ? (
                <Loader2 className="h-4 w-4 animate-spin" />
              ) : (
                <Save className="h-4 w-4" />
              )}
              Save settings
            </button>
          </div>
        )}
      </form>

      <div className="overflow-hidden rounded-2xl border border-slate-200 bg-white shadow-xs">
        <div className="flex flex-wrap items-center justify-between gap-3 border-b border-slate-100 px-5 py-4">
          <div>
            <h2 className="text-base font-bold text-slate-900">Reward pool</h2>
            <p className="mt-0.5 text-xs text-slate-500">
              When a card is revealed, one active reward is picked at random, weighted by its weight
              value.
            </p>
          </div>
          {canManage && (
            <button
              type="button"
              onClick={openNewReward}
              className="inline-flex items-center gap-2 rounded-xl bg-primary-600 px-4 py-2 text-sm font-semibold text-white hover:bg-primary-700"
            >
              <Plus className="h-4 w-4" /> Add reward
            </button>
          )}
        </div>

        {rewards.length === 0 ? (
          <div className="p-10 text-center">
            <Gift className="mx-auto mb-3 h-10 w-10 text-slate-300" />
            <p className="text-sm font-semibold text-slate-700">No rewards in the pool</p>
            <p className="mt-1 text-xs text-slate-500">
              Add at least one active reward so customers can reveal a scratch card.
            </p>
            {canManage && (
              <button
                type="button"
                onClick={openNewReward}
                className="mt-4 inline-flex items-center gap-2 rounded-xl bg-primary-600 px-4 py-2 text-sm font-semibold text-white hover:bg-primary-700"
              >
                <Plus className="h-4 w-4" /> Add first reward
              </button>
            )}
          </div>
        ) : (
          <div className="overflow-x-auto">
            <table className="w-full text-left text-sm text-slate-600">
              <thead className="border-b border-slate-200 bg-slate-50 text-xs font-semibold uppercase tracking-wider text-slate-500">
                <tr>
                  <th className="px-5 py-3.5">Reward</th>
                  <th className="px-4 py-3.5">Rules</th>
                  <th className="px-4 py-3.5">Weight</th>
                  <th className="px-4 py-3.5">Status</th>
                  {canManage && <th className="px-4 py-3.5 text-right">Actions</th>}
                </tr>
              </thead>
              <tbody className="divide-y divide-slate-100">
                {rewards.map((reward) => (
                  <tr key={reward.id} className="hover:bg-slate-50/60">
                    <td className="px-5 py-4">
                      <p className="font-bold text-slate-900">{reward.title}</p>
                      <p className="mt-0.5 text-xs text-slate-500">
                        {describeReward(
                          reward.discount_type,
                          reward.discount_value,
                          reward.min_order_paise,
                          reward.max_discount_paise,
                          reward.free_item_product_ids,
                          reward.free_item_qty,
                          productName,
                        )}
                      </p>
                    </td>
                    <td className="px-4 py-4 text-xs text-slate-500">
                      {reward.min_order_paise > 0
                        ? `Min basket ${formatRupees(reward.min_order_paise)}`
                        : "No basket condition"}
                      {reward.max_discount_paise
                        ? ` · Cap ${formatRupees(reward.max_discount_paise)}`
                        : ""}
                      {reward.expiry_days ? ` · Valid ${reward.expiry_days} days` : ""}
                    </td>
                    <td className="px-4 py-4 font-semibold text-slate-800">{reward.weight}</td>
                    <td className="px-4 py-4">
                      {canManage ? (
                        <button
                          type="button"
                          onClick={() => void handleToggleReward(reward)}
                          disabled={busyRewardId === reward.id}
                          className={cn(
                            "inline-flex items-center gap-1.5 rounded-full px-2.5 py-1 text-xs font-semibold transition disabled:opacity-60",
                            reward.active
                              ? "bg-primary-100 text-primary-800 hover:bg-primary-200"
                              : "bg-slate-100 text-slate-600 hover:bg-slate-200",
                          )}
                        >
                          {reward.active ? (
                            <>
                              <CheckCircle className="h-3 w-3 text-green-600" /> Active
                            </>
                          ) : (
                            <>
                              <XCircle className="h-3 w-3 text-slate-400" /> Disabled
                            </>
                          )}
                        </button>
                      ) : reward.active ? (
                        <span className="inline-flex items-center gap-1.5 rounded-full bg-primary-100 px-2.5 py-1 text-xs font-semibold text-primary-800">
                          <CheckCircle className="h-3 w-3 text-green-600" /> Active
                        </span>
                      ) : (
                        <span className="inline-flex items-center gap-1.5 rounded-full bg-slate-100 px-2.5 py-1 text-xs font-semibold text-slate-600">
                          <XCircle className="h-3 w-3 text-slate-400" /> Disabled
                        </span>
                      )}
                    </td>
                    {canManage && (
                      <td className="px-4 py-4 text-right">
                        <div className="flex items-center justify-end gap-1">
                          <button
                            type="button"
                            onClick={() => openEditReward(reward)}
                            className="rounded-lg p-1.5 text-slate-400 transition hover:bg-slate-100 hover:text-slate-700"
                            title="Edit reward"
                            aria-label={`Edit reward ${reward.title}`}
                          >
                            <Pencil className="h-4 w-4" />
                          </button>
                          <button
                            type="button"
                            onClick={() => void handleDeleteReward(reward)}
                            disabled={busyRewardId === reward.id}
                            className="rounded-lg p-1.5 text-slate-400 transition hover:bg-rose-50 hover:text-rose-600 disabled:opacity-50"
                            title="Delete reward"
                            aria-label={`Delete reward ${reward.title}`}
                          >
                            <Trash2 className="h-4 w-4" />
                          </button>
                        </div>
                      </td>
                    )}
                  </tr>
                ))}
              </tbody>
            </table>
          </div>
        )}
      </div>

      <div className="overflow-hidden rounded-2xl border border-slate-200 bg-white shadow-xs">
        <div className="border-b border-slate-100 px-5 py-4">
          <h2 className="text-base font-bold text-slate-900">Issued scratch cards</h2>
          <p className="mt-0.5 text-xs text-slate-500">
            Most recent 300 cards. Coupon codes are visible to managers only.
          </p>
        </div>
        {cards.length === 0 ? (
          <div className="p-10 text-center">
            <Ticket className="mx-auto mb-3 h-10 w-10 text-slate-300" />
            <p className="text-sm font-semibold text-slate-700">No scratch cards earned yet</p>
            <p className="mt-1 text-xs text-slate-500">
              Cards appear when customers reach the configured delivered-order milestone.
            </p>
          </div>
        ) : (
          <div className="overflow-x-auto">
            <table className="w-full text-left text-sm text-slate-600">
              <thead className="border-b border-slate-200 bg-slate-50 text-xs font-semibold uppercase tracking-wider text-slate-500">
                <tr>
                  <th className="px-5 py-3.5">Customer</th>
                  <th className="px-4 py-3.5">Order</th>
                  <th className="px-4 py-3.5">Earned</th>
                  <th className="px-4 py-3.5">Status</th>
                  <th className="px-4 py-3.5">Reward</th>
                  {canManage && <th className="px-4 py-3.5">Coupon</th>}
                </tr>
              </thead>
              <tbody className="divide-y divide-slate-100">
                {cards.map((card) => {
                  const reward = card.reward_id ? rewardMap.get(card.reward_id) : undefined;
                  const coupon = card.coupon_id ? coupons[card.coupon_id] : undefined;
                  return (
                    <tr key={card.id} className="hover:bg-slate-50/60">
                      <td className="px-5 py-3.5 font-semibold text-slate-900">
                        {profileLabel(profiles[card.user_id])}
                      </td>
                      <td className="px-4 py-3.5 font-mono text-xs text-slate-600">
                        {orders[card.order_id]?.public_order_number
                          ? `#${orders[card.order_id].public_order_number}`
                          : card.order_id.slice(0, 8)}
                      </td>
                      <td className="px-4 py-3.5 text-xs text-slate-500">
                        {formatDateTime(card.earned_at)}
                      </td>
                      <td className="px-4 py-3.5">
                        {card.status === "available" ? (
                          <span className="inline-flex items-center gap-1 rounded-full border border-amber-200 bg-amber-50 px-2.5 py-0.5 text-xs font-semibold text-amber-700">
                            <Clock className="h-3 w-3" /> Ready to scratch
                          </span>
                        ) : (
                          <span className="inline-flex items-center gap-1 rounded-full border border-primary-200 bg-primary-50 px-2.5 py-0.5 text-xs font-semibold text-primary-700">
                            <CheckCircle className="h-3 w-3" /> Revealed
                          </span>
                        )}
                      </td>
                      <td className="px-4 py-3.5 text-xs text-slate-600">
                        {card.status === "revealed" ? (
                          <>
                            <span className="font-semibold text-slate-800">
                              {reward?.title || "Reward removed"}
                            </span>
                            {reward && (
                              <span className="mt-0.5 block text-slate-500">
                                {describeReward(
                                  reward.discount_type,
                                  reward.discount_value,
                                  reward.min_order_paise,
                                  reward.max_discount_paise,
                                  reward.free_item_product_ids,
                                  reward.free_item_qty,
                                  productName,
                                )}
                              </span>
                            )}
                          </>
                        ) : (
                          "Not revealed yet"
                        )}
                      </td>
                      {canManage && (
                        <td className="px-4 py-3.5 text-xs">
                          {coupon ? (
                            <>
                              <span className="rounded-md border border-slate-200 bg-slate-100 px-2 py-1 font-mono text-xs font-bold text-slate-900">
                                {coupon.code}
                              </span>
                              <span className="mt-1 block text-slate-500">
                                {coupon.times_used}
                                {coupon.usage_limit ? ` / ${coupon.usage_limit}` : ""} used
                                {coupon.expires_at
                                  ? ` · expires ${formatDateTime(coupon.expires_at)}`
                                  : ""}
                              </span>
                            </>
                          ) : (
                            <span className="text-slate-400">—</span>
                          )}
                        </td>
                      )}
                    </tr>
                  );
                })}
              </tbody>
            </table>
          </div>
        )}
      </div>

      {rewardModalOpen && (
        <div className="fixed inset-0 z-50 flex items-center justify-center overflow-y-auto bg-slate-900/60 p-4 backdrop-blur-xs">
          <div className="my-8 max-h-[90vh] w-full max-w-xl overflow-y-auto rounded-2xl border border-slate-100 bg-white p-6 shadow-2xl">
            <div className="sticky top-0 z-10 flex items-center justify-between border-b border-slate-100 bg-white pb-4">
              <h2 className="flex items-center gap-2 text-lg font-bold text-slate-900">
                <Gift className="h-5 w-5 text-primary-600" />
                {editingRewardId ? "Edit reward" : "Add scratch card reward"}
              </h2>
              <button
                type="button"
                onClick={() => setRewardModalOpen(false)}
                className="p-1 text-slate-400 hover:text-slate-600"
                aria-label="Close reward form"
              >
                <X className="h-5 w-5" />
              </button>
            </div>

            <form onSubmit={handleSaveReward} className="space-y-4 pt-4">
              <div>
                <label
                  htmlFor="scratch-reward-title"
                  className="mb-1 block text-xs font-semibold text-slate-700"
                >
                  Title *
                </label>
                <input
                  id="scratch-reward-title"
                  type="text"
                  required
                  maxLength={80}
                  placeholder="e.g. 10% off coupon"
                  value={rewardForm.title}
                  onChange={(event) =>
                    setRewardForm((current) => ({ ...current, title: event.target.value }))
                  }
                  className="w-full rounded-xl border border-slate-300 px-3 py-2 text-sm focus:border-primary-500 focus:outline-none focus:ring-1 focus:ring-primary-500"
                />
              </div>

              <div className="grid grid-cols-1 gap-3 sm:grid-cols-2">
                <div>
                  <label
                    htmlFor="scratch-reward-type"
                    className="mb-1 block text-xs font-semibold text-slate-700"
                  >
                    Reward type *
                  </label>
                  <select
                    id="scratch-reward-type"
                    value={rewardForm.type}
                    onChange={(event) => {
                      const type = event.target.value as RewardType;
                      setRewardForm((current) => ({
                        ...current,
                        type,
                        value: "",
                        maxRupees:
                          type === "percent_off" || type === "rupees_off" ? current.maxRupees : "",
                      }));
                    }}
                    className="w-full rounded-xl border border-slate-300 px-3 py-2 text-sm focus:border-primary-500 focus:outline-none focus:ring-1 focus:ring-primary-500"
                  >
                    {REWARD_TYPE_OPTIONS.map((option) => (
                      <option key={option.value} value={option.value}>
                        {option.label}
                      </option>
                    ))}
                  </select>
                </div>
                {(rewardForm.type === "percent_off" || rewardForm.type === "rupees_off") && (
                  <div>
                    <label
                      htmlFor="scratch-reward-value"
                      className="mb-1 block text-xs font-semibold text-slate-700"
                    >
                      {rewardForm.type === "percent_off"
                        ? "Discount percentage (%) *"
                        : "Discount amount (₹) *"}
                    </label>
                    <input
                      id="scratch-reward-value"
                      type="number"
                      required
                      min={rewardForm.type === "percent_off" ? "1" : "0.5"}
                      max={rewardForm.type === "percent_off" ? "100" : undefined}
                      step="any"
                      value={rewardForm.value}
                      onChange={(event) =>
                        setRewardForm((current) => ({ ...current, value: event.target.value }))
                      }
                      className="w-full rounded-xl border border-slate-300 px-3 py-2 text-sm focus:border-primary-500 focus:outline-none focus:ring-1 focus:ring-primary-500"
                    />
                  </div>
                )}
              </div>

              {rewardForm.type === "free_item" && (
                <div className="space-y-2 rounded-xl border border-rose-200 bg-rose-50/40 p-3.5">
                  <div className="flex items-center justify-between">
                    <span className="text-xs font-bold text-rose-900">
                      Gift options ({rewardForm.freeItemProductIds.length} selected)
                    </span>
                  </div>
                  <div>
                    <label
                      htmlFor="scratch-reward-free-qty"
                      className="mb-1 block text-xs font-semibold text-rose-900"
                    >
                      Free quantity per gift
                    </label>
                    <input
                      id="scratch-reward-free-qty"
                      type="number"
                      min="1"
                      step="1"
                      value={rewardForm.freeItemQty}
                      onChange={(event) =>
                        setRewardForm((current) => ({
                          ...current,
                          freeItemQty: event.target.value,
                        }))
                      }
                      className="w-full rounded-lg border border-rose-200 bg-white px-3 py-1.5 text-sm focus:border-rose-500 focus:outline-none focus:ring-1 focus:ring-rose-500"
                    />
                    <p className="mt-1 text-[11px] text-rose-700/80">
                      Packs for packed items, grams for loose/weighted items.
                    </p>
                  </div>
                  <div className="relative">
                    <Search className="absolute left-3 top-1/2 h-3.5 w-3.5 -translate-y-1/2 text-slate-400" />
                    <input
                      type="text"
                      aria-label="Search gift products"
                      placeholder="Search products by name or SKU..."
                      value={giftSearch}
                      onChange={(event) => setGiftSearch(event.target.value)}
                      className="w-full rounded-lg border border-rose-200 bg-white py-1.5 pl-8 pr-3 text-xs focus:outline-none focus:ring-1 focus:ring-rose-500"
                    />
                  </div>
                  <div className="max-h-44 divide-y divide-rose-100 overflow-y-auto rounded-lg border border-rose-200 bg-white">
                    {giftProducts.length === 0 ? (
                      <p className="p-3 text-center text-xs text-slate-400">No products found.</p>
                    ) : (
                      giftProducts.map((product) => {
                        const selected = rewardForm.freeItemProductIds.includes(product.id);
                        return (
                          <label
                            key={product.id}
                            className={cn(
                              "flex cursor-pointer items-center gap-2 px-3 py-2 text-xs",
                              selected
                                ? "bg-rose-50/70 font-semibold text-rose-950"
                                : "text-slate-700 hover:bg-slate-50",
                            )}
                          >
                            <input
                              type="checkbox"
                              checked={selected}
                              onChange={() => toggleGiftProduct(product.id)}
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
                    htmlFor="scratch-reward-min"
                    className="mb-1 block text-xs font-semibold text-slate-700"
                  >
                    Min basket value (₹)
                  </label>
                  <input
                    id="scratch-reward-min"
                    type="number"
                    min="0"
                    step="any"
                    value={rewardForm.minRupees}
                    onChange={(event) =>
                      setRewardForm((current) => ({ ...current, minRupees: event.target.value }))
                    }
                    placeholder="0"
                    className="w-full rounded-xl border border-slate-300 px-3 py-2 text-sm focus:border-primary-500 focus:outline-none focus:ring-1 focus:ring-primary-500"
                  />
                </div>
                <div>
                  <label
                    htmlFor="scratch-reward-weight"
                    className="mb-1 block text-xs font-semibold text-slate-700"
                  >
                    Weight *
                  </label>
                  <input
                    id="scratch-reward-weight"
                    type="number"
                    required
                    min="1"
                    step="1"
                    value={rewardForm.weight}
                    onChange={(event) =>
                      setRewardForm((current) => ({ ...current, weight: event.target.value }))
                    }
                    className="w-full rounded-xl border border-slate-300 px-3 py-2 text-sm focus:border-primary-500 focus:outline-none focus:ring-1 focus:ring-primary-500"
                  />
                  <p className="mt-1 text-[11px] text-slate-500">
                    Higher weight means a higher chance of being picked.
                  </p>
                </div>
                <div>
                  <label
                    htmlFor="scratch-reward-expiry"
                    className="mb-1 block text-xs font-semibold text-slate-700"
                  >
                    Coupon validity (days)
                  </label>
                  <input
                    id="scratch-reward-expiry"
                    type="number"
                    min="1"
                    step="1"
                    value={rewardForm.expiryDays}
                    onChange={(event) =>
                      setRewardForm((current) => ({ ...current, expiryDays: event.target.value }))
                    }
                    placeholder="Default"
                    className="w-full rounded-xl border border-slate-300 px-3 py-2 text-sm focus:border-primary-500 focus:outline-none focus:ring-1 focus:ring-primary-500"
                  />
                </div>
              </div>

              {(rewardForm.type === "percent_off" || rewardForm.type === "rupees_off") && (
                <div>
                  <label
                    htmlFor="scratch-reward-max"
                    className="mb-1 block text-xs font-semibold text-slate-700"
                  >
                    Max discount cap (₹)
                  </label>
                  <input
                    id="scratch-reward-max"
                    type="number"
                    min="0"
                    step="any"
                    value={rewardForm.maxRupees}
                    onChange={(event) =>
                      setRewardForm((current) => ({ ...current, maxRupees: event.target.value }))
                    }
                    placeholder="No cap"
                    className="w-full rounded-xl border border-slate-300 px-3 py-2 text-sm focus:border-primary-500 focus:outline-none focus:ring-1 focus:ring-primary-500"
                  />
                </div>
              )}

              <label className="inline-flex cursor-pointer items-center gap-2 rounded-xl border border-slate-200 bg-slate-50 px-3 py-2 text-sm font-semibold text-slate-700">
                <input
                  type="checkbox"
                  checked={rewardForm.active}
                  onChange={(event) =>
                    setRewardForm((current) => ({ ...current, active: event.target.checked }))
                  }
                  className="rounded border-slate-300 text-primary-600 focus:ring-primary-500"
                />
                Active in the reward pool
              </label>

              {rewardError && (
                <div className="flex items-start gap-2 rounded-xl border border-red-200 bg-red-50 p-3 text-xs text-red-700">
                  <AlertTriangle className="mt-0.5 h-4 w-4 flex-shrink-0" />
                  <span>{rewardError}</span>
                </div>
              )}

              <div className="flex items-center justify-end gap-2.5 border-t border-slate-100 pt-3">
                <button
                  type="button"
                  onClick={() => setRewardModalOpen(false)}
                  className="rounded-xl border border-slate-200 px-4 py-2 text-sm font-semibold text-slate-700 hover:bg-slate-50"
                >
                  Cancel
                </button>
                <button
                  type="submit"
                  disabled={savingReward}
                  className="inline-flex items-center gap-2 rounded-xl bg-primary-600 px-4 py-2 text-sm font-semibold text-white hover:bg-primary-700 disabled:opacity-60"
                >
                  {savingReward && <Loader2 className="h-4 w-4 animate-spin" />}
                  {editingRewardId ? "Save reward" : "Add reward"}
                </button>
              </div>
            </form>
          </div>
        </div>
      )}
    </div>
  );
}

function StatCard({
  label,
  value,
  hint,
  icon,
  tone = "slate",
}: {
  label: string;
  value: number;
  hint: string;
  icon: React.ReactNode;
  tone?: "slate" | "amber" | "emerald";
}) {
  const toneClasses =
    tone === "amber"
      ? "border-amber-200 bg-amber-50/60 text-amber-700"
      : tone === "emerald"
        ? "border-primary-200 bg-primary-50/60 text-primary-700"
        : "border-slate-200 bg-white text-slate-400";
  return (
    <div className={cn("rounded-2xl border p-5 shadow-xs", toneClasses)}>
      <div className="flex items-center justify-between text-xs font-bold uppercase tracking-wider">
        <span>{label}</span>
        {icon}
      </div>
      <p className="mt-2 text-3xl font-extrabold text-slate-900">{value}</p>
      <p className="mt-1 text-xs text-slate-500">{hint}</p>
    </div>
  );
}
