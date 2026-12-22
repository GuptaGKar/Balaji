import { z } from "zod";

export const quantityTypeEnum = z.enum(["weighted", "packed", "WEIGHTED", "PACKED"]);
export type QuantityType = z.infer<typeof quantityTypeEnum>;

export const userRoleEnum = z.enum(["customer", "staff", "manager", "delivery"]);
export type UserRole = z.infer<typeof userRoleEnum>;

export const orderStatusEnum = z.enum([
  "pending_review",
  "accepted",
  "preparing",
  "ready_for_dispatch",
  "out_for_delivery",
  "delivered",
  "rejected",
  "cancelled",
  "delivery_failed",
]);
export type OrderStatus = z.infer<typeof orderStatusEnum>;

export const paymentMethodEnum = z.enum(["cod", "online"]);
export type PaymentMethod = z.infer<typeof paymentMethodEnum>;

export const paymentStatusEnum = z.enum([
  "unpaid",
  "pending",
  "paid",
  "failed",
  "refund_pending",
  "partially_refunded",
  "refunded",
]);
export type PaymentStatus = z.infer<typeof paymentStatusEnum>;

export const serviceAreaKindEnum = z.enum(["pincode", "neighbourhood"]);
export type ServiceAreaKind = z.infer<typeof serviceAreaKindEnum>;

export const billSourceEnum = z.enum(["ORDER", "POS"]);
export type BillSource = z.infer<typeof billSourceEnum>;

export const billStatusEnum = z.enum(["ISSUED", "VOID"]);
export type BillStatus = z.infer<typeof billStatusEnum>;

export const inventoryReasonEnum = z.enum([
  "order_placed",
  "order_cancelled",
  "order_rejected",
  "item_removed",
  "pos_sale",
  "pos_void",
  "manual_adjustment",
  "correction",
]);
export type InventoryReason = z.infer<typeof inventoryReasonEnum>;

export const taxModeEnum = z.enum(["none", "inclusive", "exclusive"]);
export type TaxMode = z.infer<typeof taxModeEnum>;

export const storeSettingsSchema = z.object({
  store_open: z.boolean().default(true),
  timezone: z.string().default("Asia/Kolkata"),
  weekly_hours: z.any().optional(),
  contact_phone: z.string().optional().nullable(),
  estimated_window_text: z.string().optional().nullable(),
  delivery_fee_paise: z.number().optional().nullable(),
  delivery_charge_threshold_paise: z.number().optional().nullable(),
  free_delivery_threshold_paise: z.number().optional().nullable(),
  mid_tier_fee_paise: z.number().optional().nullable(),
  max_order_paise: z.number().optional().nullable(),
  cancellation_policy_text: z.string().optional().nullable(),
  tax_mode: taxModeEnum.optional().default("none"),
  tax_rate_bps: z.number().optional().default(0),
  online_payment_enabled: z.boolean().optional().default(false),
  pos_price_override_enabled: z.boolean().optional().default(false),
});

export type StoreSettings = z.infer<typeof storeSettingsSchema>;
/** Raw form values before `.default()` is applied (react-hook-form's field type). */
export type StoreSettingsInput = z.input<typeof storeSettingsSchema>;

export const categorySchema = z.object({
  name: z.string().trim().min(1, "Category name is required").max(100),
  // Blank is allowed: the form generates a slug from the name on save. Lowercase
  // and trim here so a manually typed slug is always stored in canonical form.
  slug: z
    .string()
    .trim()
    .toLowerCase()
    .max(50, "Slug must be 50 characters or fewer")
    .regex(/^[a-z0-9-]*$/, "Use lowercase letters, digits and hyphens only")
    .default(""),
  sort_order: z
    .number()
    .int("Sort order must be a whole number")
    .min(0, "Sort order cannot be negative"),
  active: z.boolean().default(true),
  image_path: z.string().optional().nullable(),
});

export type Category = z.infer<typeof categorySchema>;
/** Raw form values before `.default()` is applied (react-hook-form's field type). */
export type CategoryInput = z.input<typeof categorySchema>;

export const categoryWithIdSchema = categorySchema.extend({
  id: z.string().uuid(),
});

export type CategoryWithId = z.infer<typeof categoryWithIdSchema>;

