"use client";

import { useCallback, useEffect, useState } from "react";
import { Bell, RefreshCw, Send } from "lucide-react";
import { Toaster, toast } from "sonner";
import { createClient } from "@/lib/supabase";
import { formatDateTime } from "@/lib/format";
import PageSkeleton from "@/components/Skeleton";

const TITLE_MAX = 65;
const BODY_MAX = 240;

type Broadcast = {
  id: string;
  title: string;
  body: string;
  device_count: number;
  created_at: string;
  sent_at: string | null;
  status: "sent" | "not_sent" | "failed" | "sending";
};

const STATUS: Record<Broadcast["status"], { label: string; tone: string }> = {
  sent: { label: "Sent", tone: "bg-green-100 text-green-800" },
  sending: { label: "Sending…", tone: "bg-amber-100 text-amber-900" },
  not_sent: { label: "No device reached", tone: "bg-slate-100 text-slate-700" },
  failed: { label: "Failed", tone: "bg-red-100 text-red-800" },
};

export default function NotificationsClient({ canManage }: { canManage: boolean }) {
  const [title, setTitle] = useState("");
  const [body, setBody] = useState("");
  const [items, setItems] = useState<Broadcast[]>([]);
  const [devices, setDevices] = useState(0);
  const [loading, setLoading] = useState(true);
  const [loadError, setLoadError] = useState("");
  const [confirming, setConfirming] = useState(false);
  const [sending, setSending] = useState(false);

  const load = useCallback(async () => {
    if (!canManage) {
      setLoading(false);
      return;
    }
    const { data, error } = await createClient().rpc("list_broadcast_notifications");
    if (error) setLoadError(error.message);
    else {
      setLoadError("");
      setItems((data?.items as Broadcast[]) || []);
      setDevices(Number(data?.device_count || 0));
    }
    setLoading(false);
  }, [canManage]);

  useEffect(() => {
    load();
    // Delivery runs every minute on the server; keep the status column current.
    const timer = setInterval(load, 20000);
    return () => clearInterval(timer);
  }, [load]);

  const trimmedTitle = title.trim();
  const trimmedBody = body.trim();
  const valid =
    trimmedTitle.length > 0 &&
    trimmedTitle.length <= TITLE_MAX &&
    trimmedBody.length > 0 &&
    trimmedBody.length <= BODY_MAX;

  const send = async () => {
    setSending(true);
    try {
      const { data, error } = await createClient().rpc("send_broadcast_notification", {
        p_title: trimmedTitle,
        p_body: trimmedBody,
      });
      if (error) throw error;
      if (data?.error) throw new Error(data.message || data.error);
      toast.success(
        `Queued for ${data?.device_count ?? 0} customer devices. It goes out within a minute.`,
      );
      setTitle("");
      setBody("");
      setConfirming(false);
      await load();
    } catch (err) {
      toast.error(err instanceof Error ? err.message : "Could not send the announcement");
    } finally {
      setSending(false);
    }
  };

  if (!canManage) {
    return (
      <div className="card-base text-sm text-slate-600">
        Only a manager can send announcements to customers.
      </div>
    );
  }

  if (loading) return <PageSkeleton rows={3} />;

  return (
    <div className="w-full space-y-6 pb-12">
      <div className="flex flex-col sm:flex-row sm:items-center justify-between gap-4 bg-white p-5 rounded-2xl border border-slate-200 shadow-sm">
        <div>
          <h1 className="flex items-center gap-2 text-2xl font-extrabold text-slate-900 tracking-tight">
            <Bell className="h-6 w-6 text-primary-600" aria-hidden="true" /> Customer Notifications
          </h1>
          <p className="text-xs font-medium text-slate-500 mt-0.5">
            Type an announcement and it appears as a notification on customer phones.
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

      <div className="grid gap-6 lg:grid-cols-2">
        <section className="card-base space-y-4" aria-labelledby="compose-heading">
          <h2 id="compose-heading" className="text-base font-bold text-slate-900">
            New announcement
          </h2>
          <div>
            <label htmlFor="bc-title" className="block text-sm font-semibold text-slate-700 mb-1">
              Title
            </label>
            <input
              id="bc-title"
              value={title}
              maxLength={TITLE_MAX}
              onChange={(e) => {
                setTitle(e.target.value);
                setConfirming(false);
              }}
              placeholder="e.g. Diwali sweets are here"
              className="w-full px-3.5 py-2.5 bg-slate-50 border border-slate-300 rounded-xl text-slate-900 font-medium"
            />
            <p className="mt-1 text-right text-xs text-slate-400">
              {trimmedTitle.length}/{TITLE_MAX}
            </p>
          </div>
          <div>
            <label htmlFor="bc-body" className="block text-sm font-semibold text-slate-700 mb-1">
              Message
            </label>
            <textarea
              id="bc-body"
              value={body}
              rows={4}
              maxLength={BODY_MAX}
              onChange={(e) => {
                setBody(e.target.value);
                setConfirming(false);
              }}
              placeholder="e.g. Fresh kaju katli and laddoos in store today. Order before 6 PM for same-day delivery."
              className="w-full px-3.5 py-2.5 bg-slate-50 border border-slate-300 rounded-xl text-slate-900 text-sm"
            />
            <p className="mt-1 text-right text-xs text-slate-400">
              {trimmedBody.length}/{BODY_MAX}
            </p>
          </div>

          {!confirming ? (
            <button
              onClick={() => setConfirming(true)}
              disabled={!valid}
              className="btn-primary w-full gap-2"
            >
              <Send className="h-4 w-4" aria-hidden="true" /> Review and send
            </button>
          ) : (
            <div className="space-y-3 rounded-xl border border-primary-200 bg-primary-50 p-4">
              <p className="text-sm text-slate-800">
                Send this to <strong>{devices}</strong> customer{" "}
                {devices === 1 ? "device" : "devices"}? It cannot be taken back.
              </p>
              <div className="flex gap-2">
                <button onClick={send} disabled={sending} className="btn-primary flex-1">
                  {sending ? "Sending…" : "Yes, send now"}
                </button>
                <button
                  onClick={() => setConfirming(false)}
                  disabled={sending}
                  className="flex-1 rounded-xl border border-slate-300 bg-white px-4 py-2.5 text-sm font-semibold text-slate-700 hover:bg-slate-50"
                >
                  Keep editing
                </button>
              </div>
            </div>
          )}
          <p className="text-xs text-slate-500">
            Reaches phones where a customer has signed in to the app and allowed notifications. One
            announcement every 2 minutes at most.
          </p>
        </section>

        <section className="card-base space-y-3" aria-labelledby="preview-heading">
          <h2 id="preview-heading" className="text-base font-bold text-slate-900">
            Preview
          </h2>
          <div className="rounded-2xl bg-slate-800 p-4 text-white">
            <div className="rounded-xl bg-white p-3 text-slate-900 shadow-none">
              <p className="text-[11px] font-semibold text-primary-700">
                Balaji Provision Store · now
              </p>
              <p className="mt-0.5 text-sm font-bold break-words">{trimmedTitle || "Your title"}</p>
              <p className="text-sm text-slate-700 break-words">
                {trimmedBody || "Your message appears here."}
              </p>
            </div>
          </div>
        </section>
      </div>

      <section className="w-full bg-white rounded-2xl border border-slate-200 overflow-hidden shadow-sm">
        <h2 className="px-5 py-4 text-base font-bold text-slate-900 border-b border-slate-200">
          Sent announcements
        </h2>
        {items.length === 0 ? (
          <p className="p-8 text-center text-sm text-slate-400">Nothing sent yet.</p>
        ) : (
          <ul className="divide-y divide-slate-200">
            {items.map((item) => (
              <li
                key={item.id}
                className="flex flex-col gap-1 px-5 py-4 sm:flex-row sm:items-start"
              >
                <div className="flex-1 min-w-0">
                  <p className="font-bold text-slate-900 break-words">{item.title}</p>
                  <p className="text-sm text-slate-600 break-words">{item.body}</p>
                  <p className="mt-1 text-xs text-slate-400">
                    {formatDateTime(item.created_at)} · {item.device_count} devices
                  </p>
                </div>
                <span
                  className={`self-start rounded-full px-3 py-1 text-xs font-bold ${STATUS[item.status]?.tone ?? ""}`}
                >
                  {STATUS[item.status]?.label ?? item.status}
                </span>
              </li>
            ))}
          </ul>
        )}
      </section>
      <Toaster position="top-right" />
    </div>
  );
}
