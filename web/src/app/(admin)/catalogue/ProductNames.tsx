"use client";

import { useCallback, useEffect, useMemo, useState } from "react";
import { Search, Wand2 } from "lucide-react";
import { toast } from "sonner";
import { createClient } from "@/lib/supabase";
import { namesFor, splitNames, type NameRule } from "@/lib/search-words";
import { LoadingNames, LoadProblem, loadMessage } from "./LoadProblem";

type Item = { id: string; name: string; other_names: string[] };
type Row = Item & { covered: string[]; suggested: string[] };
type Saved = { saved?: number; error?: string; message?: string } | null;

const SHOWN = 60;

/** Other names for every product: filled automatically, or typed row by row. */
export default function ProductNames({ canManage }: { canManage: boolean }) {
  const [items, setItems] = useState<Item[] | null>(null);
  const [lists, setLists] = useState<string[][]>([]);
  const [rules, setRules] = useState<NameRule[]>([]);
  const [loadError, setLoadError] = useState<string | null>(null);
  const [query, setQuery] = useState("");
  const [show, setShow] = useState<"todo" | "all">("todo");
  const [limit, setLimit] = useState(SHOWN);
  const [drafts, setDrafts] = useState<Record<string, string>>({});
  const [busy, setBusy] = useState(false);

  const load = useCallback(async () => {
    setLoadError(null);
    const supabase = createClient();
    const [products, words, auto] = await Promise.all([
      supabase.from("products").select("id, name, other_names").eq("active", true).order("name"),
      supabase.from("search_synonyms").select("words"),
      supabase.from("auto_name_rules").select("id, match, names"),
    ]);
    const error = products.error || words.error || auto.error;
    if (error) {
      setLoadError(loadMessage(error.message, "20261222000002"));
      return;
    }
    setItems((products.data ?? []) as Item[]);
    setLists((words.data ?? []).map((row) => row.words as string[]));
    setRules((auto.data ?? []) as NameRule[]);
  }, []);
  useEffect(() => {
    void load();
  }, [load]);

  const rows = useMemo<Row[]>(
    () => (items ?? []).map((item) => ({ ...item, ...namesFor(item.name, lists, rules) })),
    [items, lists, rules],
  );
  const unnamed = rows.filter((row) => row.other_names.length === 0);
  const fillable = unnamed.filter((row) => row.suggested.length > 0);
  const term = query.normalize("NFC").trim().toLowerCase();
  const matching = rows.filter(
    (row) =>
      (show === "all" || row.other_names.length === 0) &&
      (!term ||
        row.name.toLowerCase().includes(term) ||
        row.other_names.some((name) => name.includes(term))),
  );

  const save = async (names: Record<string, string[]>, onlyEmpty: boolean) => {
    setBusy(true);
    const { data, error } = await createClient().rpc("save_product_other_names", {
      p_names: names,
      p_only_empty: onlyEmpty,
    });
    setBusy(false);
    const result = data as Saved;
    if (error || result?.error) {
      toast.error(result?.message || error?.message || "Could not save the names.");
      return false;
    }
    setItems((now) =>
      (now ?? []).map((item) =>
        names[item.id] && (!onlyEmpty || item.other_names.length === 0)
          ? { ...item, other_names: names[item.id] }
          : item,
      ),
    );
    setDrafts((now) => Object.fromEntries(Object.entries(now).filter(([id]) => !(id in names))));
    return result?.saved ?? 0;
  };

  const fillAll = async () => {
    const names = Object.fromEntries(fillable.map((row) => [row.id, row.suggested]));
    const saved = await save(names, true);
    if (saved !== false)
      toast.success(`Names added to ${saved} ${saved === 1 ? "product" : "products"}`);
  };
  const saveRow = async (row: Row) => {
    const names = splitNames(drafts[row.id] ?? "");
    if (names.length > 20) {
      toast.error("Use up to 20 other names for a product.");
      return;
    }
    if ((await save({ [row.id]: names }, false)) !== false)
      toast.success(`Saved ${row.name.trim()}`);
  };

  if (loadError) return <LoadProblem message={loadError} onRetry={() => void load()} />;
  if (!items) return <LoadingNames />;

  return (
    <div className="space-y-4">
      {canManage && fillable.length > 0 && (
        <div className="flex flex-col gap-3 rounded-2xl border border-primary-300 bg-white p-5 sm:flex-row sm:items-center sm:justify-between">
          <p className="text-sm text-slate-700">
            <span className="font-bold text-slate-900">
              {fillable.length} {fillable.length === 1 ? "product" : "products"} can be filled
              automatically.
            </span>{" "}
            Names you typed yourself are never changed. You can edit any of them afterwards.
          </p>
          <button
            type="button"
            disabled={busy}
            onClick={() => void fillAll()}
            className="flex min-h-11 shrink-0 items-center justify-center gap-2 rounded-xl bg-primary-600 px-5 text-sm font-bold text-white hover:bg-primary-700 disabled:opacity-50"
          >
            <Wand2 className="h-4 w-4" aria-hidden /> {busy ? "Saving" : "Fill automatically"}
          </button>
        </div>
      )}

      <div className="flex flex-col gap-3 rounded-2xl border border-slate-200 bg-white p-4 sm:flex-row sm:items-center">
        <div className="relative flex-1">
          <Search
            className="absolute left-3.5 top-1/2 h-4 w-4 -translate-y-1/2 text-slate-400"
            aria-hidden
          />
          <input
            type="search"
            aria-label="Find a product"
            placeholder="Find a product"
            value={query}
            onChange={(event) => setQuery(event.target.value)}
            className="w-full rounded-xl border border-slate-300 bg-slate-50 py-2 pl-10 pr-4 text-sm focus:ring-2 focus:ring-primary-500"
          />
        </div>
        <label className="flex items-center gap-2 text-sm font-semibold text-slate-700">
          Show
          <select
            value={show}
            onChange={(event) => setShow(event.target.value as typeof show)}
            className="rounded-xl border border-slate-300 bg-slate-50 px-3 py-2 text-sm"
          >
            <option value="todo">Without other names ({unnamed.length})</option>
            <option value="all">All products ({rows.length})</option>
          </select>
        </label>
      </div>

      <ul className="divide-y divide-slate-200 overflow-hidden rounded-2xl border border-slate-200 bg-white">
        {matching.slice(0, limit).map((row) => {
          const saved = row.other_names.join(", ");
          const text = drafts[row.id] ?? saved;
          const missing = row.suggested.filter((name) => !splitNames(text).includes(name));
          return (
            <li key={row.id} className="p-4">
              <label htmlFor={`names-${row.id}`} className="font-semibold text-slate-900">
                {row.name}
              </label>
              <form
                className="mt-2 flex flex-col gap-2 sm:flex-row"
                onSubmit={(event) => {
                  event.preventDefault();
                  void saveRow(row);
                }}
              >
                <input
                  id={`names-${row.id}`}
                  type="text"
                  value={text}
                  disabled={!canManage}
                  placeholder="Other names, with commas between them"
                  onChange={(event) => setDrafts({ ...drafts, [row.id]: event.target.value })}
                  className="min-w-0 flex-1 rounded-xl border border-slate-300 bg-slate-50 px-3.5 py-2 text-sm text-slate-900 focus:ring-2 focus:ring-primary-500"
                />
                {canManage && text !== saved && (
                  <button
                    type="submit"
                    disabled={busy}
                    className="min-h-11 rounded-xl bg-primary-600 px-5 text-sm font-bold text-white disabled:opacity-50"
                  >
                    Save
                  </button>
                )}
              </form>
              {canManage && missing.length > 0 && (
                <button
                  type="button"
                  onClick={() =>
                    setDrafts({
                      ...drafts,
                      [row.id]: [...splitNames(text), ...missing].join(", "),
                    })
                  }
                  className="mt-2 text-left text-sm font-semibold text-primary-700 underline underline-offset-4"
                >
                  Add suggested: {missing.join(", ")}
                </button>
              )}
              {row.covered.length > 0 && (
                <p className="mt-1 text-sm text-slate-500">
                  Already found by: {row.covered.join(", ")}
                </p>
              )}
            </li>
          );
        })}
        {matching.length === 0 && (
          <li className="p-10 text-center text-sm text-slate-600">
            {term ? "No product matches that." : "Every product has other names."}
          </li>
        )}
      </ul>
      {matching.length > limit && (
        <div className="text-center">
          <button
            type="button"
            onClick={() => setLimit(limit + SHOWN)}
            className="min-h-11 rounded-xl border border-slate-300 bg-white px-6 text-sm font-semibold text-slate-700"
          >
            Show more ({matching.length - limit} left)
          </button>
        </div>
      )}
    </div>
  );
}
