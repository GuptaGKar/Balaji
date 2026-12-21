"use client";

import React, { useCallback, useEffect, useRef, useState } from "react";
import Link from "next/link";
import { createClient } from "@/lib/supabase";
import { SafeImage } from "@/components/SafeImage";
import { formatGrams, formatRupees } from "@/lib/money";
import { formatDateTime } from "@/lib/format";
import { cn } from "@/lib/utils";
import {
  Loader2,
  Search,
  Eye,
  X,
  CheckCircle,
  Clock,
  Truck,
  Package,
  XCircle,
  RefreshCw,
  AlertTriangle,
  ReceiptText,
  Pencil,
  Plus,
  Minus,
  Trash2,
  Gift,
} from "lucide-react";
import { Toaster, toast } from "sonner";
import ContactLinks from "@/components/ContactLinks";
import PageSkeleton from "@/components/Skeleton";
import { type AddressSnapshot, addressText } from "@/lib/contact";
import { ORDER_STATUSES, orderStatusLabel, orderStatusTone } from "@/lib/order-status";

type OrderStatus =
  | "pending_review"
  | "accepted"
  | "preparing"
  | "ready_for_dispatch"
  | "out_for_delivery"
  | "delivered"
  | "rejected"
  | "cancelled"
  | "delivery_failed";

type Order = {
  id: string;
  public_order_number: string;
  status: OrderStatus;
  grand_total_paise: number;
  created_at: string;
  customer_id: string | null;
  payment_method: "cod" | "online";
  payment_status: string;
  cod_collected_paise: number | null;
  address_snapshot: AddressSnapshot | null;
  customer_note: string | null;
  image_path: string | null;
  item_subtotal_paise: number;
  discount_paise: number;
  delivery_fee_paise: number;
  tax_paise: number;
  coupon_code: string | null;
};

type OrderReview = { rating: number; comment: string | null };

function orderImageUrl(path: string): string {
  return `/api/order-media?${new URLSearchParams({ bucket: "order-images", path })}`;
}

function proofUrl(path: string): string {
  return `/api/order-media?${new URLSearchParams({ bucket: "order-proofs", path })}`;
}

type ProofStage = "dispatch" | "delivery";
type OrderProof = { kind: string; path: string };

type OrderBill = {
  id: string;
  bill_number: string;
  status: "ISSUED" | "VOID";
};

type OrderItem = {
  id: string;
  product_id: string | null;
  sku_snapshot: string;
  name_snapshot: string;
  quantity_type_snapshot: string;
  unit_label_snapshot: string;
  price_basis_qty_snapshot: number;
  qty_base: number;
  unit_price_paise: number;
  line_total_paise: number;
  is_free_item: boolean;
  removed_at: string | null;
  removed_reason: string | null;
};

type EditableProduct = {
  id: string;
  sku: string;
  name: string;
  quantity_type: string;
  unit_label: string;
  price_paise: number;
  price_basis_qty: number;
  step_qty: number;
  min_qty: number;
  max_qty: number | null;
  stock_qty: number;
  active: boolean;
  available: boolean;
};

const PRODUCT_RULE_SELECT =
  "id, sku, name, quantity_type, unit_label, price_paise, price_basis_qty, step_qty, min_qty, max_qty, stock_qty, active, available";

const statusLabel = orderStatusLabel;

function itemQuantity(item: OrderItem) {
  if (item.quantity_type_snapshot.toUpperCase() === "WEIGHTED") {
    return formatGrams(item.qty_base);
  }
  return `${item.qty_base} × ${item.unit_label_snapshot || "pack"}`;
}

function isWeightedProduct(product: EditableProduct): boolean {
  return product.quantity_type.toUpperCase() === "WEIGHTED";
}

function editableQtyLabel(product: EditableProduct, qty: number): string {
  if (isWeightedProduct(product)) return formatGrams(qty);
  return `${qty} × ${product.unit_label || "pack"}`;
}

function editablePriceLabel(product: EditableProduct): string {
  if (isWeightedProduct(product)) {
    const basis =
      product.price_basis_qty === 1000
        ? "kg"
        : product.price_basis_qty === 100
          ? "100 g"
          : `${product.price_basis_qty} g`;
    return `${formatRupees(product.price_paise)} / ${basis}`;
  }
  return `${formatRupees(product.price_paise)} / ${product.unit_label || "pack"}`;
}

function editStep(product: EditableProduct): number {
  return Math.max(Number(product.step_qty) || 1, 1);
}

function editMinQty(product: EditableProduct): number {
  const min = Math.max(1, Number(product.min_qty) || 1);
  if (!isWeightedProduct(product)) return min;
  const step = editStep(product);
  return step > 1 ? Math.ceil(min / step) * step : min;
}

/** Existing order quantities are still reserved in this order, so they add to the shelf cap. */
function editCap(product: EditableProduct, originalQty: number): number {
  const stockCap = Math.max(0, Number(product.stock_qty) || 0) + Math.max(0, originalQty);
  const ruleCap =
    product.max_qty === null || product.max_qty === undefined ? stockCap : Number(product.max_qty);
  const raw = Math.max(0, Math.min(stockCap, ruleCap));
  if (isWeightedProduct(product)) {
    const step = editStep(product);
    if (step > 1) return Math.floor(raw / step) * step;
  }
  return raw;
}

