// Order status names, order and colours. Mirrors the Android apps: keep the labels and
// sequence in step with ui/manager/OrdersTab.kt and ui/orders/OrdersScreen.kt.

export const ORDER_STATUSES = [
  "pending_review",
  "accepted",
  "preparing",
  "ready_for_dispatch",
  "out_for_delivery",
  "delivered",
  "cancelled",
  "rejected",
  "delivery_failed",
] as const;

const LABELS: Record<string, string> = {
  pending_review: "Pending review",
  accepted: "Accepted",
  preparing: "Preparing",
  ready_for_dispatch: "Ready for dispatch",
  out_for_delivery: "Out for delivery",
  delivered: "Delivered",
  cancelled: "Cancelled",
  rejected: "Rejected",
  delivery_failed: "Delivery failed",
};

export function orderStatusLabel(status: string): string {
  if (LABELS[status]) return LABELS[status];
  const words = status.replace(/_/g, " ");
  return words.charAt(0).toUpperCase() + words.slice(1);
}

const WAITING = "bg-amber-100 text-amber-900 border-amber-300";
const IN_PROGRESS = "bg-blue-100 text-blue-800 border-blue-300";
const GOOD = "bg-green-100 text-green-800 border-green-300";
const STOPPED = "bg-red-100 text-red-800 border-red-300";

const TONES: Record<string, string> = {
  pending_review: WAITING,
  accepted: IN_PROGRESS,
  preparing: IN_PROGRESS,
  ready_for_dispatch: IN_PROGRESS,
  out_for_delivery: GOOD,
  delivered: GOOD,
  cancelled: STOPPED,
  rejected: STOPPED,
  delivery_failed: STOPPED,
};

export function orderStatusTone(status: string): string {
  return TONES[status] ?? "bg-slate-100 text-slate-800 border-slate-300";
}
