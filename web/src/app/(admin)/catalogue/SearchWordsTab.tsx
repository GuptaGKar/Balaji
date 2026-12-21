"use client";

import { useCallback, useEffect, useMemo, useState, type FormEvent } from "react";
import { Pencil, Plus, Search, Trash2 } from "lucide-react";
import { toast } from "sonner";
import { createClient } from "@/lib/supabase";
import { productsReached, splitNames } from "@/lib/search-words";
import { LoadingNames, LoadProblem, loadMessage } from "./LoadProblem";

type WordList = { id: string; words: string[] };
type Item = { id: string; name: string; other_names?: string[] | null };
type Saved = { id?: string; error?: string; message?: string } | null;

const MAX_WORDS = 20;

/** Words that mean the same thing, so customers find an item by whichever name they use. */
export default function SearchWordsTab({ canManage }: { canManage: boolean }) {
  const [lists, setLists] = useState<WordList[] | null>(null);
  const [products, setProducts] = useState<Item[]>([]);
  const [loadError, setLoadError] = useState<string | null>(null);
  const [query, setQuery] = useState("");
  const [editing, setEditing] = useState<string | "new" | null>(null);
  const [text, setText] = useState("");
  const [saving, setSaving] = useState(false);

  const load = useCallback(async () => {
    setLoadError(null);
    const supabase = createClient();
    const [words, items] = await Promise.all([
      supabase.from("search_synonyms").select("id, words"),
      supabase.from("products").select("id, name, other_names").eq("active", true).order("name"),
    ]);
    if (words.error || items.error) {
      const detail = words.error?.message || items.error?.message || "";
      setLoadError(loadMessage(detail, "20261222000001"));
      return;
    }
    const rows = (words.data ?? []) as WordList[];
    setLists(rows.sort((a, b) => a.words[0].localeCompare(b.words[0])));
    setProducts((items.data ?? []) as Item[]);
  }, []);

  useEffect(() => {
    void load();
  }, [load]);

  const shown = useMemo(() => {
    const term = query.normalize("NFC").trim().toLowerCase();
    if (!term) return lists ?? [];
    // The name itself first, then names that only contain it: "chini" before "dalchini".
    return (lists ?? [])
      .filter((list) => list.words.some((word) => word.includes(term)))
      .sort((a, b) => Number(b.words.includes(term)) - Number(a.words.includes(term)));
  }, [lists, query]);

  const typed = splitNames(text);
  const reached = useMemo(() => productsReached(splitNames(text), products), [text, products]);

  const open = (list: WordList | null) => {
    setEditing(list?.id ?? "new");
    setText(list ? list.words.join(", ") : splitNames(query).join(", "));
  };

  const save = async (event: FormEvent) => {
    event.preventDefault();
    if (typed.length < 2) {
      toast.error("Enter at least two names for the same item.");
      return;
    }
    if (typed.length > MAX_WORDS) {
      toast.error(`Use up to ${MAX_WORDS} names in one list.`);
      return;
    }
    setSaving(true);
    const { data, error } = await createClient().rpc("save_search_synonym", {
      p_words: typed,
      p_id: editing === "new" ? null : editing,
    });
    setSaving(false);
    const result = data as Saved;
    if (error || result?.error) {
      toast.error(result?.message || error?.message || "Could not save these names.");
      return;
    }
    toast.success("Saved. Customers can search by these names now.");
    setEditing(null);
    await load();
  };

  const remove = async (list: WordList) => {
    if (!confirm(`Remove the list "${list.words.join(", ")}"?`)) return;
    const { data, error } = await createClient().rpc("delete_search_synonym", { p_id: list.id });
    const result = data as Saved;
    if (error || result?.error) {
      toast.error(result?.message || error?.message || "Could not remove this list.");
      return;
    }
    toast.success("List removed");
    await load();
  };

  const form = (
    <form onSubmit={save} className="space-y-3">
      <label htmlFor="search-words" className="block text-sm font-semibold text-slate-900">
        Names for the same item
      </label>
      <textarea
        id="search-words"
        rows={2}
        autoFocus
        value={text}
        onChange={(event) => setText(event.target.value)}
        placeholder="sugar, chini, cheeni, चीनी"
        className="w-full rounded-xl border border-slate-300 bg-slate-50 px-3.5 py-2.5 text-sm text-slate-900 focus:ring-2 focus:ring-primary-500"
        aria-describedby="search-words-help"
      />
      <p id="search-words-help" className="text-sm text-slate-600">
        Put a comma between names. English, Hindi or Hinglish all work. Small spelling mistakes are
        already understood.
      </p>
      {typed.length > 0 && (
        <p className="text-sm text-slate-700" role="status">
          <span className="font-semibold">
            {reached.length === 0
              ? "No product has any of these names yet."
              : `Finds ${reached.length} ${reached.length === 1 ? "product" : "products"}: `}
          </span>
          {reached
            .slice(0, 6)
            .map((product) => product.name.trim())
            .join(", ")}
          {reached.length > 6 && ` and ${reached.length - 6} more`}
        </p>
      )}
      <div className="flex gap-3">
        <button
          type="submit"
          disabled={saving}
          className="rounded-xl bg-primary-600 px-5 py-2.5 text-sm font-bold text-white hover:bg-primary-700 disabled:opacity-50"
        >
          {saving ? "Saving" : "Save names"}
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

  if (loadError) return <LoadProblem message={loadError} onRetry={() => void load()} />;
  if (!lists) return <LoadingNames />;

  return (
    <div className="space-y-5">
      <div className="flex flex-col gap-4 rounded-2xl border border-slate-200 bg-white p-4 sm:flex-row sm:items-center sm:justify-between">
        <div className="relative max-w-md flex-1">
          <Search
            className="absolute left-3.5 top-1/2 h-4 w-4 -translate-y-1/2 text-slate-400"
            aria-hidden
          />
          <input
            type="search"
            aria-label="Find a name"
            placeholder="Find a name, for example chini"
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
            <Plus className="h-4 w-4" aria-hidden /> Add names
          </button>
        )}
      </div>
      <p className="text-sm text-slate-600">
        A customer who searches any name in a list finds every product with any other name in it.
        For a name that fits only one product, use “Other names” on that product instead.
      </p>

      {editing === "new" && (
        <div className="rounded-2xl border border-primary-300 bg-white p-5">{form}</div>
      )}

      <ul className="divide-y divide-slate-200 overflow-hidden rounded-2xl border border-slate-200 bg-white">
        {shown.map((list) => {
          const count = productsReached(list.words, products).length;
          return (
            <li key={list.id} className="p-4">
              {editing === list.id ? (
                form
              ) : (
                <div className="flex items-start gap-3">
                  <div className="min-w-0 flex-1">
                    <p className="break-words font-semibold text-slate-900">
                      {list.words.join(", ")}
                    </p>
                    <p className="text-sm text-slate-500">
                      {count === 0
                        ? "No product with these names yet"
                        : `Finds ${count} ${count === 1 ? "product" : "products"}`}
                    </p>
                  </div>
                  {canManage && (
                    <>
                      <button
                        type="button"
                        onClick={() => open(list)}
                        aria-label={`Edit ${list.words[0]}`}
                        className="grid h-11 w-11 shrink-0 place-items-center rounded-xl text-slate-600 hover:bg-slate-100"
                      >
                        <Pencil className="h-4 w-4" aria-hidden />
                      </button>
                      <button
                        type="button"
                        onClick={() => void remove(list)}
                        aria-label={`Remove ${list.words[0]}`}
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
          <li className="p-10 text-center text-sm text-slate-600">
            {lists.length === 0 ? "No search words yet." : "That name is not in any list."}
          </li>
        )}
      </ul>
    </div>
  );
}