export default function OrdersPage() {
  const [orders, setOrders] = useState<Order[]>([]);
  const [loading, setLoading] = useState(true);
  const [loadError, setLoadError] = useState("");
  const [search, setSearch] = useState("");
  const [statusFilter, setStatusFilter] = useState<string>("all");
  const [selectedOrder, setSelectedOrder] = useState<Order | null>(null);
  const [orderItems, setOrderItems] = useState<OrderItem[]>([]);
  const [modalLoading, setModalLoading] = useState(false);
  const [orderBill, setOrderBill] = useState<OrderBill | null>(null);
  const [issuingBill, setIssuingBill] = useState(false);
  const [updatingId, setUpdatingId] = useState<string | null>(null);
  const [removingItemId, setRemovingItemId] = useState<string | null>(null);
  const [reviews, setReviews] = useState<Record<string, OrderReview>>({});
  const [proofs, setProofs] = useState<Partial<Record<ProofStage, OrderProof>>>({});
  const [proofUploading, setProofUploading] = useState<ProofStage | null>(null);
  const [proofError, setProofError] = useState("");

  // Pending-review item editor state.
  const [editMode, setEditMode] = useState(false);
  const [editLoading, setEditLoading] = useState(false);
  const [editSaving, setEditSaving] = useState(false);
  const [editError, setEditError] = useState("");
  const [editQuantities, setEditQuantities] = useState<Record<string, number>>({});
  const [editOriginal, setEditOriginal] = useState<Record<string, number>>({});
  const [editRules, setEditRules] = useState<Record<string, EditableProduct>>({});
  const [editCatalogue, setEditCatalogue] = useState<EditableProduct[]>([]);
  const [editAddSearch, setEditAddSearch] = useState("");
  const [editReason, setEditReason] = useState("");

  const supabase = createClient();

  const resetEditState = () => {
    setEditMode(false);
    setEditLoading(false);
    setEditSaving(false);
    setEditError("");
    setEditQuantities({});
    setEditOriginal({});
    setEditRules({});
    setEditCatalogue([]);
    setEditAddSearch("");
    setEditReason("");
  };

  const closeOrderModal = () => {
    setSelectedOrder(null);
    resetEditState();
  };

  const fetchOrders = useCallback(async () => {
    setLoadError("");
    let query = supabase
      .from("orders")
      .select(
        "id, public_order_number, status, grand_total_paise, created_at, customer_id, payment_method, payment_status, cod_collected_paise, address_snapshot, customer_note, image_path, item_subtotal_paise, discount_paise, delivery_fee_paise, tax_paise, coupon_code",
      )
      .order("created_at", { ascending: false })
      .limit(500);
    if (statusFilter !== "all") query = query.eq("status", statusFilter);
    const { data, error } = await query;
    if (error) {
      setLoadError(error.message);
      setLoading(false);
      return;
    }
    const loaded = (data as Order[]) || [];
    setOrders(loaded);

    // Reviews are one row per delivered order; fetch them for the visible page only.
    const ids = loaded.map((order) => order.id);
    if (ids.length > 0) {
      const { data: reviewRows } = await supabase
        .from("order_reviews")
        .select("order_id, rating, comment")
        .in("order_id", ids);
      const next: Record<string, OrderReview> = {};
      (
        (reviewRows as { order_id: string; rating: number; comment: string | null }[] | null) || []
      ).forEach((row) => {
        next[row.order_id] = { rating: row.rating, comment: row.comment };
      });
      setReviews(next);
    } else {
      setReviews({});
    }
    setLoading(false);
  }, [statusFilter, supabase]);

  // Proof for the order that is open in the modal.
  useEffect(() => {
    const orderId = selectedOrder?.id;
    if (!orderId) {
      setProofs({});
      setProofError("");
      return;
    }
    supabase
      .from("order_proofs")
      .select("stage, kind, path")
      .eq("order_id", orderId)
      .then(({ data }) => {
        const next: Partial<Record<ProofStage, OrderProof>> = {};
        ((data as { stage: ProofStage; kind: string; path: string }[] | null) || []).forEach(
          (row) => {
            next[row.stage] = { kind: row.kind, path: row.path };
          },
        );
        setProofs(next);
      });
    // eslint-disable-next-line react-hooks/exhaustive-deps -- supabase is recreated per render
  }, [selectedOrder?.id]);

  const uploadOrderProof = async (stage: ProofStage, file: File) => {
    if (!selectedOrder) return;
    setProofError("");
    if (file.size > 50 * 1024 * 1024) {
      setProofError("The proof file must be 50 MB or smaller.");
      return;
    }
    const { data: userData } = await supabase.auth.getUser();
    const uid = userData.user?.id;
    if (!uid) {
      setProofError("Your session expired. Sign in again.");
      return;
    }
    const mime = file.type || "application/octet-stream";
    const kind = mime.startsWith("video/") ? "video" : "image";
    const extension = file.name.includes(".")
      ? file.name.split(".").pop()!.toLowerCase()
      : kind === "video"
        ? "mp4"
        : "jpg";
    const path = `${uid}/proof/${crypto.randomUUID()}.${extension}`;

    setProofUploading(stage);
    const { error: uploadError } = await supabase.storage
      .from("order-proofs")
      .upload(path, file, { contentType: mime, upsert: true });
    if (uploadError) {
      setProofUploading(null);
      setProofError(uploadError.message);
      return;
    }

    const { data, error } = await supabase.rpc("attach_order_proof", {
      p_order_id: selectedOrder.id,
      p_stage: stage,
      p_kind: kind,
      p_path: path,
    });
    setProofUploading(null);
    if (error) {
      setProofError(error.message);
      return;
    }
    const result = data as { error?: string; message?: string } | null;
    if (result?.error) {
      setProofError(result.message || result.error);
      return;
    }
    setProofs((prev) => ({ ...prev, [stage]: { kind, path } }));
  };

  const fetchOrdersRef = useRef(fetchOrders);
  useEffect(() => {
    fetchOrdersRef.current = fetchOrders;
  }, [fetchOrders]);

  useEffect(() => {
    fetchOrders();
  }, [fetchOrders]);

  useEffect(() => {
    const channel = supabase
      .channel("orders_channel")
      .on("postgres_changes", { event: "*", schema: "public", table: "orders" }, () => {
        fetchOrdersRef.current();
      })
      .subscribe();

    return () => {
      supabase.removeChannel(channel);
    };
  }, [supabase]);

  const loadOrderDetails = async (orderId: string) => {
    const { data, error } = await supabase
      .from("order_items")
      .select(
        "id, product_id, sku_snapshot, name_snapshot, quantity_type_snapshot, unit_label_snapshot, price_basis_qty_snapshot, qty_base, unit_price_paise, line_total_paise, is_free_item, removed_at, removed_reason",
      )
      .eq("order_id", orderId)
      .limit(200);
    if (error) {
      toast.error("Failed to load order items");
    } else {
      setOrderItems((data as OrderItem[]) || []);
    }

    const { data: billData } = await supabase
      .from("bills")
      .select("id, bill_number, status")
      .eq("order_id", orderId)
      .maybeSingle();
    setOrderBill((billData as OrderBill | null) ?? null);
  };

  const fetchOrderDetails = async (order: Order) => {
    setSelectedOrder(order);
    setOrderItems([]);
    setOrderBill(null);
    resetEditState();
    setModalLoading(true);
    await loadOrderDetails(order.id);
    setModalLoading(false);
  };

  const startEditingOrder = async (order: Order) => {
    setEditMode(true);
    setEditLoading(true);
    setEditSaving(false);
    setEditError("");
    setEditQuantities({});
    setEditOriginal({});
    setEditRules({});
    setEditCatalogue([]);
    setEditAddSearch("");
    setEditReason("");

    try {
      const activeItems = orderItems.filter(
        (item) => !item.removed_at && !item.is_free_item && Boolean(item.product_id),
      );
      const productIds = Array.from(new Set(activeItems.map((item) => item.product_id as string)));

      const [rulesRes, catalogueRes] = await Promise.all([
        productIds.length > 0
          ? supabase.from("products").select(PRODUCT_RULE_SELECT).in("id", productIds)
          : Promise.resolve({ data: [] as EditableProduct[], error: null }),
        supabase
          .from("products")
          .select(PRODUCT_RULE_SELECT)
          .eq("active", true)
          .order("name")
          .limit(500),
      ]);
      if (rulesRes.error) throw rulesRes.error;
      if (catalogueRes.error) throw catalogueRes.error;

      const ruleRows = (rulesRes.data as EditableProduct[] | null) ?? [];
      const catalogueRows = (catalogueRes.data as EditableProduct[] | null) ?? [];

      const rules: Record<string, EditableProduct> = {};
      catalogueRows.forEach((product) => {
        rules[product.id] = product;
      });
      ruleRows.forEach((product) => {
        rules[product.id] = product;
      });

      const nextQuantities: Record<string, number> = {};
      const nextOriginal: Record<string, number> = {};
      activeItems.forEach((item) => {
        const productId = item.product_id as string;
        nextOriginal[productId] = (nextOriginal[productId] ?? 0) + Number(item.qty_base);
        const product = rules[productId];
        if (product && product.active && product.available) {
          nextQuantities[productId] = (nextQuantities[productId] ?? 0) + Number(item.qty_base);
        }
      });

      const catalogueMap = new Map<string, EditableProduct>();
      catalogueRows.forEach((product) => catalogueMap.set(product.id, product));
      ruleRows.forEach((product) => catalogueMap.set(product.id, product));
      const catalogue = Array.from(catalogueMap.values()).filter((product) => {
        if (!product.active || !product.available) return false;
        const min = editMinQty(product);
        return editCap(product, 0) >= min;
      });

      setEditRules(rules);
      setEditCatalogue(catalogue);
      setEditQuantities(nextQuantities);
      setEditOriginal(nextOriginal);
    } catch (err: unknown) {
      setEditError(
        err instanceof Error ? err.message : "Could not load product details for editing",
      );
    } finally {
      setEditLoading(false);
    }
  };

  const setEditQty = (productId: string, qty: number) => {
    setEditError("");
    setEditQuantities((current) => ({ ...current, [productId]: qty }));
  };

  const incrementEditItem = (productId: string) => {
    const product = editRules[productId];
    const qty = editQuantities[productId];
    if (!product || qty === undefined) return;
    const cap = editCap(product, editOriginal[productId] ?? 0);
    const step = editStep(product);
    const next = Math.min(cap, qty + step);
    if (next > qty && next >= editMinQty(product)) setEditQty(productId, next);
  };

  const decrementEditItem = (productId: string) => {
    const product = editRules[productId];
    const qty = editQuantities[productId];
    if (!product || qty === undefined) return;
    const min = editMinQty(product);
    if (qty <= min) return;
    const step = editStep(product);
    const next = Math.max(min, qty - step);
    if (next < qty) setEditQty(productId, next);
  };

  const removeEditItem = (productId: string) => {
    setEditError("");
    setEditQuantities((current) => {
      const next = { ...current };
      delete next[productId];
      return next;
    });
  };

  const addEditItem = (product: EditableProduct) => {
    setEditError("");
    setEditQuantities((current) => ({
      ...current,
      [product.id]: editMinQty(product),
    }));
    // Keep an existing line's reserved quantity when it is removed and re-added;
    // only genuinely new products start from zero.
    setEditOriginal((current) => ({ ...current, [product.id]: current[product.id] ?? 0 }));
    setEditAddSearch("");
  };

  const saveOrderEdit = async (order: Order) => {
    if (editSaving) return;
    setEditError("");
    const items = Object.entries(editQuantities)
      .filter(([, qty]) => qty > 0)
      .map(([product_id, qty_base]) => ({ product_id, qty_base: Math.round(qty_base) }));

    if (items.length === 0) {
      setEditError("Add at least one item before saving the order.");
      return;
    }

    for (const item of items) {
      const product = editRules[item.product_id];
      if (!product) {
        setEditError("One selected item is no longer available. Remove it and try again.");
        return;
      }
      if (!product.active || !product.available) {
        setEditError(`${product.name} is no longer available. Remove it and try again.`);
        return;
      }
      const min = editMinQty(product);
      const cap = editCap(product, editOriginal[item.product_id] ?? 0);
      if (item.qty_base < min || item.qty_base > cap) {
        setEditError(`${product.name}: quantity is outside the allowed range.`);
        return;
      }
      const step = editStep(product);
      if (step > 1 && item.qty_base % step !== 0) {
        setEditError(`${product.name}: quantity must be in steps of ${step}.`);
        return;
      }
    }

    setEditSaving(true);
    try {
      const { data, error } = await supabase.rpc("modify_order_items", {
        p_order_id: order.id,
        p_items: items,
        p_reason: editReason.trim() || "Modified by store staff",
      });
      if (error) throw error;
      const result = data as {
        error?: string;
        message?: string;
        warning?: string | null;
        item_subtotal_paise?: number;
        discount_paise?: number;
        delivery_fee_paise?: number;
        tax_paise?: number;
        grand_total_paise?: number;
        coupon_code?: string | null;
        payment_status?: string;
      } | null;
      if (result?.error) throw new Error(result.message || result.error);

      toast.success("Order items updated");
      if (result?.warning) toast.warning(result.warning);

      setSelectedOrder((current) =>
        current && current.id === order.id
          ? {
              ...current,
              item_subtotal_paise: Number(
                result?.item_subtotal_paise ?? current.item_subtotal_paise,
              ),
              discount_paise: Number(result?.discount_paise ?? current.discount_paise ?? 0),
              delivery_fee_paise: Number(result?.delivery_fee_paise ?? current.delivery_fee_paise),
              tax_paise: Number(result?.tax_paise ?? current.tax_paise ?? 0),
              grand_total_paise: Number(result?.grand_total_paise ?? current.grand_total_paise),
              coupon_code:
                result?.coupon_code === undefined ? current.coupon_code : result.coupon_code,
              payment_status: String(result?.payment_status ?? current.payment_status),
            }
          : current,
      );
      resetEditState();
      await Promise.all([loadOrderDetails(order.id), fetchOrders()]);
    } catch (err: unknown) {
      setEditError(err instanceof Error ? err.message : "Could not update the order items");
    } finally {
      setEditSaving(false);
    }
  };

  const issueBill = async (order: Order) => {
    setIssuingBill(true);
    try {
      const { data, error } = await supabase.rpc("issue_bill_for_order", {
        p_order_id: order.id,
      });
      if (error) throw error;
      if (data?.error) throw new Error(data.message || data.error);
      const bill = data?.bill as OrderBill | undefined;
      if (bill) setOrderBill({ id: bill.id, bill_number: bill.bill_number, status: bill.status });
      toast.success(`Bill ${bill?.bill_number ?? ""} generated`);
    } catch (err) {
      toast.error(err instanceof Error ? err.message : "Could not generate the bill");
    } finally {
      setIssuingBill(false);
    }
  };

  const updateOrderStatus = async (order: Order, newStatus: OrderStatus) => {
    let reason: string | null = null;
    if (newStatus === "rejected" || newStatus === "cancelled" || newStatus === "delivery_failed") {
      const input = window.prompt(
        `Reason for marking this order ${statusLabel(newStatus).toLowerCase()} (required)`,
      );
      if (!input || !input.trim()) {
        toast.error("A reason is required for this status change");
        return;
      }
      reason = input.trim();
    }

    setUpdatingId(order.id);
    try {
      const { data, error } = await supabase.rpc("transition_order", {
        p_order_id: order.id,
        p_to_status: newStatus,
        p_reason: reason,
      });
      if (error) throw error;
      if (data?.error) throw new Error(data.message || data.error);

      toast.success(
        `Order #${order.public_order_number} → ${statusLabel(newStatus).toLowerCase()}`,
      );
      setSelectedOrder((current) =>
        current && current.id === order.id ? { ...current, status: newStatus } : current,
      );
      if (newStatus !== "pending_review") resetEditState();
      await fetchOrders();
    } catch (err) {
      toast.error(err instanceof Error ? err.message : "Failed to update status");
    } finally {
      setUpdatingId(null);
    }
  };

  const removeUnavailableItem = async (order: Order, item: OrderItem) => {
    const reason = window.prompt(
      `Why is "${item.name_snapshot}" unavailable? The customer will see the updated bill.`,
    );
    if (!reason || !reason.trim()) {
      toast.error("A reason is required to remove an item");
      return;
    }

    setRemovingItemId(item.id);
    try {
      const { data, error } = await supabase.rpc("remove_order_item", {
        p_order_id: order.id,
        p_item_id: item.id,
        p_reason: reason.trim(),
      });
      if (error) throw error;
      if (data?.error) throw new Error(data.message || data.error);

      const cancelled = data?.order_cancelled === true;
      const couponRemoved = data?.coupon_removed === true;
      toast.success(
        cancelled
          ? "Item removed. No items remain, so the order was cancelled."
          : couponRemoved
            ? "Item removed. The order no longer qualifies for its coupon, so the coupon was taken off and returned to the customer. Tell them the new total."
            : "Item marked unavailable and the customer bill was recalculated",
      );

      setOrderItems((current) =>
        current.map((row) =>
          row.id === item.id
            ? { ...row, removed_at: new Date().toISOString(), removed_reason: reason.trim() }
            : row,
        ),
      );
      setSelectedOrder((current) =>
        current && current.id === order.id
          ? {
              ...current,
              status: cancelled ? "cancelled" : current.status,
              item_subtotal_paise: Number(data?.item_subtotal_paise ?? current.item_subtotal_paise),
              delivery_fee_paise: Number(data?.delivery_fee_paise ?? current.delivery_fee_paise),
              grand_total_paise: Number(data?.grand_total_paise ?? current.grand_total_paise),
              discount_paise: Number(data?.discount_paise ?? current.discount_paise),
              coupon_code: data?.coupon_removed === true ? null : current.coupon_code,
              payment_status: String(data?.payment_status ?? current.payment_status),
            }
          : current,
      );
      await fetchOrders();
    } catch (err) {
      toast.error(err instanceof Error ? err.message : "Failed to remove item");
    } finally {
      setRemovingItemId(null);
    }
  };

  const filteredOrders = orders.filter((o) => {
    const term = search.toLowerCase();
    const orderNo = (o.public_order_number || "").toLowerCase();
    const recipient = (o.address_snapshot?.recipient_name || "").toLowerCase();
    const phone = (o.address_snapshot?.phone || "").toLowerCase();
    return orderNo.includes(term) || recipient.includes(term) || phone.includes(term);
  });

  const getStatusBadge = (status: string) => {
    const icons: Record<string, React.ReactNode> = {
      pending_review: <Clock className="h-3.5 w-3.5" />,
      accepted: <CheckCircle className="h-3.5 w-3.5" />,
      preparing: <Package className="h-3.5 w-3.5" />,
      ready_for_dispatch: <Package className="h-3.5 w-3.5" />,
      out_for_delivery: <Truck className="h-3.5 w-3.5" />,
      delivered: <CheckCircle className="h-3.5 w-3.5" />,
      cancelled: <XCircle className="h-3.5 w-3.5" />,
      rejected: <XCircle className="h-3.5 w-3.5" />,
      delivery_failed: <AlertTriangle className="h-3.5 w-3.5" />,
    };
    return (
      <span
        className={cn(
          "inline-flex items-center gap-1.5 px-3 py-1 text-xs font-bold rounded-full border",
          orderStatusTone(status),
        )}
      >
        {icons[status] ?? <Clock className="h-3.5 w-3.5" />}
        {orderStatusLabel(status)}
      </span>
    );
  };

  const actionButton = (order: Order, status: OrderStatus, label: string, className: string) => (
    <button
      onClick={() => updateOrderStatus(order, status)}
      disabled={updatingId === order.id}
      className={cn(
        "px-3 py-1.5 text-white text-xs font-bold rounded-lg shadow-sm disabled:opacity-50",
        className,
      )}
    >
      {updatingId === order.id ? "Updating..." : label}
    </button>
  );

  const selectedEditLockedByBill = orderBill?.status === "ISSUED";
  const canEditSelectedOrder =
    selectedOrder != null &&
    selectedOrder.status === "pending_review" &&
    !selectedEditLockedByBill &&
    ["unpaid", "failed"].includes(selectedOrder.payment_status);
  const editFreeItems = orderItems.filter((item) => !item.removed_at && item.is_free_item);
  const editFreeItemProductIds = editFreeItems
    .map((item) => item.product_id)
    .filter((id): id is string => Boolean(id));
  const editActiveRegularItems = orderItems.filter(
    (item) => !item.removed_at && !item.is_free_item,
  );
  const editUnavailableItems = editMode
    ? editActiveRegularItems.filter((item) => {
        if (!item.product_id) return true;
        const product = editRules[item.product_id];
        return !product || !product.active || !product.available;
      })
    : [];
  const editRows = Object.entries(editQuantities)
    .map(([productId, qty]) => ({ product: editRules[productId], qty }))
    .filter((row): row is { product: EditableProduct; qty: number } => Boolean(row.product));
  const editAddTerm = editAddSearch.trim().toLowerCase();
  const editAddableProducts = editCatalogue.filter((product) => {
    if (editQuantities[product.id] !== undefined) return false;
    if (editFreeItemProductIds.includes(product.id)) return false;
    if (!editAddTerm) return true;
    return (
      product.name.toLowerCase().includes(editAddTerm) ||
      product.sku.toLowerCase().includes(editAddTerm)
    );
  });

  if (loading) {
    return (
      <div className="flex items-center justify-center h-64">
        <PageSkeleton />
      </div>
    );
  }

  return (
    <div className="w-full space-y-6 pb-12">
      <div className="flex flex-col sm:flex-row sm:items-center justify-between gap-4 bg-white p-5 rounded-2xl border border-slate-200 shadow-sm">
        <div>
          <h1 className="text-2xl font-extrabold text-slate-900 tracking-tight">
            Store Orders Queue
          </h1>
          <p className="text-xs font-medium text-slate-500 mt-0.5">
            Manage incoming mobile app orders and update delivery status
          </p>
        </div>

        <button
          onClick={fetchOrders}
          className="flex items-center gap-2 px-4 py-2 bg-slate-100 hover:bg-slate-200 text-slate-800 text-xs font-bold rounded-xl border border-slate-300 transition-all self-start sm:self-auto"
        >
          <RefreshCw className="h-4 w-4" /> Refresh Orders
        </button>
      </div>

      {loadError && (
        <div
          role="alert"
          className="flex items-center justify-between rounded-2xl border border-red-200 bg-red-50 px-5 py-4 text-sm font-medium text-red-700"
        >
          <span>{loadError}</span>
          <button onClick={fetchOrders} className="font-bold underline">
            Retry
          </button>
        </div>
      )}

      <div className="flex flex-col gap-3 bg-white p-4 rounded-2xl border border-slate-200 shadow-sm">
        <div className="relative w-full max-w-md">
          <Search className="absolute left-3.5 top-1/2 -translate-y-1/2 h-4 w-4 text-slate-400" />
          <input
            type="text"
            placeholder="Search by order #, recipient or phone..."
            value={search}
            onChange={(e) => setSearch(e.target.value)}
            aria-label="Search orders"
            className="w-full pl-10 pr-4 py-2 bg-slate-50 border border-slate-300 rounded-xl text-sm focus:outline-none focus:ring-2 focus:ring-primary-500"
          />
        </div>

        <div className="flex items-center gap-2 overflow-x-auto scrollbar-hide py-1">
          {["all", ...ORDER_STATUSES].map((st) => (
            <button
              key={st}
              onClick={() => setStatusFilter(st)}
              className={cn(
                "px-3.5 py-1.5 text-xs font-bold rounded-xl transition-all whitespace-nowrap",
                statusFilter === st
                  ? "bg-primary-600 text-white shadow-sm"
                  : "bg-slate-100 text-slate-600 hover:bg-slate-200",
              )}
            >
              {st === "all" ? "All Orders" : statusLabel(st)}
            </button>
          ))}
        </div>
      </div>

      <div className="w-full bg-white rounded-2xl border border-slate-200 overflow-hidden shadow-sm">
        <div className="overflow-x-auto w-full">
          <table className="w-full text-left border-collapse min-w-[800px]">
            <thead className="bg-slate-50 border-b border-slate-200 text-xs font-bold text-slate-500 uppercase tracking-wider">
              <tr>
                <th className="px-5 py-3.5">Order #</th>
                <th className="px-5 py-3.5">Recipient Details</th>
                <th className="px-5 py-3.5">Amount</th>
                <th className="px-5 py-3.5">Status</th>
                <th className="px-5 py-3.5">Date &amp; Time</th>
                <th className="px-5 py-3.5 text-right">Store Action</th>
              </tr>
            </thead>
            <tbody className="divide-y divide-slate-200 text-sm text-slate-700">
              {filteredOrders.map((o) => {
                const addr: AddressSnapshot = o.address_snapshot || {};
                return (
                  <tr key={o.id} className="hover:bg-slate-50/80 transition-colors">
                    <td className="px-5 py-4 font-extrabold text-slate-900 font-mono">
                      #{o.public_order_number}
                    </td>
                    <td className="px-5 py-4">
                      <p className="font-bold text-slate-900">
                        {addr.recipient_name || "Customer"}
                      </p>
                      <p className="text-xs text-slate-500">{addr.phone || "No phone"}</p>
                      <p className="text-xs text-slate-400 truncate max-w-[200px]">
                        {addressText(addr) || "Local Delivery"}
                      </p>
                    </td>
                    <td className="px-5 py-4 font-bold text-primary-700 text-base">
                      {formatRupees(o.grand_total_paise || 0)}
                      <span className="text-[11px] block font-normal text-slate-400">
                        {o.payment_method === "cod" ? "Cash on Delivery" : "Online (unpaid)"}
                      </span>
                    </td>
                    <td className="px-5 py-4">{getStatusBadge(o.status)}</td>
                    <td className="px-5 py-4 text-xs font-medium text-slate-500">
                      {formatDateTime(o.created_at)}
                    </td>
                    <td className="px-5 py-4 text-right">
                      <div className="flex items-center justify-end gap-2">
                        {o.status === "pending_review" &&
                          actionButton(
                            o,
                            "accepted",
                            "Accept Order",
                            "bg-primary-600 hover:bg-primary-700",
                          )}
                        {o.status === "pending_review" &&
                          actionButton(o, "rejected", "Reject", "bg-red-600 hover:bg-red-700")}
                        {o.status === "accepted" &&
                          actionButton(
                            o,
                            "preparing",
                            "Mark Preparing",
                            "bg-purple-600 hover:bg-purple-700",
                          )}
                        {o.status === "preparing" &&
                          actionButton(
                            o,
                            "ready_for_dispatch",
                            "Ready for Dispatch",
                            "bg-primary-600 hover:bg-primary-700",
                          )}
                        {o.status === "ready_for_dispatch" &&
                          actionButton(
                            o,
                            "out_for_delivery",
                            "Dispatch Delivery",
                            "bg-primary-600 hover:bg-primary-700",
                          )}
                        {o.status === "out_for_delivery" &&
                          actionButton(
                            o,
                            "delivered",
                            "Mark Delivered",
                            "bg-green-700 hover:bg-green-800",
                          )}
                        {o.status === "out_for_delivery" &&
                          actionButton(
                            o,
                            "delivery_failed",
                            "Delivery Failed",
                            "bg-red-600 hover:bg-red-700",
                          )}
                        {["pending_review", "accepted", "preparing", "ready_for_dispatch"].includes(
                          o.status,
                        ) &&
                          actionButton(o, "cancelled", "Cancel", "bg-slate-500 hover:bg-slate-600")}

                        <button
                          onClick={() => fetchOrderDetails(o)}
                          className="p-2 text-slate-500 hover:text-slate-900 hover:bg-slate-100 rounded-lg transition-colors"
                          title="View Details"
                          aria-label={`View order ${o.public_order_number}`}
                        >
                          <Eye className="h-4 w-4" />
                        </button>
                      </div>
                    </td>
                  </tr>
                );
              })}
            </tbody>
          </table>
        </div>

        {filteredOrders.length === 0 && (
          <div className="p-12 text-center text-slate-400 font-medium">
            No orders found in this queue.
          </div>
        )}
      </div>

      {selectedOrder && (
        <div
          className="fixed inset-0 z-50 flex items-center justify-center p-4 bg-slate-900/60 backdrop-blur-sm"
          role="dialog"
          aria-modal="true"
          aria-label={`Order ${selectedOrder.public_order_number} details`}
        >
          <div className="bg-white rounded-3xl border border-slate-200 max-w-2xl w-full p-6 shadow-2xl space-y-5 max-h-[90vh] overflow-y-auto">
            <div className="flex items-center justify-between border-b border-slate-100 pb-3">
              <div>
                <h3 className="text-lg font-extrabold text-slate-900">
                  Order #{selectedOrder.public_order_number}
                </h3>
                <p className="text-xs text-slate-400">
                  Placed on {formatDateTime(selectedOrder.created_at)}
                </p>
              </div>
              <button
                onClick={closeOrderModal}
                className="p-1.5 text-slate-400 hover:text-slate-600 rounded-lg hover:bg-slate-100"
                aria-label="Close order details"
              >
                <X className="h-5 w-5" />
              </button>
            </div>

            <div className="grid grid-cols-1 sm:grid-cols-2 gap-4 p-4 bg-slate-50 rounded-2xl border border-slate-200">
              <div>
                <p className="text-xs font-bold text-slate-400 uppercase">Customer Address</p>
                <p className="text-sm font-bold text-slate-900 mt-1">
                  {selectedOrder.address_snapshot?.recipient_name || "Customer"}
                </p>
                <p className="text-xs text-slate-600">
                  {selectedOrder.address_snapshot?.phone || "No phone"}
                </p>
                <p className="text-xs text-slate-500 mt-0.5">
                  {addressText(selectedOrder.address_snapshot) || "Local Delivery"}
                </p>
                <ContactLinks address={selectedOrder.address_snapshot} />
                {selectedOrder.customer_note && (
                  <p className="mt-2 text-xs text-slate-600">
                    <span className="font-bold">Note:</span> {selectedOrder.customer_note}
                  </p>
                )}
                {selectedOrder.image_path && (
                  <div className="mt-3">
                    <p className="text-xs font-bold text-slate-400 uppercase">Customer photo</p>
                    <a
                      href={orderImageUrl(selectedOrder.image_path)}
                      target="_blank"
                      rel="noreferrer"
                      className="mt-1 inline-block"
                    >
                      <SafeImage
                        src={orderImageUrl(selectedOrder.image_path)}
                        alt="Photo attached to this order"
                        className="h-20 w-28 rounded-lg border border-slate-200 object-cover"
                        fallback={<span className="text-xs text-slate-500">Photo unavailable</span>}
                      />
                    </a>
                  </div>
                )}
                {reviews[selectedOrder.id] && (
                  <p className="mt-3 text-xs text-slate-600">
                    <span className="font-bold">Review:</span> {reviews[selectedOrder.id].rating}/5
                    {reviews[selectedOrder.id].comment
                      ? ` — ${reviews[selectedOrder.id].comment}`
                      : ""}
                  </p>
                )}
              </div>

              <div>
                <p className="text-xs font-bold text-slate-400 uppercase">Current Order Status</p>
                <div className="mt-1">{getStatusBadge(selectedOrder.status)}</div>
                <p className="text-xs font-bold text-primary-700 mt-2">
                  Total: {formatRupees(selectedOrder.grand_total_paise || 0)}
                </p>
                <p className="text-xs text-slate-500 mt-1">
                  {selectedOrder.payment_method === "cod" ? "Cash on Delivery" : "Online payment"} ·{" "}
                  {selectedOrder.payment_status.replace(/_/g, " ")}
                </p>
                {selectedOrder.coupon_code && (
                  <p className="mt-1 text-xs text-primary-700">
                    Coupon: <span className="font-mono font-bold">{selectedOrder.coupon_code}</span>
                  </p>
                )}
              </div>
            </div>

            <div>
              <div className="flex flex-wrap items-center justify-between gap-2 mb-2">
                <h4 className="text-sm font-bold text-slate-900">Order Line Items</h4>
                <div className="flex flex-wrap items-center gap-2">
                  {orderItems.some((item) => item.removed_at) && (
                    <span className="text-[11px] font-bold text-red-700">
                      Customer bill updated after unavailable-item removal
                    </span>
                  )}
                  {selectedOrder.status === "pending_review" &&
                    !modalLoading &&
                    !editMode &&
                    (canEditSelectedOrder ? (
                      <button
                        type="button"
                        onClick={() => void startEditingOrder(selectedOrder)}
                        className="inline-flex items-center gap-1.5 rounded-xl border border-primary-200 bg-primary-50 px-3 py-1.5 text-xs font-bold text-primary-800 hover:bg-primary-100"
                      >
                        <Pencil className="h-3.5 w-3.5" /> Edit items
                      </button>
                    ) : selectedEditLockedByBill ? (
                      <span className="text-[11px] font-bold text-amber-700">
                        Items locked by issued bill
                      </span>
                    ) : !["unpaid", "failed"].includes(selectedOrder.payment_status) ? (
                      <span className="text-[11px] font-bold text-amber-700">
                        Items locked while payment is{" "}
                        {selectedOrder.payment_status.replace(/_/g, " ")}
                      </span>
                    ) : null)}
                </div>
              </div>
              {modalLoading ? (
                <div className="flex items-center justify-center py-6">
                  <Loader2 className="h-6 w-6 animate-spin text-primary-600" />
                </div>
              ) : orderItems.length === 0 ? (
                <p className="text-sm text-slate-500">No line items found for this order.</p>
              ) : (
                <div className="space-y-2 border border-slate-200 rounded-2xl p-3 bg-slate-50">
                  {orderItems.map((item) => {
                    const removed = item.removed_at != null;
                    const canRemove =
                      !removed &&
                      !item.is_free_item &&
                      ["pending_review", "accepted", "preparing"].includes(selectedOrder.status);
                    return (
                      <div
                        key={item.id}
                        className="flex items-center justify-between gap-3 py-2 border-b border-slate-200 last:border-none text-xs"
                      >
                        <div className="min-w-0">
                          <p
                            className={cn(
                              "flex flex-wrap items-center gap-1.5 font-bold text-slate-900",
                              removed && "line-through text-slate-400",
                            )}
                          >
                            {item.name_snapshot}
                            {item.is_free_item && !removed && (
                              <span className="inline-flex items-center gap-1 rounded-full border border-rose-200 bg-rose-50 px-2 py-0.5 text-[10px] font-bold text-rose-700">
                                <Gift className="h-3 w-3" /> Free item
                              </span>
                            )}
                          </p>
                          <p className="text-slate-500">
                            {itemQuantity(item)} ·{" "}
                            {item.is_free_item
                              ? "Free gift"
                              : formatRupees(item.unit_price_paise || 0)}
                          </p>
                          {removed && (
                            <p className="text-[11px] font-bold text-red-600">
                              NOT AVAILABLE{item.removed_reason ? ` · ${item.removed_reason}` : ""}
                            </p>
                          )}
                        </div>
                        <div className="flex items-center gap-2 shrink-0">
                          <p
                            className={cn(
                              "font-extrabold",
                              removed ? "text-slate-400 line-through" : "text-slate-900",
                            )}
                          >
                            {removed
                              ? "Removed"
                              : item.is_free_item
                                ? "FREE"
                                : formatRupees(item.line_total_paise || 0)}
                          </p>
                          {canRemove && (
                            <button
                              onClick={() => removeUnavailableItem(selectedOrder, item)}
                              disabled={removingItemId === item.id}
                              className="px-2.5 py-1.5 text-[11px] font-bold rounded-lg border border-red-200 text-red-700 bg-red-50 hover:bg-red-100 disabled:opacity-50"
                            >
                              {removingItemId === item.id ? "Removing..." : "Mark unavailable"}
                            </button>
                          )}
                        </div>
                      </div>
                    );
                  })}
                </div>
              )}

              {!modalLoading && orderItems.length > 0 && (
                <div className="mt-2 grid grid-cols-2 gap-x-4 gap-y-1 rounded-2xl border border-slate-200 bg-white p-3 text-xs">
                  <span className="text-slate-500">Item subtotal</span>
                  <span className="text-right font-semibold text-slate-800">
                    {formatRupees(selectedOrder.item_subtotal_paise || 0)}
                  </span>
                  {Number(selectedOrder.discount_paise || 0) > 0 && (
                    <>
                      <span className="text-slate-500">
                        Discount
                        {selectedOrder.coupon_code ? ` (${selectedOrder.coupon_code})` : ""}
                      </span>
                      <span className="text-right font-semibold text-primary-700">
                        -{formatRupees(selectedOrder.discount_paise)}
                      </span>
                    </>
                  )}
                  <span className="text-slate-500">Delivery fee</span>
                  <span className="text-right font-semibold text-slate-800">
                    {formatRupees(selectedOrder.delivery_fee_paise || 0)}
                  </span>
                  <span className="text-slate-500">Tax</span>
                  <span className="text-right font-semibold text-slate-800">
                    {formatRupees(selectedOrder.tax_paise || 0)}
                  </span>
                  <span className="border-t border-slate-100 pt-1 font-bold text-slate-900">
                    Grand total
                  </span>
                  <span className="border-t border-slate-100 pt-1 text-right font-bold text-slate-900">
                    {formatRupees(selectedOrder.grand_total_paise || 0)}
                  </span>
                </div>
              )}

              {editMode && (
                <div className="mt-3 space-y-4 rounded-2xl border border-primary-200 bg-primary-50/40 p-4">
                  <div>
                    <h5 className="flex items-center gap-1.5 text-sm font-bold text-slate-900">
                      <Pencil className="h-4 w-4 text-primary-600" /> Edit items
                    </h5>
                    <p className="mt-0.5 text-xs text-slate-600">
                      Change quantities or add/remove items before the order is accepted. Prices,
                      coupon, delivery fee and totals are recalculated by the server when you save.
                      The delivery address and customer note cannot be edited here.
                    </p>
                  </div>

                  {editLoading ? (
                    <div className="flex items-center gap-2 py-4 text-xs text-slate-500">
                      <Loader2 className="h-4 w-4 animate-spin text-primary-600" />
                      Loading product rules...
                    </div>
                  ) : (
                    <>
                      {editRows.length === 0 ? (
                        <p className="text-xs font-semibold text-red-600">
                          Add at least one item to keep this order.
                        </p>
                      ) : (
                        <div className="space-y-2 rounded-xl border border-slate-200 bg-white p-3">
                          {editRows.map(({ product, qty }) => {
                            const original = editOriginal[product.id] ?? 0;
                            const cap = editCap(product, original);
                            const min = editMinQty(product);
                            const canDecrement = qty > min && !editSaving;
                            const canIncrement = qty < cap && !editSaving;
                            return (
                              <div
                                key={product.id}
                                className="flex flex-wrap items-center justify-between gap-2 border-b border-slate-100 py-2 text-xs last:border-none"
                              >
                                <div className="min-w-0 flex-1">
                                  <p className="font-bold text-slate-900">{product.name}</p>
                                  <p className="text-slate-500">
                                    {editablePriceLabel(product)} · {editableQtyLabel(product, qty)}
                                  </p>
                                  {qty >= cap && (
                                    <p className="text-[11px] text-amber-700">
                                      Maximum available quantity reached.
                                    </p>
                                  )}
                                </div>
                                <div className="flex items-center gap-1.5">
                                  <button
                                    type="button"
                                    aria-label={`Decrease ${product.name}`}
                                    disabled={!canDecrement}
                                    onClick={() => decrementEditItem(product.id)}
                                    className="rounded-lg border border-slate-200 p-1.5 text-slate-700 hover:bg-slate-100 disabled:opacity-40"
                                  >
                                    <Minus className="h-3.5 w-3.5" />
                                  </button>
                                  <span className="min-w-[64px] text-center font-bold text-slate-900">
                                    {editableQtyLabel(product, qty)}
                                  </span>
                                  <button
                                    type="button"
                                    aria-label={`Increase ${product.name}`}
                                    disabled={!canIncrement}
                                    onClick={() => incrementEditItem(product.id)}
                                    className="rounded-lg border border-slate-200 p-1.5 text-slate-700 hover:bg-slate-100 disabled:opacity-40"
                                  >
                                    <Plus className="h-3.5 w-3.5" />
                                  </button>
                                  <button
                                    type="button"
                                    aria-label={`Remove ${product.name}`}
                                    disabled={editSaving}
                                    onClick={() => removeEditItem(product.id)}
                                    className="rounded-lg border border-red-200 bg-red-50 p-1.5 text-red-600 hover:bg-red-100 disabled:opacity-40"
                                  >
                                    <Trash2 className="h-3.5 w-3.5" />
                                  </button>
                                </div>
                              </div>
                            );
                          })}
                        </div>
                      )}

                      {editFreeItems.length > 0 && (
                        <div className="rounded-xl border border-rose-200 bg-rose-50/50 p-3 text-xs text-rose-800">
                          <p className="flex items-center gap-1.5 font-bold">
                            <Gift className="h-3.5 w-3.5" /> Free item on this order
                          </p>
                          {editFreeItems.map((item) => (
                            <p key={item.id} className="mt-1">
                              {item.name_snapshot} · {itemQuantity(item)} — kept while the coupon
                              still applies
                            </p>
                          ))}
                        </div>
                      )}

                      {editUnavailableItems.length > 0 && (
                        <div className="rounded-xl border border-amber-200 bg-amber-50 p-3 text-xs text-amber-800">
                          <p className="flex items-center gap-1.5 font-bold">
                            <AlertTriangle className="h-3.5 w-3.5" /> Unavailable items (will be
                            removed when you save)
                          </p>
                          {editUnavailableItems.map((item) => (
                            <p key={item.id} className="mt-1">
                              {item.name_snapshot} · {itemQuantity(item)}
                            </p>
                          ))}
                        </div>
                      )}

                      {selectedOrder.coupon_code && (
                        <p className="text-xs text-slate-600">
                          Coupon{" "}
                          <span className="font-mono font-bold text-slate-900">
                            {selectedOrder.coupon_code}
                          </span>{" "}
                          is kept if the updated items still qualify; otherwise it is removed with a
                          warning.
                        </p>
                      )}

                      <div>
                        <label
                          htmlFor="order-edit-add-search"
                          className="mb-1 block text-xs font-semibold text-slate-700"
                        >
                          Add items
                        </label>
                        <div className="relative">
                          <Search className="absolute left-3 top-1/2 h-3.5 w-3.5 -translate-y-1/2 text-slate-400" />
                          <input
                            id="order-edit-add-search"
                            type="text"
                            placeholder="Search products by name or SKU..."
                            value={editAddSearch}
                            onChange={(event) => setEditAddSearch(event.target.value)}
                            className="w-full rounded-xl border border-slate-300 bg-white py-1.5 pl-8 pr-3 text-xs focus:border-primary-500 focus:outline-none focus:ring-1 focus:ring-primary-500"
                          />
                        </div>
                        <div className="mt-2 max-h-48 divide-y divide-slate-100 overflow-y-auto rounded-xl border border-slate-200 bg-white">
                          {editAddableProducts.length === 0 ? (
                            <p className="p-3 text-center text-xs text-slate-400">
                              {editAddTerm
                                ? "No products match your search."
                                : "No more products available to add."}
                            </p>
                          ) : (
                            editAddableProducts.map((product) => (
                              <div
                                key={product.id}
                                className="flex items-center justify-between gap-2 px-3 py-2 text-xs"
                              >
                                <div className="min-w-0">
                                  <p className="truncate font-semibold text-slate-900">
                                    {product.name}
                                  </p>
                                  <p className="text-slate-500">
                                    {editablePriceLabel(product)} ·{" "}
                                    {isWeightedProduct(product)
                                      ? formatGrams(Number(product.stock_qty))
                                      : `${Number(product.stock_qty)} ${product.unit_label || "pack"}`}{" "}
                                    in stock
                                  </p>
                                </div>
                                <button
                                  type="button"
                                  disabled={editSaving}
                                  onClick={() => addEditItem(product)}
                                  className="inline-flex shrink-0 items-center gap-1 rounded-lg border border-primary-200 bg-primary-50 px-2.5 py-1.5 text-[11px] font-bold text-primary-800 hover:bg-primary-100 disabled:opacity-50"
                                >
                                  <Plus className="h-3 w-3" /> Add
                                </button>
                              </div>
                            ))
                          )}
                        </div>
                      </div>

                      <div>
                        <label
                          htmlFor="order-edit-reason"
                          className="mb-1 block text-xs font-semibold text-slate-700"
                        >
                          Reason (optional)
                        </label>
                        <input
                          id="order-edit-reason"
                          type="text"
                          value={editReason}
                          onChange={(event) => setEditReason(event.target.value)}
                          placeholder="e.g. Customer called to change items"
                          className="w-full rounded-xl border border-slate-300 bg-white px-3 py-2 text-xs focus:border-primary-500 focus:outline-none focus:ring-1 focus:ring-primary-500"
                        />
                      </div>

                      {editError && (
                        <div
                          role="alert"
                          className="flex items-start gap-2 rounded-xl border border-red-200 bg-red-50 p-3 text-xs text-red-700"
                        >
                          <AlertTriangle className="mt-0.5 h-4 w-4 flex-shrink-0" />
                          <span>{editError}</span>
                        </div>
                      )}

                      <div className="flex items-center justify-end gap-2">
                        <button
                          type="button"
                          disabled={editSaving}
                          onClick={resetEditState}
                          className="rounded-xl border border-slate-200 bg-white px-4 py-2 text-xs font-bold text-slate-700 hover:bg-slate-50 disabled:opacity-60"
                        >
                          Cancel
                        </button>
                        <button
                          type="button"
                          disabled={editSaving || editLoading || editRows.length === 0}
                          onClick={() => void saveOrderEdit(selectedOrder)}
                          className="inline-flex items-center gap-2 rounded-xl bg-primary-600 px-4 py-2 text-xs font-bold text-white hover:bg-primary-700 disabled:cursor-not-allowed disabled:opacity-50"
                        >
                          {editSaving ? (
                            <>
                              <Loader2 className="h-3.5 w-3.5 animate-spin" /> Saving...
                            </>
                          ) : (
                            "Save changes"
                          )}
                        </button>
                      </div>
                    </>
                  )}
                </div>
              )}
            </div>

            <div className="rounded-2xl border border-slate-200 bg-slate-50 p-4">
              <div className="flex flex-col sm:flex-row sm:items-center justify-between gap-3">
                <div>
                  <h4 className="flex items-center gap-1.5 text-sm font-bold text-slate-900">
                    <ReceiptText className="h-4 w-4 text-slate-500" /> Bill
                  </h4>
                  <p className="mt-0.5 text-xs text-slate-500">
                    {orderBill
                      ? `${orderBill.bill_number} · ${orderBill.status}`
                      : selectedOrder.status === "cancelled" || selectedOrder.status === "rejected"
                        ? "Cancelled and rejected orders cannot be billed."
                        : "Generate an immutable bill from this order's stored snapshots."}
                  </p>
                </div>
                <div className="flex items-center gap-2">
                  {orderBill ? (
                    <Link
                      href={`/billing/${orderBill.id}`}
                      className="rounded-xl border border-slate-300 bg-white px-4 py-2 text-xs font-bold text-slate-700 hover:bg-slate-100"
                    >
                      View bill
                    </Link>
                  ) : (
                    <button
                      type="button"
                      onClick={() => issueBill(selectedOrder)}
                      disabled={
                        issuingBill ||
                        modalLoading ||
                        selectedOrder.status === "cancelled" ||
                        selectedOrder.status === "rejected"
                      }
                      className="rounded-xl bg-primary-600 px-4 py-2 text-xs font-bold text-white hover:bg-primary-700 disabled:cursor-not-allowed disabled:opacity-50"
                    >
                      {issuingBill ? "Generating…" : "Generate bill"}
                    </button>
                  )}
                </div>
              </div>
            </div>

            <div className="rounded-2xl border border-slate-200 bg-slate-50 p-4">
              <p className="text-xs font-bold text-slate-400 uppercase">
                Dispatch &amp; delivery proof
              </p>
              <p className="mt-1 text-xs text-slate-500">
                A photo or a video is required before dispatch and before delivery. The same rule is
                enforced by the server for every client.
              </p>
              {proofError && <p className="mt-2 text-xs text-red-600">{proofError}</p>}
              {(["dispatch", "delivery"] as const).map((stage) => {
                const proof = proofs[stage];
                const label = stage === "dispatch" ? "Dispatch" : "Delivery";
                return (
                  <div
                    key={stage}
                    className="mt-3 flex flex-wrap items-center justify-between gap-3 border-t border-slate-200 pt-3"
                  >
                    <div>
                      <p className="text-sm font-bold text-slate-800">{label}</p>
                      <p className="text-xs text-slate-500">
                        {proof
                          ? `Uploaded (${proof.kind})`
                          : stage === "dispatch"
                            ? "Required before Out for delivery"
                            : "Required before Delivered"}
                      </p>
                    </div>
                    <div className="flex items-center gap-2">
                      {proof && (
                        <a
                          href={proofUrl(proof.path)}
                          target="_blank"
                          rel="noreferrer"
                          className="text-xs font-semibold text-orange-700 hover:underline"
                        >
                          View
                        </a>
                      )}
                      <label className="cursor-pointer rounded-lg border border-slate-300 bg-white px-3 py-1.5 text-xs font-semibold text-slate-700 hover:border-slate-400">
                        {proofUploading === stage ? "Uploading…" : proof ? "Replace" : "Upload"}
                        <input
                          type="file"
                          accept="image/*,video/*"
                          className="hidden"
                          disabled={proofUploading !== null}
                          onChange={(event) => {
                            const file = event.target.files?.[0];
                            if (file) void uploadOrderProof(stage, file);
                            event.target.value = "";
                          }}
                        />
                      </label>
                    </div>
                  </div>
                );
              })}
            </div>

            <div className="flex items-center justify-end gap-3 pt-3 border-t border-slate-100">
              {selectedOrder.status === "pending_review" &&
                actionButton(
                  selectedOrder,
                  "accepted",
                  "Accept Order",
                  "bg-primary-600 hover:bg-primary-700 !px-4 !py-2 !rounded-xl",
                )}
              {selectedOrder.status === "pending_review" &&
                actionButton(
                  selectedOrder,
                  "rejected",
                  "Reject",
                  "bg-red-600 hover:bg-red-700 !px-4 !py-2 !rounded-xl",
                )}
              {selectedOrder.status === "ready_for_dispatch" &&
                (proofs.dispatch ? (
                  actionButton(
                    selectedOrder,
                    "out_for_delivery",
                    "Dispatch Delivery",
                    "bg-primary-600 hover:bg-primary-700 !px-4 !py-2 !rounded-xl",
                  )
                ) : (
                  <span className="text-xs font-semibold text-red-600">
                    Upload the dispatch proof to dispatch
                  </span>
                ))}
              {selectedOrder.status === "out_for_delivery" &&
                (proofs.delivery ? (
                  actionButton(
                    selectedOrder,
                    "delivered",
                    "Mark Delivered",
                    "bg-green-700 hover:bg-green-800 !px-4 !py-2 !rounded-xl",
                  )
                ) : (
                  <span className="text-xs font-semibold text-red-600">
                    Upload the delivery proof to complete
                  </span>
                ))}
              {["pending_review", "accepted", "preparing", "ready_for_dispatch"].includes(
                selectedOrder.status,
              ) &&
                actionButton(
                  selectedOrder,
                  "cancelled",
                  "Cancel Order",
                  "bg-slate-600 hover:bg-slate-700 !px-4 !py-2 !rounded-xl",
                )}
              <button
                onClick={closeOrderModal}
                className="px-4 py-2 bg-slate-100 hover:bg-slate-200 text-slate-700 text-xs font-bold rounded-xl"
              >
                Close
              </button>
            </div>
          </div>
        </div>
      )}

      <Toaster position="top-right" />
    </div>
  );
}
