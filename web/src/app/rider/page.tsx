"use client";

import { useCallback, useEffect, useState } from "react";
import { createClient } from "@/lib/supabase";
import { formatRelativeTime } from "@/lib/format";
import { formatRupees } from "@/lib/money";
import { cn } from "@/lib/utils";
import { MapPin, AlertCircle, CheckCircle, Truck, Clock, RefreshCw } from "lucide-react";
import { Toaster, toast } from "sonner";
import ContactLinks from "@/components/ContactLinks";
import PageSkeleton from "@/components/Skeleton";
import { type AddressSnapshot, addressText } from "@/lib/contact";
import { orderStatusLabel, orderStatusTone } from "@/lib/order-status";

type Order = {
  id: string;
  public_order_number: string;
  address_snapshot: AddressSnapshot | null;
  payment_method: string;
  cod_collected_paise: number | null;
  grand_total_paise: number;
  status: string;
  customer_note: string;
  created_at: string;
  items: Array<{
    id: string;
    name: string;
    qty: number;
    display_qty: string;
    unit: string;
    quantity_type: string;
    unitPrice: number;
    total: number;
  }>;
};

export default function RiderPage() {
  const [orders, setOrders] = useState<Order[]>([]);
  const [loading, setLoading] = useState(true);
  const [refreshing, setRefreshing] = useState(false);
  const [error, setError] = useState<string | null>(null);

  const supabase = createClient();

  const fetchOrders = useCallback(async () => {
    try {
      const { data, error } = await supabase.rpc("get_rider_orders");
      if (error) throw error;
      setOrders((data as Order[]) || []);
      setError(null);
    } catch (err) {
      setError(err instanceof Error ? err.message : "Failed to load deliveries");
    } finally {
      setLoading(false);
      setRefreshing(false);
    }
  }, [supabase]);

  useEffect(() => {
    fetchOrders();
    const interval = setInterval(fetchOrders, 15000);
    return () => clearInterval(interval);
  }, [fetchOrders]);

  const handleStatusUpdate = async (orderId: string, newStatus: string, note?: string) => {
    const { data, error } = await supabase.rpc("rider_update_status", {
      p_order_id: orderId,
      p_to_status: newStatus,
      p_note: note || null,
    });
    if (error) throw error;
    if (data?.error) throw new Error(data.message || data.error);
    toast.success(`Order marked ${newStatus.replace(/_/g, " ")}`);
    await fetchOrders();
  };

  const handleRefresh = () => {
    setRefreshing(true);
    fetchOrders();
  };

  if (loading) {
    return (
      <div className="p-4">
        <PageSkeleton rows={3} />
      </div>
    );
  }

  if (error && orders.length === 0) {
    return (
      <div className="flex items-center justify-center h-screen">
        <div className="text-center">
          <AlertCircle className="h-12 w-12 text-red-500 mx-auto mb-4" />
          <p className="text-red-600">{error}</p>
          <button
            onClick={fetchOrders}
            className="mt-4 px-4 py-2 bg-primary-600 text-white rounded-lg"
          >
            Retry
          </button>
        </div>
      </div>
    );
  }

  return (
    <div className="min-h-screen bg-white">
      {/* Header */}
      <header className="sticky top-0 z-40 bg-white border-b border-gray-200">
        <div className="flex items-center justify-between h-16 px-4">
          <h1 className="text-xl font-bold text-gray-900">Rider Dashboard</h1>
          <button
            onClick={handleRefresh}
            disabled={refreshing}
            aria-label="Refresh assigned deliveries"
            className="p-2 text-gray-500 hover:text-gray-700"
          >
            <RefreshCw className={cn("h-5 w-5", refreshing && "animate-spin")} />
          </button>
        </div>
      </header>

      {/* Orders List */}
      <main className="p-4 space-y-4">
        {error && orders.length > 0 && (
          <div
            role="alert"
            className="flex items-center justify-between rounded-lg border border-red-200 bg-red-50 px-4 py-3 text-sm text-red-700"
          >
            <span>{error}</span>
            <button onClick={fetchOrders} className="font-medium underline">
              Retry
            </button>
          </div>
        )}
        {orders.length === 0 ? (
          <div className="text-center py-12">
            <Truck className="h-12 w-12 text-gray-400 mx-auto mb-4" />
            <p className="text-gray-500">No assigned deliveries</p>
            <p className="text-sm text-gray-400 mt-1">Orders will appear here when assigned</p>
          </div>
        ) : (
          <div className="space-y-4">
            {orders.map((order) => (
              <OrderCard key={order.id} order={order} onStatusUpdate={handleStatusUpdate} />
            ))}
          </div>
        )}
      </main>

      <Toaster position="top-right" />
    </div>
  );
}

