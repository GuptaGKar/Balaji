"use client";

import { useCallback, useEffect, useMemo, useState } from "react";
import { EyeOff, RefreshCw, Search, Sparkles } from "lucide-react";
import { Toaster, toast } from "sonner";
import { createClient } from "@/lib/supabase";
import { formatDate, formatDateTime } from "@/lib/format";
import PageSkeleton from "@/components/Skeleton";

type Settings = {
  enabled: boolean;
  title: string;
  popular_title: string;
  show_popular: boolean;
  item_count: number;
  refreshed_at: string | null;
};

type Suggestion = {
  product_id: string;
  name: string;
  reason: "together" | "category" | "popular";
  because: string | null;
  category: string | null;
};

type Report = {
  settings: Settings;
  numbers: {
    orders: number;
    customers: number;
    suggested: number;
    suggested_customers: number;
    ordered: number;
  };
  popular: Array<{
    product_id: string;
    name: string;
    customers: number;
    orders: number;
    hidden: boolean;
  }>;
  pairs: Array<{ name: string; other: string; orders_together: number }>;
  hidden: Array<{ product_id: string; name: string }>;
  customers: Array<{
    customer_id: string;
    name: string;
    orders: number;
    last_order: string;
    buys: Array<{ name: string; times: number }> | null;
    suggestions: Suggestion[];
  }>;
};

/** Why an item is suggested, in the words a shopkeeper would use. */
function why(item: Suggestion): string {
  if (item.reason === "together" && item.because) return `bought with ${item.because}`;
  if (item.reason === "category" && item.category) return `buys from ${item.category}`;
  return "popular in the shop";
}

