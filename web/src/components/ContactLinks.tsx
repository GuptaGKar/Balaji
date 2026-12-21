"use client";

import { Copy, Map, Phone } from "lucide-react";
import { toast } from "sonner";
import { type AddressSnapshot, addressText, mapsHref, telHref } from "@/lib/contact";

const button =
  "inline-flex min-h-11 items-center justify-center gap-2 rounded-xl border border-slate-300 bg-white px-3 text-sm font-bold text-primary-700 hover:bg-primary-50";

export default function ContactLinks({ address }: { address: AddressSnapshot | null | undefined }) {
  const tel = telHref(address?.phone);
  const maps = mapsHref(address?.lat, address?.lng);
  const text = addressText(address);

  const copy = async () => {
    try {
      await navigator.clipboard.writeText(text);
      toast.success("Address copied");
    } catch {
      toast.error("Could not copy the address");
    }
  };

  return (
    <div className="mt-2 space-y-1">
      <div className="flex flex-wrap gap-2">
        {tel && (
          <a href={tel} className={button}>
            <Phone className="h-4 w-4" aria-hidden="true" /> Call
          </a>
        )}
        {maps && (
          <a href={maps} target="_blank" rel="noreferrer" className={button}>
            <Map className="h-4 w-4" aria-hidden="true" /> Location
          </a>
        )}
        {text && (
          <button type="button" onClick={copy} className={button}>
            <Copy className="h-4 w-4" aria-hidden="true" /> Copy address
          </button>
        )}
      </div>
      {!maps && (
        <p className="text-xs text-slate-500">No pinned map location. Use the address text.</p>
      )}
    </div>
  );
}
