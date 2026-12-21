"use client";

import { useCallback, useEffect, useState, type FormEvent } from "react";
import { Pencil, Plus, Search, Trash2 } from "lucide-react";
import { toast } from "sonner";
import { createClient } from "@/lib/supabase";
import { productsReached, splitNames, type NameRule } from "@/lib/search-words";
import { LoadingNames, LoadProblem, loadMessage } from "./LoadProblem";

type Saved = { error?: string; message?: string } | null;

/** One-way rules: a product called this is also known as that. */
export default function AutoNameRules({ canManage }: { canManage: boolean }) {
  const [rules, setRules] = useState<NameRule[] | null>(null);
  const [products, setProducts] = useState<{ name: string }[]>([]);
  const [loadError, setLoadError] = useState<string | null>(null);
  const [query, setQuery] = useState("");
  const [editing, setEditing] = useState<string | "new" | null>(null);
  const [match, setMatch] = useState("");
  const [names, setNames] = useState("");
  const [saving, setSaving] = useState(false);

  const load = useCallback(async () => {
    setLoadError(null);
    const supabase = createClient();
    const [auto, items] = await Promise.all([
      supabase.from("auto_name_rules").select("id, match, names"),
      supabase.from("products").select("name").eq("active", true),
    ]);
    if (auto.error || items.error) {
      setLoadError(
        loadMessage(auto.error?.message || items.error?.message || "", "20261222000002"),
      );
      return;
    }
    setRules(
      ((auto.data ?? []) as NameRule[]).sort((a, b) => a.match[0].localeCompare(b.match[0])),
    );
    setProducts(items.data ?? []);
  }, []);
  useEffect(() => {
    void load();
  }, [load]);

  const open = (rule: NameRule | null) => {
    setEditing(rule?.id ?? "new");
    setMatch(rule?.match.join(", ") ?? "");
    setNames(rule?.names.join(", ") ?? "");
  };
  const save = async (event: FormEvent) => {
    event.preventDefault();
    const from = splitNames(match);
    const to = splitNames(names);
    if (!from.length || !to.length) {
      toast.error("Fill both boxes.");
      return;
    }
    setSaving(true);
    const { data, error } = await createClient().rpc("save_auto_name_rule", {
      p_match: from,
      p_names: to,
      p_id: editing === "new" ? null : editing,
    });
    setSaving(false);
    const result = data as Saved;
    if (error || result?.error) {
      toast.error(result?.message || error?.message || "Could not save this rule.");
      return;
    }
    toast.success("Rule saved. New products use it from now on.");
    setEditing(null);
    await load();
  };
  const remove = async (rule: NameRule) => {
    if (!confirm(`Remove the rule for "${rule.match.join(", ")}"? Saved names stay as they are.`))
      return;
    const { data, error } = await createClient().rpc("delete_auto_name_rule", { p_id: rule.id });
    const result = data as Saved;
    if (error || result?.error) {
      toast.error(result?.message || error?.message || "Could not remove this rule.");
      return;
    }
    toast.success("Rule removed");
    await load();
  };

  if (loadError) return <LoadProblem message={loadError} onRetry={() => void load()} />;
  if (!rules) return <LoadingNames />;

  const term = query.normalize("NFC").trim().toLowerCase();
  const shown = rules.filter(
    (rule) => !term || [...rule.match, ...rule.names].some((word) => word.includes(term)),
  );
  const box =
    "w-full rounded-xl border border-slate-300 bg-slate-50 px-3.5 py-2.5 text-sm text-slate-900 focus:ring-2 focus:ring-primary-500";
  const form = (
    <form onSubmit={save} className="space-y-3">
      <div>
        <label htmlFor="rule-match" className="mb-1 block text-sm font-semibold text-slate-900">
          When the product name has any of these
        </label>
        <input
          id="rule-match"
          autoFocus
          className={box}
          placeholder="harpic, domex"
          value={match}
          onChange={(event) => setMatch(event.target.value)}
        />
      </div>
      <div>
        <label htmlFor="rule-names" className="mb-1 block text-sm font-semibold text-slate-900">
          Also call it
        </label>
        <input
          id="rule-names"
          className={box}
          placeholder="toilet cleaner, toilet saaf karne wala"
          value={names}
          onChange={(event) => setNames(event.target.value)}
        />
      </div>
      <div className="flex gap-3">
        <button
          type="submit"
          disabled={saving}
          className="rounded-xl bg-primary-600 px-5 py-2.5 text-sm font-bold text-white disabled:opacity-50"
        >
          {saving ? "Saving" : "Save rule"}
        </button>
        <button
          type="button"
          onClick={() => setEditing(null)}
          className="rounded-xl border border-slate-300 bg-white px-4 py-2.5 text-sm font-semibold text-slate-700"
        >
          Cancel
        </button>
      </div>
    </form>
  );

  return (
    <div className="space-y-4">
      <div className="flex flex-col gap-3 rounded-2xl border border-slate-200 bg-white p-4 sm:flex-row sm:items-center sm:justify-between">
        <div className="relative max-w-md flex-1">
          <Search
            className="absolute left-3.5 top-1/2 h-4 w-4 -translate-y-1/2 text-slate-400"
            aria-hidden
          />
          <input
            type="search"
            aria-label="Find a rule"
            placeholder="Find a rule, for example harpic"
            value={query}
            onChange={(event) => setQuery(event.target.value)}
            className="w-full rounded-xl border border-slate-300 bg-slate-50 py-2 pl-10 pr-4 text-sm focus:ring-2 focus:ring-primary-500"
          />
        </div>
        {canManage && (
          <button
            type="button"
            onClick={() => open(null)}
            className="flex items-center justify-center gap-2 rounded-xl bg-primary-600 px-5 py-2.5 text-sm font-bold text-white hover:bg-primary-700"
          >
            <Plus className="h-4 w-4" aria-hidden /> Add rule
          </button>
        )}
      </div>
      <p className="text-sm text-slate-600">
        New products get these names by themselves when you type their name. For products you
        already have, use the Products page here.
      </p>
      {editing === "new" && (
        <div className="rounded-2xl border border-primary-300 bg-white p-5">{form}</div>
      )}
      <ul className="divide-y divide-slate-200 overflow-hidden rounded-2xl border border-slate-200 bg-white">
        {shown.map((rule) => {
          const count = productsReached(rule.match, products).length;
          return (
            <li key={rule.id} className="p-4">
              {editing === rule.id ? (
                form
              ) : (
                <div className="flex items-start gap-3">
                  <div className="min-w-0 flex-1 break-words text-sm">
                    <p className="font-semibold text-slate-900">{rule.match.join(", ")}</p>
                    <p className="text-slate-700">also called {rule.names.join(", ")}</p>
                    <p className="text-slate-500">
                      {count === 0
                        ? "No product yet"
                        : `Fits ${count} ${count === 1 ? "product" : "products"}`}
                    </p>
                  </div>
                  {canManage && (
                    <>
                      <button
                        type="button"
                        onClick={() => open(rule)}
                        aria-label={`Edit rule ${rule.match[0]}`}
                        className="grid h-11 w-11 shrink-0 place-items-center rounded-xl text-slate-600 hover:bg-slate-100"
                      >
                        <Pencil className="h-4 w-4" aria-hidden />
                      </button>
                      <button
                        type="button"
                        onClick={() => void remove(rule)}
                        aria-label={`Remove rule ${rule.match[0]}`}
                        className="grid h-11 w-11 shrink-0 place-items-center rounded-xl text-red-600 hover:bg-red-50"
                      >
                        <Trash2 className="h-4 w-4" aria-hidden />
                      </button>
                    </>
                  )}
                </div>
              )}
            </li>
          );
        })}
        {shown.length === 0 && (
          <li className="p-10 text-center text-sm text-slate-600">No rule matches that.</li>
        )}
      </ul>
    </div>
  );
}