export default function RecommendationsClient({ canManage }: { canManage: boolean }) {
  const [report, setReport] = useState<Report | null>(null);
  const [form, setForm] = useState<Settings | null>(null);
  const [loading, setLoading] = useState(true);
  const [loadError, setLoadError] = useState("");
  const [saving, setSaving] = useState(false);
  const [busyProduct, setBusyProduct] = useState<string | null>(null);
  const [search, setSearch] = useState("");

  const load = useCallback(async () => {
    if (!canManage) {
      setLoading(false);
      return;
    }
    const { data, error } = await createClient().rpc("get_recommendation_report");
    if (error)
      setLoadError("Recommendations could not be loaded. Check the connection and try again.");
    else {
      setLoadError("");
      setReport(data as Report);
      setForm((data as Report).settings);
    }
    setLoading(false);
  }, [canManage]);

  useEffect(() => {
    load();
  }, [load]);

  const customers = useMemo(() => {
    const words = search.trim().toLowerCase();
    if (!report) return [];
    if (!words) return report.customers;
    return report.customers.filter(
      (c) =>
        c.name.toLowerCase().includes(words) ||
        c.suggestions.some((s) => s.name.toLowerCase().includes(words)),
    );
  }, [report, search]);

  const save = async (next: Settings) => {
    setSaving(true);
    const { data, error } = await createClient().rpc("save_recommendation_settings", {
      p_enabled: next.enabled,
      p_title: next.title,
      p_popular_title: next.popular_title,
      p_show_popular: next.show_popular,
      p_item_count: next.item_count,
    });
    setSaving(false);
    if (error || data?.error) {
      toast.error(data?.message || "Could not save. Try again.");
      return;
    }
    toast.success(
      next.enabled ? "Saved. Customers can see suggestions." : "Saved. Suggestions are off.",
    );
    await load();
  };

  const setHidden = async (productId: string, hidden: boolean) => {
    setBusyProduct(productId);
    const { data, error } = await createClient().rpc("set_recommendation_hidden", {
      p_product_id: productId,
      p_hidden: hidden,
    });
    setBusyProduct(null);
    if (error || data?.error) {
      toast.error(data?.message || "Could not change this item. Try again.");
      return;
    }
    await load();
  };

  if (!canManage) {
    return (
      <div className="card-base text-sm text-slate-600">
        Only a manager can see recommendations.
      </div>
    );
  }
  if (loading) return <PageSkeleton rows={4} />;

  const n = report?.numbers;
  const share = n && n.suggested > 0 ? Math.round((n.ordered / n.suggested) * 100) : null;

  return (
    <div className="w-full space-y-6 pb-12">
      <div className="flex flex-col sm:flex-row sm:items-center justify-between gap-4 bg-white p-5 rounded-2xl border border-slate-200 shadow-sm">
        <div>
          <h1 className="flex items-center gap-2 text-2xl font-extrabold text-slate-900 tracking-tight">
            <Sparkles className="h-6 w-6 text-primary-600" aria-hidden="true" /> Recommendations
          </h1>
          <p className="text-sm text-slate-600 mt-0.5">
            Each customer gets their own row on the app&apos;s Home page, worked out from real
            orders.
          </p>
        </div>
        <button
          onClick={load}
          className="flex items-center gap-2 px-4 py-2 bg-slate-100 hover:bg-slate-200 text-slate-800 text-xs font-bold rounded-xl border border-slate-300 self-start sm:self-auto"
        >
          <RefreshCw className="h-4 w-4" aria-hidden="true" /> Refresh
        </button>
      </div>

      {loadError && (
        <div
          role="alert"
          className="rounded-2xl border border-red-200 bg-red-50 px-5 py-4 text-sm text-red-700"
        >
          {loadError}
        </div>
      )}

      {report && form && n && (
        <>
          <section className="card-base space-y-4" aria-labelledby="rec-settings">
            <div className="flex flex-wrap items-center justify-between gap-3">
              <div>
                <h2 id="rec-settings" className="text-base font-bold text-slate-900">
                  {report.settings.enabled ? "Customers see suggestions" : "Suggestions are off"}
                </h2>
                <p className="text-sm text-slate-600">
                  {report.settings.enabled
                    ? "The row is on Home, under Buy Again."
                    : "You can check the lists below first. Customers see nothing yet."}
                  {report.settings.refreshed_at &&
                    ` Updated every hour, last at ${formatDateTime(report.settings.refreshed_at)}.`}
                </p>
              </div>
              <button
                onClick={() => save({ ...form, enabled: !report.settings.enabled })}
                disabled={saving}
                className={
                  report.settings.enabled
                    ? "rounded-xl border border-slate-300 bg-white px-4 py-2.5 text-sm font-semibold text-slate-700 hover:bg-slate-50"
                    : "btn-primary"
                }
              >
                {saving
                  ? "Saving…"
                  : report.settings.enabled
                    ? "Switch off"
                    : "Switch on for customers"}
              </button>
            </div>
            <form
              className="grid gap-4 sm:grid-cols-2 lg:grid-cols-4 lg:items-end"
              onSubmit={(e) => {
                e.preventDefault();
                save({ ...form, enabled: report.settings.enabled });
              }}
            >
              <label className="text-sm font-semibold text-slate-700">
                Heading
                <input
                  value={form.title}
                  maxLength={40}
                  required
                  onChange={(e) => setForm({ ...form, title: e.target.value })}
                  className="mt-1 w-full px-3.5 py-2.5 bg-slate-50 border border-slate-300 rounded-xl text-slate-900 font-medium"
                />
              </label>
              <label className="text-sm font-semibold text-slate-700">
                Heading for new customers
                <input
                  value={form.popular_title}
                  maxLength={40}
                  required
                  onChange={(e) => setForm({ ...form, popular_title: e.target.value })}
                  className="mt-1 w-full px-3.5 py-2.5 bg-slate-50 border border-slate-300 rounded-xl text-slate-900 font-medium"
                />
              </label>
              <label className="text-sm font-semibold text-slate-700">
                Items in the row
                <input
                  type="number"
                  min={4}
                  max={20}
                  value={form.item_count}
                  onChange={(e) => setForm({ ...form, item_count: Number(e.target.value) })}
                  className="mt-1 w-full px-3.5 py-2.5 bg-slate-50 border border-slate-300 rounded-xl text-slate-900 font-medium"
                />
              </label>
              <button type="submit" disabled={saving} className="btn-primary">
                Save changes
              </button>
              <label className="flex items-center gap-2 text-sm text-slate-700 sm:col-span-2 lg:col-span-4">
                <input
                  type="checkbox"
                  checked={form.show_popular}
                  onChange={(e) => setForm({ ...form, show_popular: e.target.checked })}
                  className="h-4 w-4"
                />
                Show popular items to customers who have not ordered yet
              </label>
            </form>
          </section>

          <dl className="grid grid-cols-2 gap-4 lg:grid-cols-4">
            {[
              ["Orders studied", n.orders, "Cancelled and rejected orders are left out"],
              ["Customers studied", n.customers, "Customers with at least one real order"],
              [
                "Items suggested",
                n.suggested,
                `To ${n.suggested_customers} customers since it was switched on`,
              ],
              [
                "Ordered afterwards",
                n.ordered,
                share === null ? "Counting starts when it is on" : `${share}% of suggested items`,
              ],
            ].map(([label, value, note]) => (
              <div key={label} className="card-base">
                <dt className="text-sm font-semibold text-slate-600">{label}</dt>
                <dd className="mt-1 text-3xl font-extrabold text-slate-900 tabular-nums">
                  {value}
                </dd>
                <dd className="mt-1 text-xs text-slate-500">{note}</dd>
              </div>
            ))}
          </dl>

          <section
            className="w-full bg-white rounded-2xl border border-slate-200 overflow-hidden shadow-sm"
            aria-labelledby="rec-customers"
          >
            <div className="flex flex-col gap-3 px-5 py-4 border-b border-slate-200 sm:flex-row sm:items-center sm:justify-between">
              <h2 id="rec-customers" className="text-base font-bold text-slate-900">
                What each customer is offered
              </h2>
              <label className="relative">
                <span className="sr-only">Search a customer or item</span>
                <Search
                  className="absolute left-3 top-2.5 h-4 w-4 text-slate-400"
                  aria-hidden="true"
                />
                <input
                  value={search}
                  onChange={(e) => setSearch(e.target.value)}
                  placeholder="Search a customer or item"
                  className="w-full sm:w-72 pl-9 pr-3 py-2 bg-slate-50 border border-slate-300 rounded-xl text-sm text-slate-900"
                />
              </label>
            </div>
            {customers.length === 0 ? (
              <p className="p-8 text-center text-sm text-slate-500">
                {report.customers.length === 0
                  ? "No orders yet. Lists appear after the first real order."
                  : "Nothing matches your search."}
              </p>
            ) : (
              <ul className="divide-y divide-slate-200">
                {customers.map((c) => (
                  <li key={c.customer_id} className="grid gap-3 px-5 py-4 lg:grid-cols-[14rem_1fr]">
                    <div>
                      <p className="font-bold text-slate-900 break-words">{c.name}</p>
                      <p className="text-sm text-slate-600">
                        {c.orders} {c.orders === 1 ? "order" : "orders"}, last{" "}
                        {formatDate(c.last_order)}
                      </p>
                      <p className="mt-1 text-xs text-slate-500">
                        Buys most: {(c.buys || []).map((b) => b.name).join(", ")}
                      </p>
                    </div>
                    {c.suggestions.length < 3 ? (
                      <p className="text-sm text-slate-600">
                        Too few new items to suggest, so this customer sees the popular items.
                      </p>
                    ) : (
                      <ol className="grid gap-x-6 gap-y-1.5 text-sm sm:grid-cols-2">
                        {c.suggestions.map((s, i) => (
                          <li key={s.product_id} className="break-words">
                            <span className="text-slate-400 tabular-nums">{i + 1}. </span>
                            <span className="font-semibold text-slate-900">{s.name}</span>
                            <span className="text-slate-500"> ({why(s)})</span>
                          </li>
                        ))}
                      </ol>
                    )}
                  </li>
                ))}
              </ul>
            )}
          </section>

          <div className="grid gap-6 lg:grid-cols-2 lg:items-start">
            <section
              className="bg-white rounded-2xl border border-slate-200 overflow-hidden shadow-sm"
              aria-labelledby="rec-pairs"
            >
              <h2
                id="rec-pairs"
                className="px-5 py-4 text-base font-bold text-slate-900 border-b border-slate-200"
              >
                Bought together
              </h2>
              {report.pairs.length === 0 ? (
                <p className="p-8 text-center text-sm text-slate-500">
                  No two items were bought together twice yet.
                </p>
              ) : (
                <ul className="divide-y divide-slate-100">
                  {report.pairs.map((p) => (
                    <li
                      key={`${p.name}-${p.other}`}
                      className="flex items-start justify-between gap-4 px-5 py-3 text-sm"
                    >
                      <span className="text-slate-900 break-words">
                        {p.name} <span className="text-slate-400">and</span> {p.other}
                      </span>
                      <span className="shrink-0 font-semibold text-slate-700 tabular-nums">
                        {p.orders_together} orders
                      </span>
                    </li>
                  ))}
                </ul>
              )}
            </section>

            <section
              className="bg-white rounded-2xl border border-slate-200 overflow-hidden shadow-sm"
              aria-labelledby="rec-popular"
            >
              <h2
                id="rec-popular"
                className="px-5 py-4 text-base font-bold text-slate-900 border-b border-slate-200"
              >
                Most popular items
              </h2>
              {report.popular.length === 0 ? (
                <p className="p-8 text-center text-sm text-slate-500">No orders yet.</p>
              ) : (
                <ul className="divide-y divide-slate-100">
                  {report.popular.map((p) => (
                    <li
                      key={p.product_id}
                      className="flex items-center justify-between gap-4 px-5 py-2.5 text-sm"
                    >
                      <span className="min-w-0">
                        <span className="font-semibold text-slate-900 break-words">{p.name}</span>
                        <span className="block text-xs text-slate-500">
                          {p.customers} {p.customers === 1 ? "customer" : "customers"}, {p.orders}{" "}
                          {p.orders === 1 ? "order" : "orders"}
                        </span>
                      </span>
                      <button
                        onClick={() => setHidden(p.product_id, !p.hidden)}
                        disabled={busyProduct === p.product_id}
                        aria-label={
                          p.hidden ? `Suggest ${p.name} again` : `Never suggest ${p.name}`
                        }
                        className="shrink-0 rounded-lg border border-slate-300 px-3 py-1.5 text-xs font-semibold text-slate-700 hover:bg-slate-50 disabled:opacity-50"
                      >
                        {p.hidden ? "Suggest again" : "Never suggest"}
                      </button>
                    </li>
                  ))}
                </ul>
              )}
            </section>
          </div>

          {report.hidden.length > 0 && (
            <section className="card-base space-y-3" aria-labelledby="rec-hidden">
              <h2
                id="rec-hidden"
                className="flex items-center gap-2 text-base font-bold text-slate-900"
              >
                <EyeOff className="h-4 w-4" aria-hidden="true" /> Never suggested
              </h2>
              <ul className="flex flex-wrap gap-2">
                {report.hidden.map((h) => (
                  <li key={h.product_id}>
                    <button
                      onClick={() => setHidden(h.product_id, false)}
                      disabled={busyProduct === h.product_id}
                      aria-label={`Suggest ${h.name} again`}
                      className="rounded-full border border-slate-300 bg-slate-50 px-3 py-1.5 text-sm text-slate-800 hover:bg-slate-100 disabled:opacity-50"
                    >
                      {h.name} <span className="font-semibold text-primary-700">Undo</span>
                    </button>
                  </li>
                ))}
              </ul>
            </section>
          )}
        </>
      )}
      <Toaster position="top-right" />
    </div>
  );
}