export const productSchema = z
  .object({
    sku: z.string().optional(),
    name: z.string().min(1, "Name is required").max(200),
    description: z.string().optional().nullable(),
    /** Extra names customers search this product by. Never shown on bills. */
    other_names: z.array(z.string().max(60)).max(20, "Use up to 20 other names").default([]),
    category_id: z.string().min(1, "Category is required"),
    /**
     * Additional category membership. Not a products column: it is written through the
     * set_product_categories RPC together with category_id, which stays the PRIMARY category
     * that reports and coupon scope use. Optional so a database that has not run
     * 20261105000001 can still save a product on its primary alone.
     */
    category_ids: z.array(z.string().uuid()).optional(),
    image_path: z.string().optional().nullable(),
    quantity_type: quantityTypeEnum,
    price_paise: z.number().int().min(0),
    mrp_paise: z.number().int().min(0).optional().nullable(),
    price_basis_qty: z.number().int().positive(),
    /**
     * Grams the app shows a weighted product's price for ("₹50 / 10 g"). Display only: quotes,
     * bills and reports never read it. Empty shows the price for price_basis_qty.
     */
    price_display_qty: z
      .number("Enter a weight in grams, or leave it empty.")
      .int("The weight must be whole grams.")
      .min(1, "The weight must be 1 to 1000 g.")
      .max(1000, "The weight must be 1 to 1000 g.")
      .optional()
      .nullable(),
    unit_label: z.string().min(1).max(20),
    pack_size_label: z.string().max(50).optional().nullable(),
    step_qty: z.number().int().positive(),
    /**
     * Smallest quantity the store will sell, in grams for weighted goods and in packs
     * for packed ones. Editable per product: a 100 g floor suits onions but not
     * coriander, so the catalogue form must not force one value on every listing.
     * The server re-checks this on every quote.
     *
     * This is a per-product floor on a single line, never a floor on the cart, so it is
     * named "minimum quantity" throughout: `scripts/check_guards.sh` fails on the
     * store-level checkout concept that IMPLEMENTATION_PLAN.md §C-4 forbids, and the two
     * must not be confused for one another.
     */
    min_qty: z
      .number("Enter a minimum quantity.")
      .int("Minimum quantity must be a whole number.")
      .positive("Minimum quantity must be at least 1."),
    max_qty: z.number().int().positive().optional().nullable(),
    stock_qty: z.number().int().min(0),
    low_stock_threshold: z.number().int().min(0),
    active: z.boolean().default(true),
    available: z.boolean().default(true),
    variant_group_id: z.string().uuid().optional().nullable(),
    variant_label: z.string().max(50).optional().nullable(),
  })
  .refine(
    (data) => {
      const qType = data.quantity_type.toUpperCase();
      return qType === "PACKED"
        ? data.price_basis_qty === 1 && data.step_qty === 1
        : data.price_basis_qty === 100 || data.price_basis_qty === 1000;
    },
    {
      message:
        "PACKED: price_basis_qty must be 1 and step_qty must be 1. WEIGHTED: price_basis_qty must be 100 or 1000.",
      path: ["quantity_type"],
    },
  )
  .refine(
    (data) => data.max_qty === null || data.max_qty === undefined || data.max_qty >= data.min_qty,
    {
      message: "max_qty must be ≥ min_qty",
      path: ["max_qty"],
    },
  )
  .refine(
    (data) =>
      data.quantity_type.toUpperCase() !== "WEIGHTED" ||
      data.step_qty <= 0 ||
      data.min_qty % data.step_qty === 0,
    {
      // The pricing engine rejects any weighted quantity that is not a multiple of
      // step_qty, and the app's stepper starts at min_qty and moves by step_qty. A
      // minimum off the step (105 g at a 10 g step) would produce quantities only the
      // client accepts, so refuse it here instead of letting an order fail at quote.
      message: "Minimum must be a multiple of the selling step.",
      path: ["min_qty"],
    },
  );

export type Product = z.infer<typeof productSchema>;
/** Raw form values before `.default()` is applied (react-hook-form's field type). */
export type ProductInput = z.input<typeof productSchema>;

export const loginSchema = z.object({
  email: z
    .string()
    .min(1, "Email or login ID required")
    .refine(
      (value) =>
        value.includes("@")
          ? z.string().email().safeParse(value).success
          : /^[A-Za-z0-9-]{3,40}$/.test(value),
      "Enter a valid email address or login ID",
    ),
  password: z.string().min(6, "Password must be at least 6 characters"),
});

export type LoginInput = z.infer<typeof loginSchema>;

const optionalRupees = z.preprocess((value) => {
  if (value === "" || value === null || value === undefined) return undefined;
  const n = Number(value);
  return Number.isFinite(n) ? n : undefined;
}, z.number().min(0, "Must be 0 or more").optional());

export const serviceAreaSchema = z.object({
  kind: serviceAreaKindEnum,
  value: z.string().min(1, "Value is required"),
  active: z.boolean().default(true),
  // Optional per-PIN pricing, entered in rupees and stored in paise.
  // Blank means "use the store-wide setting".
  delivery_fee_rupees: optionalRupees,
  charge_threshold_rupees: optionalRupees,
  free_delivery_threshold_rupees: optionalRupees,
});
export type ServiceArea = z.infer<typeof serviceAreaSchema>;
/** Raw form values before `.default()` / `.preprocess()` is applied (react-hook-form's field type). */
export type ServiceAreaInput = z.input<typeof serviceAreaSchema>;

export const createStaffSchema = z
  .object({
    display_name: z.string().trim().min(1, "Display name required").max(120),
    phone: z.string().trim().min(10, "Valid phone required").max(20),
    role: z.enum(["staff", "delivery"]),
    login_id: z
      .string()
      .trim()
      .min(3, "Login ID required")
      .max(40)
      .regex(/^[a-z0-9-]+$/i, "Use letters, digits and hyphens only")
      .transform((value) => value.toUpperCase()),
    password: z.string().min(8, "Use at least 8 characters").max(72, "Use at most 72 characters"),
    confirm_password: z.string(),
  })
  .refine((data) => data.password === data.confirm_password, {
    message: "Passwords do not match",
    path: ["confirm_password"],
  });
export type CreateStaffInput = z.infer<typeof createStaffSchema>;

export const appReleaseSchema = z.object({
  id: z.string().uuid().optional(),
  audience: z.enum(["customer", "staff"]).default("customer"),
  version_code: z.number().int().min(1, "Version code must be positive integer"),
  version_name: z.string().trim().min(1, "Version name is required"),
  min_version_code: z.number().int().min(1).default(1),
  apk_url: z.string().trim().url("Valid APK URL is required"),
  release_notes: z.string().default(""),
  force_update: z.boolean().default(false),
  is_active: z.boolean().default(true),
  created_at: z.string().optional(),
});
export type AppRelease = z.infer<typeof appReleaseSchema>;
