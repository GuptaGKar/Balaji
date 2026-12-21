"use client";

import { useState } from "react";
import { cn } from "@/lib/utils";
import AutoNameRules from "./AutoNameRules";
import ProductNames from "./ProductNames";
import SearchWordsTab from "./SearchWordsTab";

const VIEWS = [
  ["products", "Products"],
  ["rules", "Automatic names"],
  ["lists", "Word lists"],
] as const;

/** Everything that decides which names find a product. */
export default function SearchNamesTab({ canManage }: { canManage: boolean }) {
  const [view, setView] = useState<(typeof VIEWS)[number][0]>("products");
  return (
    <div className="space-y-5">
      <div className="flex flex-wrap gap-2" role="group" aria-label="Search names">
        {VIEWS.map(([key, label]) => (
          <button
            key={key}
            type="button"
            aria-pressed={view === key}
            onClick={() => setView(key)}
            className={cn(
              "min-h-11 rounded-xl px-4 text-sm font-bold",
              view === key ? "bg-primary-600 text-white" : "bg-white text-slate-700",
            )}
          >
            {label}
          </button>
        ))}
      </div>
      {view === "products" && <ProductNames canManage={canManage} />}
      {view === "rules" && <AutoNameRules canManage={canManage} />}
      {view === "lists" && <SearchWordsTab canManage={canManage} />}
    </div>
  );
}