function OrderCard({
  order,
  onStatusUpdate,
}: {
  order: Order;
  onStatusUpdate: (id: string, status: string, note?: string) => Promise<void>;
}) {
  const [updating, setUpdating] = useState<string | null>(null);

  const statusIcons: Record<string, React.ReactNode> = {
    ready_for_dispatch: <Truck className="h-3.5 w-3.5" />,
    out_for_delivery: <Truck className="h-3.5 w-3.5" />,
    delivered: <CheckCircle className="h-3.5 w-3.5" />,
    delivery_failed: <AlertCircle className="h-3.5 w-3.5" />,
  };

  const runAction = async (status: string) => {
    let note: string | undefined;
    if (status === "delivery_failed") {
      const input = window.prompt("Reason for delivery failure (required)");
      if (!input || !input.trim()) {
        toast.error("A reason is required for a failed delivery");
        return;
      }
      note = input.trim();
    }
    setUpdating(status);
    try {
      await onStatusUpdate(order.id, status, note);
    } catch (err) {
      toast.error(err instanceof Error ? err.message : "Failed to update order");
    } finally {
      setUpdating(null);
    }
  };

  const getNextActions = (status: string) => {
    switch (status) {
      case "ready_for_dispatch":
        return [{ status: "out_for_delivery", label: "Start Delivery", color: "bg-orange-600" }];
      case "out_for_delivery":
        return [
          { status: "delivered", label: "Mark Delivered", color: "bg-green-600" },
          { status: "delivery_failed", label: "Delivery Failed", color: "bg-red-600" },
        ];
      default:
        return [];
    }
  };

  return (
    <div className="bg-white rounded-lg border border-gray-200 overflow-hidden">
      {/* Header */}
      <div className="p-4 border-b border-gray-100">
        <div className="flex items-center justify-between">
          <div>
            <div className="flex items-center gap-2">
              <span className="font-bold text-gray-900">#{order.public_order_number}</span>
              <span
                className={cn(
                  "inline-flex items-center px-2 py-1 text-xs font-medium rounded-full",
                  orderStatusTone(order.status),
                )}
              >
                {statusIcons[order.status]}
                {orderStatusLabel(order.status)}
              </span>
            </div>
            <p className="text-sm text-gray-500 mt-1">
              {formatRelativeTime(order.created_at)} • {formatRupees(order.grand_total_paise)}
            </p>
          </div>
          <div className="flex items-center gap-2">
            {order.payment_method === "cod" && order.cod_collected_paise !== null && (
              <span className="px-2 py-1 text-xs font-medium rounded-full bg-yellow-100 text-yellow-800">
                COD: {formatRupees(order.cod_collected_paise)}
              </span>
            )}
          </div>
        </div>

        {/* Customer Info */}
        <div className="p-4 border-b border-gray-100">
          <div className="flex items-start gap-3">
            <MapPin className="h-5 w-5 text-gray-400 mt-0.5" />
            <div className="flex-1">
              <p className="font-medium text-gray-900">
                {order.address_snapshot?.recipient_name || "Customer"}
              </p>
              <p className="text-sm text-gray-500">{order.address_snapshot?.phone}</p>
              <p className="text-sm text-gray-600 mt-1">{addressText(order.address_snapshot)}</p>
              <ContactLinks address={order.address_snapshot} />
            </div>
          </div>
        </div>

        {/* Items */}
        <div className="px-4 py-3 border-b border-gray-100">
          <p className="font-medium text-gray-900 mb-2">Items</p>
          <div className="space-y-2">
            {order.items?.map((item) => (
              <div key={item.id} className="flex items-center justify-between text-sm">
                <div className="flex-1">
                  <p className="font-medium">{item.name}</p>
                  <p className="text-gray-500">
                    {item.display_qty || `${item.qty} ${item.unit}`} @{" "}
                    {formatRupees(item.unitPrice)}
                  </p>
                </div>
                <span className="font-medium">{formatRupees(item.total)}</span>
              </div>
            ))}
          </div>
        </div>

        {/* COD Amount */}
        {order.payment_method === "cod" && (
          <div className="px-4 py-3 bg-gray-50 border-b border-gray-100">
            <div className="flex items-center justify-between">
              <span className="font-medium text-gray-900">
                {order.status === "delivered" ? "COD Collected" : "COD to Collect"}
              </span>
              <span className="text-lg font-bold text-green-700">
                {formatRupees(
                  order.status === "delivered"
                    ? (order.cod_collected_paise ?? order.grand_total_paise)
                    : order.grand_total_paise,
                )}
              </span>
            </div>
          </div>
        )}

        {/* Customer Note */}
        {order.customer_note && (
          <div className="px-4 py-3 bg-blue-50 border-b border-gray-100">
            <p className="font-medium text-blue-900 mb-1">Customer Note</p>
            <p className="text-sm text-blue-800">{order.customer_note}</p>
          </div>
        )}

        {/* Actions */}
        <div className="p-4 space-y-2">
          {getNextActions(order.status).map((action) => (
            <button
              key={action.status}
              onClick={() => runAction(action.status)}
              disabled={updating !== null}
              className={cn(
                "w-full py-2.5 px-4 rounded-lg font-medium transition-colors",
                action.color,
                "text-white hover:opacity-90 disabled:opacity-50",
              )}
            >
              {updating === action.status ? "Updating..." : action.label}
            </button>
          ))}
        </div>
      </div>
    </div>
  );
}
