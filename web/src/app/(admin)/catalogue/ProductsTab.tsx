"use client";

import { useCallback, useEffect, useMemo, useRef, useState } from "react";
import { createClient } from "@/lib/supabase";
import { productSchema, type Product, type ProductInput } from "@/lib/schemas";
import { useForm, type FieldErrors } from "react-hook-form";
import { zodResolver } from "@hookform/resolvers/zod";
import { shownWeightPrice } from "@/lib/money";
import { cn } from "@/lib/utils";
import { namesFor, splitNames, type NameRule } from "@/lib/search-words";
import { SafeImage } from "@/components/SafeImage";
import { createUuid } from "@/lib/uuid";
import {
  Plus,
  Edit,
  Trash2,
  Loader2,
  Save,
  X,
  Image as ImageIcon,
  Search,
  AlertCircle,
  Package,
  Weight,
  Layers,
  Images,
  ChevronLeft,
  ChevronRight,
} from "lucide-react";
import { useDropzone, type DropzoneInputProps, type DropzoneRootProps } from "react-dropzone";
import { Toaster, toast } from "sonner";

type ProductGalleryRow = {
  id?: string;
  image_path: string;
  sort_order: number;
};

type ProductWithCategory = Product & {
  product_categories?: { category_id: string }[];
  product_images?: ProductGalleryRow[];
  category_ids?: string[];
  id: string;
};

const PRODUCT_GALLERY_MAX_IMAGES = 8;

const PRODUCT_IMAGE_BUCKET = "product-images";
const PRODUCT_IMAGE_MAX_BYTES = 2 * 1024 * 1024;
const PRODUCT_IMAGE_URL_PREFIX = `${(process.env.NEXT_PUBLIC_SUPABASE_URL || "").replace(/\/$/, "")}/storage/v1/object/public/${PRODUCT_IMAGE_BUCKET}/`;

function managedImagePath(url: string | null | undefined): string | null {
  if (!url || !url.startsWith(PRODUCT_IMAGE_URL_PREFIX)) return null;
  return decodeURIComponent(url.slice(PRODUCT_IMAGE_URL_PREFIX.length).split("?")[0]);
}

function describeProductSaveError(err: unknown): string {
  const message = err instanceof Error ? err.message : String(err ?? "");
  const lower = message.toLowerCase();
  if (message.includes("products_sku_key") || lower.includes("duplicate key")) {
    return "That SKU already belongs to another pack. Use a different SKU; to show packs on one customer page, choose Group with another pack.";
  }
  if (lower.includes("permission denied") || lower.includes("42501")) {
    return "The database blocked this save because a column permission is missing. Ask a manager to apply migration 20261026000001_product_variant_column_grants.sql.";
  }
  if (lower.includes("row-level security")) {
    return "Only a manager can save products. Ask a manager to make this change.";
  }
  return message || "Failed to save product.";
}

function FieldError({ id, message }: { id?: string; message?: string }) {
  if (!message) return null;
  return (
    <p id={id} role="alert" className="mt-1 text-xs font-medium text-red-600">
      {message}
    </p>
  );
}

type NameSources = { lists: string[][]; rules: NameRule[] };

/**
 * Typed as plain text and kept as a list, so a half-typed name is never lost to tidying. A new
 * product fills itself from the automatic rules as its name is typed, until someone edits the box.
 */
function OtherNamesField({
  productName,
  initial,
  autoFill,
  sources,
  error,
  onChange,
}: {
  productName: string;
  initial: string[];
  autoFill: boolean;
  sources: NameSources;
  error?: string;
  onChange: (names: string[]) => void;
}) {
  const [text, setText] = useState(() => initial.join(", "));
  const [edited, setEdited] = useState(!autoFill || initial.length > 0);
  const { covered, suggested } = useMemo(
    () => namesFor(productName, sources.lists, sources.rules),
    [productName, sources],
  );
  const save = useRef(onChange);
  save.current = onChange;
  const automatic = suggested.join(", ");
  useEffect(() => {
    if (edited) return;
    setText(automatic);
    save.current(splitNames(automatic));
  }, [edited, automatic]);

  const change = (value: string) => {
    setEdited(true);
    setText(value);
    onChange(splitNames(value));
  };
  const missing = suggested.filter((name) => !splitNames(text).includes(name));
  return (
    <div>
      <label
        htmlFor="product-other-names"
        className="block text-xs font-semibold text-slate-700 mb-1"
      >
        Other names customers search (Optional)
      </label>
      <input
        id="product-other-names"
        type="text"
        value={text}
        onChange={(event) => change(event.target.value)}
        placeholder="gehu ka atta, wheat flour, गेहूं का आटा"
        aria-describedby="product-other-names-help"
        className="w-full px-3.5 py-2.5 bg-slate-50 border border-slate-300 rounded-xl text-slate-900 text-sm focus:ring-2 focus:ring-primary-500"
      />
      <p id="product-other-names-help" className="mt-1 text-xs text-slate-500">
        {!edited && text
          ? "Filled automatically. Change or remove anything that does not fit."
          : "Put a comma between names."}
        {covered.length > 0 && ` Already found by: ${covered.join(", ")}.`}
      </p>
      {edited && missing.length > 0 && (
        <button
          type="button"
          onClick={() => change([...splitNames(text), ...missing].join(", "))}
          className="mt-1 text-left text-xs font-semibold text-primary-700 underline underline-offset-4"
        >
          Add suggested: {missing.join(", ")}
        </button>
      )}
      <FieldError message={error} />
    </div>
  );
}

export default function ProductsTab({ canManage }: { canManage: boolean }) {
  const [products, setProducts] = useState<ProductWithCategory[]>([]);
  const [categories, setCategories] = useState<{ id: string; name: string }[]>([]);
  const [loading, setLoading] = useState(true);
  const [loadError, setLoadError] = useState<string | null>(null);
  const [editingId, setEditingId] = useState<string | null>(null);
  const [creating, setCreating] = useState(false);
  const [search, setSearch] = useState("");
  const [nameSources, setNameSources] = useState<NameSources>({ lists: [], rules: [] });
  const [priceRupees, setPriceRupees] = useState<number>(100);
  const [mrpRupees, setMrpRupees] = useState<string>("");
  const [stockInput, setStockInput] = useState<number>(50);
  const [isUploadingImage, setIsUploadingImage] = useState(false);
  const [galleryPaths, setGalleryPaths] = useState<string[]>([]);
  const [originalGalleryPaths, setOriginalGalleryPaths] = useState<string[]>([]);
  const [isUploadingGallery, setIsUploadingGallery] = useState(false);

  const form = useForm<ProductInput, unknown, Product>({
    resolver: zodResolver(productSchema),
    defaultValues: {
      sku: "",
      name: "",
      description: "",
      other_names: [],
      category_id: "",
      category_ids: [],
      image_path: "",
      quantity_type: "PACKED",
      price_paise: 10000,
      price_basis_qty: 1,
      unit_label: "pack",
      pack_size_label: "1 pc",
      step_qty: 1,
      min_qty: 1,
      max_qty: null,
      stock_qty: 50,
      low_stock_threshold: 5,
      active: true,
      available: true,
      variant_group_id: null,
      variant_label: "",
    },
  });

  const watchedQuantityType = form.watch("quantity_type");

  const fetchData = useCallback(async () => {
    setLoadError(null);
    const supabase = createClient();

    // Never embed categories(name) from products: since 20261105000001 there are two FK
    // paths products -> categories (products.category_id and the product_categories join),
    // so PostgREST refuses the ambiguous embed (PGRST201 "more than one relationship").
    // Category names resolve from the `categories` fetch below; ids come from the
    // unambiguous membership embed. A database that has not run 20261105000001 has no
    // product_categories relation, so the embedded select fails and we retry without it -
    // the same legacy-select fallback the Android client uses, and the reason an un-migrated
    // store can still manage its catalogue.
    let membershipKnown = true;
    let productsRes = await supabase
      .from("products")
      .select("*, product_categories(category_id), product_images(id, image_path, sort_order)")
      .order("name");
    if (productsRes.error) {
      // A store that has not run 20261203000001 has no product_images relation. Drop only
      // the gallery embed and keep membership so an unmigrated catalogue still loads.
      productsRes = await supabase
        .from("products")
        .select("*, product_categories(category_id)")
        .order("name");
    }
    if (productsRes.error) {
      membershipKnown = false;
      productsRes = await supabase.from("products").select("*").order("name");
    }

    const categoriesRes = await supabase
      .from("categories")
      .select("id, name")
      .eq("active", true)
      .order("sort_order");

    if (productsRes.error || categoriesRes.error) {
      const message =
        productsRes.error?.message ||
        categoriesRes.error?.message ||
        "Failed to load catalogue data";
      setLoadError(message);
      setLoading(false);
      toast.error("Failed to load catalogue data");
      return;
    }
    const catList = categoriesRes.data || [];
    setProducts(
      (productsRes.data || []).map((row: ProductWithCategory) => ({
        ...row,
        // Without the join table the primary is the only membership we can honestly claim.
        category_ids:
          membershipKnown && row.product_categories
            ? row.product_categories.map((m) => m.category_id)
            : row.category_id
              ? [row.category_id]
              : [],
      })),
    );
    setCategories(catList);
    if (catList.length > 0 && !form.getValues("category_id")) {
      form.setValue("category_id", catList[0].id);
    }
    setLoading(false);
  }, [form]);

  useEffect(() => {
    void fetchData();
  }, [fetchData]);

  // Suggestions only: a database without these tables simply suggests nothing.
  useEffect(() => {
    let current = true;
    const supabase = createClient();
    void Promise.all([
      supabase.from("search_synonyms").select("words"),
      supabase.from("auto_name_rules").select("id, match, names"),
    ]).then(([lists, rules]) => {
      if (!current) return;
      setNameSources({
        lists: (lists.data ?? []).map((row) => row.words as string[]),
        rules: (rules.data ?? []) as NameRule[],
      });
    });
    return () => {
      current = false;
    };
  }, []);

  /**
   * Replaces a product's gallery rows and removes uploads that are no longer referenced.
   * The cover stays in products.image_path; this table holds the extra photos only.
   */
  const syncProductGallery = async (
    productId: string,
    paths: string[],
    previousPaths: string[],
  ): Promise<string | null> => {
    const supabase = createClient();
    const { error: deleteError } = await supabase
      .from("product_images")
      .delete()
      .eq("product_id", productId);
    if (deleteError) {
      if (/does not exist|Could not find the table|PGRST205|42P01/i.test(deleteError.message)) {
        return "the photo gallery needs migration 20261203000001";
      }
      return deleteError.message;
    }
    if (paths.length > 0) {
      const { error: insertError } = await supabase.from("product_images").insert(
        paths.map((path, index) => ({
          product_id: productId,
          image_path: path,
          sort_order: index,
        })),
      );
      if (insertError) return insertError.message;
    }
    const removed = previousPaths
      .filter((path) => !paths.includes(path))
      .map(managedImagePath)
      .filter((path): path is string => Boolean(path));
    if (removed.length > 0) {
      await supabase.storage.from(PRODUCT_IMAGE_BUCKET).remove(removed);
    }
    return null;
  };

  const onSubmit = async (data: Product) => {
    if (!canManage) {
      toast.error("Only a manager can save products.");
      return;
    }

    const supabase = createClient();
    try {
      const isWeighted = data.quantity_type?.toLowerCase() === "weighted";
      const sellingPriceRupees = Number(priceRupees);
      if (!Number.isFinite(sellingPriceRupees) || sellingPriceRupees < 0) {
        toast.error("Enter a valid selling price.");
        return;
      }
      const calculatedPricePaise = Math.round(sellingPriceRupees * 100);
      if (data.active !== false && calculatedPricePaise <= 0) {
        toast.error("Published products need a selling price greater than ₹0.");
        return;
      }

      const parsedMrp = mrpRupees.trim() ? Number(mrpRupees) : null;
      const calculatedMrpPaise =
        parsedMrp !== null && Number.isFinite(parsedMrp) && parsedMrp >= 0
          ? Math.round(parsedMrp * 100)
          : null;

      const generatedSku = data.sku?.trim() || `SKU-${createUuid().slice(0, 8).toUpperCase()}`;
      const selectedCategoryId =
        data.category_id || (categories.length > 0 ? categories[0].id : null);

      if (!selectedCategoryId) {
        toast.error("Please create or select a Category first.");
        return;
      }

      const {
        stock_qty: _ignoredStock,
        variant_group_id: _variantGroupId,
        variant_label: _variantLabel,
        category_ids: _categoryIds,
        other_names: otherNames,
        price_display_qty: displayQty,
        product_categories: _productCategories,
        image_path: rawImagePath,
        ...productFields
      } = data as ProductWithCategory;
      const selectedGroupId = data.variant_group_id?.trim() || null;
      const variantLabel =
        data.variant_label?.trim() || (isWeighted ? null : data.pack_size_label?.trim() || null);
      const supportsGrouping = products.some((product) =>
        Object.prototype.hasOwnProperty.call(product, "variant_group_id"),
      );
      // Only send columns that exist in this database. Older deployments that
      // have not run 20261023000001 must keep saving ordinary products.
      const groupingFields = supportsGrouping
        ? { variant_group_id: selectedGroupId, variant_label: variantLabel }
        : {};
      // Same rule for other names, added by 20261222000001.
      const supportsOtherNames = products.some((product) =>
        Object.prototype.hasOwnProperty.call(product, "other_names"),
      );
      // And for the display weight, added by 20261224000001.
      const supportsDisplayWeight = products.some((product) =>
        Object.prototype.hasOwnProperty.call(product, "price_display_qty"),
      );
      if (isWeighted && displayQty && !supportsDisplayWeight) {
        toast.error("The display weight needs database update 20261224000001 first.");
        return;
      }
      const payload: Record<string, unknown> = {
        ...productFields,
        ...(supportsOtherNames ? { other_names: otherNames ?? [] } : {}),
        ...(supportsDisplayWeight
          ? { price_display_qty: isWeighted ? (displayQty ?? null) : null }
          : {}),
        sku: generatedSku,
        description: data.description?.trim() || null,
        image_path: rawImagePath?.trim() || null,
        category_id: selectedCategoryId,
        quantity_type: isWeighted ? "WEIGHTED" : "PACKED",
        price_paise: calculatedPricePaise,
        mrp_paise: calculatedMrpPaise,
        // price_basis_qty, unit_label, step_qty, min_qty and low_stock_threshold are
        // NOT forced here: they come from the form, so editing a product keeps the
        // values it was saved with (a per-100 g coriander listing stays per 100 g, a
        // 250 g minimum stays 250 g) instead of silently rewriting them to the
        // defaults for its quantity type.
        pack_size_label: isWeighted ? null : data.pack_size_label || "1 pc",
        max_qty: data.max_qty || null,
        ...groupingFields,
      };

      if (supportsGrouping && selectedGroupId) {
        const groupTarget = products.find(
          (product) => (product.variant_group_id ?? product.id) === selectedGroupId,
        );
        if (groupTarget && !groupTarget.variant_group_id) {
          const { error: groupError } = await supabase
            .from("products")
            .update({
              variant_group_id: groupTarget.id,
              variant_label:
                groupTarget.variant_label || groupTarget.pack_size_label || groupTarget.name,
            })
            .eq("id", groupTarget.id);
          if (groupError) throw groupError;
        }
      }

      let savedProductId: string | null = editingId;

      if (editingId) {
        const previousImage = products.find((p) => p.id === editingId)?.image_path;
        const { error } = await supabase.from("products").update(payload).eq("id", editingId);
        if (error) throw error;

        const previousPath = managedImagePath(previousImage);
        const nextPath = managedImagePath(rawImagePath);
        if (previousPath && previousPath !== nextPath) {
          await supabase.storage.from(PRODUCT_IMAGE_BUCKET).remove([previousPath]);
        }
        toast.success("Product updated successfully!");
      } else {
        const { data: inserted, error } = await supabase
          .from("products")
          .insert(payload)
          .select("id")
          .single();
        if (error) throw error;
        savedProductId = inserted.id;
        const initialStockQty = isWeighted
          ? Math.round((stockInput || 0) * 1000)
          : Math.round(stockInput || 0);
        let stockWarning: string | null = null;
        if (initialStockQty > 0) {
          const { data: stockResult, error: stockError } = await supabase.rpc("adjust_stock", {
            p_product_id: inserted.id,
            p_delta_qty: initialStockQty,
            p_reason: "manual_adjustment",
            p_note: "Initial stock on product creation",
          });
          if (stockError || stockResult?.error) {
            stockWarning =
              stockError?.message || stockResult?.message || "initial stock was not recorded";
          }
        }

        if (stockWarning) {
          toast.error(
            `Product created, but ${stockWarning}. Adjust the stock from Inventory → Adjust Stock.`,
          );
        } else {
          toast.success("Product created successfully!");
        }
      }
      // Category membership goes through the RPC so products.category_id and
      // product_categories cannot end up disagreeing - reports and coupon scope read the
      // primary while listings read the join table, and a silent split is invisible to the
      // manager. On a database that has not run 20261105000002 the function is absent; the
      // primary was already written above, so the product is still correct and only the extra
      // membership is unavailable. Either way the product save is not undone.
      if (savedProductId) {
        const wantedIds = Array.from(new Set([...(data.category_ids ?? []), selectedCategoryId]));
        const { error: categoryError } = await supabase.rpc("set_product_categories", {
          p_product_id: savedProductId,
          p_primary_category_id: selectedCategoryId,
          p_category_ids: wantedIds,
        });
        if (categoryError) {
          const detail = categoryError.message || "unknown error";
          if (/does not exist|Could not find the function|PGRST202|42883/i.test(detail)) {
            toast.error(
              "Product saved, but multi-category needs migration 20261105000002 - only the primary category was stored.",
            );
          } else {
            toast.error(`Product saved, but its categories were not updated: ${detail}`);
          }
        }
      }

      if (savedProductId) {
        try {
          const galleryError = await syncProductGallery(
            savedProductId,
            galleryPaths,
            originalGalleryPaths,
          );
          if (galleryError) {
            toast.error(`Product saved, but the gallery was not updated: ${galleryError}`);
          }
        } catch (galleryErr) {
          toast.error(
            `Product saved, but the gallery was not updated: ${
              galleryErr instanceof Error ? galleryErr.message : "unknown error"
            }`,
          );
        }
      }

      setEditingId(null);
      setCreating(false);
      setGalleryPaths([]);
      setOriginalGalleryPaths([]);
      form.reset();
      await fetchData();
    } catch (err) {
      toast.error(describeProductSaveError(err));
    }
  };

  const handleDelete = async (id: string) => {
    if (!canManage) {
      toast.error("Only a manager can archive products.");
      return;
    }
    if (!confirm("Archive this product? It will no longer be available for sale.")) return;
    const supabase = createClient();
    const { error } = await supabase.from("products").update({ active: false }).eq("id", id);
    if (error) {
      toast.error(error.message || "Failed to archive product");
      return;
    }
    toast.success("Product archived");
    await fetchData();
  };

  const startEdit = (prod: ProductWithCategory) => {
    if (!canManage) {
      toast.error("Only a manager can edit products.");
      return;
    }
    const isWeighted = prod.quantity_type?.toLowerCase() === "weighted";
    form.reset({
      ...prod,
      quantity_type: isWeighted ? "WEIGHTED" : "PACKED",
      max_qty: prod.max_qty || undefined,
      pack_size_label: prod.pack_size_label || undefined,
      category_ids: prod.category_ids?.length ? prod.category_ids : [prod.category_id],
    });
    setPriceRupees(prod.price_paise / 100);
    setMrpRupees(prod.mrp_paise ? (prod.mrp_paise / 100).toString() : "");
    setStockInput(isWeighted ? prod.stock_qty / 1000 : prod.stock_qty);
    const cover = prod.image_path?.trim();
    const gallery = (prod.product_images ?? [])
      .slice()
      .sort((a, b) => a.sort_order - b.sort_order)
      .map((image) => image.image_path?.trim())
      .filter((path): path is string => Boolean(path) && path !== cover);
    setGalleryPaths(gallery);
    setOriginalGalleryPaths(gallery);
    setEditingId(prod.id);
  };

  const cancelEdit = () => {
    setEditingId(null);
    setCreating(false);
    setMrpRupees("");
    setGalleryPaths([]);
    setOriginalGalleryPaths([]);
    form.reset();
  };

  const onDrop = async (acceptedFiles: File[]) => {
    const file = acceptedFiles[0];
    if (!file) return;
    if (!["image/jpeg", "image/png", "image/webp"].includes(file.type)) {
      toast.error("Use a JPEG, PNG or WebP image");
      return;
    }
    if (file.size > PRODUCT_IMAGE_MAX_BYTES) {
      toast.error("Max image size is 2 MB");
      return;
    }

    const extension =
      file.type === "image/png" ? "png" : file.type === "image/webp" ? "webp" : "jpg";
    const objectPath = `products/${createUuid()}.${extension}`;
    const supabase = createClient();
    setIsUploadingImage(true);
    try {
      const { error } = await supabase.storage.from(PRODUCT_IMAGE_BUCKET).upload(objectPath, file, {
        contentType: file.type,
        cacheControl: "31536000",
        upsert: false,
      });
      if (error) throw error;
      const { data } = supabase.storage.from(PRODUCT_IMAGE_BUCKET).getPublicUrl(objectPath);
      form.setValue("image_path", data.publicUrl, { shouldValidate: true, shouldDirty: true });
      toast.success("Image uploaded");
    } catch (err) {
      toast.error(err instanceof Error ? err.message : "Image upload failed");
    } finally {
      setIsUploadingImage(false);
    }
  };

  const { getRootProps, getInputProps, isDragActive } = useDropzone({
    onDrop,
    accept: { "image/jpeg": [], "image/png": [], "image/webp": [] },
    maxFiles: 1,
    maxSize: PRODUCT_IMAGE_MAX_BYTES,
    multiple: false,
    disabled: isUploadingImage,
  });

  const onDropGallery = async (acceptedFiles: File[]) => {
    if (acceptedFiles.length === 0) return;
    const remaining = PRODUCT_GALLERY_MAX_IMAGES - galleryPaths.length;
    if (remaining <= 0) {
      toast.error(`A product can have up to ${PRODUCT_GALLERY_MAX_IMAGES} extra photos.`);
      return;
    }
    const files = acceptedFiles.slice(0, remaining);
    if (files.length < acceptedFiles.length) {
      toast.error(`Only ${remaining} more photo${remaining === 1 ? "" : "s"} fit in the gallery.`);
    }
    const invalid = files.find(
      (file) =>
        !["image/jpeg", "image/png", "image/webp"].includes(file.type) ||
        file.size > PRODUCT_IMAGE_MAX_BYTES,
    );
    if (invalid) {
      toast.error("Each photo must be a JPEG, PNG or WebP under 2 MB.");
      return;
    }

    setIsUploadingGallery(true);
    const supabase = createClient();
    const uploaded: string[] = [];
    try {
      for (const file of files) {
        const extension =
          file.type === "image/png" ? "png" : file.type === "image/webp" ? "webp" : "jpg";
        const objectPath = `products/${createUuid()}.${extension}`;
        const { error } = await supabase.storage
          .from(PRODUCT_IMAGE_BUCKET)
          .upload(objectPath, file, {
            contentType: file.type,
            cacheControl: "31536000",
            upsert: false,
          });
        if (error) throw error;
        const { data } = supabase.storage.from(PRODUCT_IMAGE_BUCKET).getPublicUrl(objectPath);
        uploaded.push(data.publicUrl);
      }
      // With no cover yet, the first uploaded photo becomes the cover so product cards
      // are never blank while the product page has photos. The rest fill the gallery.
      let galleryUploads = uploaded;
      if (!form.getValues("image_path")?.trim() && uploaded.length > 0) {
        form.setValue("image_path", uploaded[0], { shouldValidate: true, shouldDirty: true });
        galleryUploads = uploaded.slice(1);
      }
      setGalleryPaths((current) =>
        [...current, ...galleryUploads].slice(0, PRODUCT_GALLERY_MAX_IMAGES),
      );
      toast.success(
        uploaded.length === 1 ? "Photo uploaded" : `${uploaded.length} photos uploaded`,
      );
    } catch (err) {
      if (uploaded.length > 0) {
        setGalleryPaths((current) =>
          [...current, ...uploaded].slice(0, PRODUCT_GALLERY_MAX_IMAGES),
        );
      }
      toast.error(
        uploaded.length > 0
          ? `${uploaded.length} photo${uploaded.length === 1 ? "" : "s"} uploaded, then the upload stopped: ${
              err instanceof Error ? err.message : "unknown error"
            }`
          : err instanceof Error
            ? err.message
            : "Photo upload failed",
      );
    } finally {
      setIsUploadingGallery(false);
    }
  };

  const galleryDropzone = useDropzone({
    onDrop: onDropGallery,
    accept: { "image/jpeg": [], "image/png": [], "image/webp": [] },
    maxFiles: PRODUCT_GALLERY_MAX_IMAGES,
    maxSize: PRODUCT_IMAGE_MAX_BYTES,
    multiple: true,
    disabled: isUploadingGallery,
  });

  const moveGalleryPhoto = (index: number, direction: -1 | 1) => {
    setGalleryPaths((current) => {
      const next = [...current];
      const target = index + direction;
      if (target < 0 || target >= next.length) return current;
      [next[index], next[target]] = [next[target], next[index]];
      return next;
    });
  };

  const filteredProducts = products.filter(
    (p) =>
      (p.name || "").toLowerCase().includes(search.toLowerCase()) ||
      (p.sku || "").toLowerCase().includes(search.toLowerCase()) ||
      (p.other_names ?? []).some((name) => name.includes(search.toLowerCase())),
  );

  const groupOptions = (() => {
    const groups = new Map<string, { id: string; name: string; count: number }>();
    for (const product of products) {
      const key = product.variant_group_id ?? product.id;
      if (product.id === editingId && !product.variant_group_id) continue;
      const existing = groups.get(key);
      if (existing) {
        existing.count += 1;
        if (product.name.length < existing.name.length) existing.name = product.name;
      } else {
        groups.set(key, { id: key, name: product.name, count: 1 });
      }
    }
    return Array.from(groups.values()).sort((a, b) => a.name.localeCompare(b.name));
  })();

  if (loading) {
    return (
      <div className="flex items-center justify-center h-64">
        <Loader2 className="h-8 w-8 animate-spin text-primary-600" />
        <span className="sr-only">Loading products</span>
      </div>
    );
  }

  if (loadError) {
    return (
      <div className="rounded-2xl border border-red-200 bg-red-50 p-6 text-center">
        <AlertCircle className="mx-auto h-8 w-8 text-red-600" />
        <h2 className="mt-2 text-base font-bold text-red-900">Could not load the catalogue</h2>
        <p className="mt-1 text-sm text-red-700">{loadError}</p>
        <button
          type="button"
          onClick={() => {
            setLoading(true);
            void fetchData();
          }}
          className="mt-4 rounded-xl bg-red-600 px-4 py-2 text-sm font-bold text-white hover:bg-red-700"
        >
          Retry
        </button>
      </div>
    );
  }

  return (
    <div className="w-full space-y-6">
      {/* Search & Action Bar */}
      <div className="flex flex-col sm:flex-row items-stretch sm:items-center justify-between gap-4 bg-white p-4 rounded-2xl border border-slate-200 shadow-sm">
        <div className="relative flex-1 max-w-md">
          <Search className="absolute left-3.5 top-1/2 -translate-y-1/2 h-4 w-4 text-slate-400" />
          <input
            type="text"
            placeholder="Search products by name or SKU..."
            value={search}
            onChange={(e) => setSearch(e.target.value)}
            className="w-full pl-10 pr-4 py-2 bg-slate-50 border border-slate-300 rounded-xl text-sm focus:outline-none focus:ring-2 focus:ring-primary-500 focus:bg-white transition-all"
          />
        </div>

        {canManage && (
          <button
            onClick={() => {
              setCreating(true);
              form.reset({
                sku: "",
                name: "",
                description: "",
                other_names: [],
                category_id: categories.length > 0 ? categories[0].id : "",
                category_ids: categories.length > 0 ? [categories[0].id] : [],
                image_path: "",
                quantity_type: "PACKED",
                price_paise: 10000,
                price_basis_qty: 1,
                unit_label: "pack",
                pack_size_label: "1 pc",
                step_qty: 1,
                min_qty: 1,
                max_qty: null,
                stock_qty: 50,
                low_stock_threshold: 5,
                active: true,
                available: true,
              });
              setPriceRupees(100);
              setStockInput(50);
              setGalleryPaths([]);
              setOriginalGalleryPaths([]);
            }}
            disabled={categories.length === 0}
            title={categories.length === 0 ? "Create a category first" : "Add a new product"}
            className="flex items-center justify-center gap-2 px-5 py-2.5 bg-primary-600 hover:bg-primary-700 disabled:cursor-not-allowed disabled:opacity-50 text-white text-sm font-bold rounded-xl shadow-md transition-all"
          >
            <Plus className="h-4 w-4" /> Add New Product
          </button>
        )}
      </div>

      {canManage && categories.length === 0 && (
        <div className="flex items-center gap-3 p-4 bg-amber-50 border border-amber-200 rounded-2xl text-amber-800 text-sm font-semibold">
          <AlertCircle className="h-5 w-5 text-amber-600 flex-shrink-0" />
          <span>
            No categories found in store. Please switch to the <strong>Categories</strong> tab to
            create a category first.
          </span>
        </div>
      )}

      {creating && (
        <ProductFormCard
          form={form}
          categories={categories}
          onSubmit={onSubmit}
          onCancel={cancelEdit}
          title="Create New Product"
          getRootProps={getRootProps}
          getInputProps={getInputProps}
          isDragActive={isDragActive}
          isUploadingImage={isUploadingImage}
          galleryPaths={galleryPaths}
          getGalleryRootProps={galleryDropzone.getRootProps}
          getGalleryInputProps={galleryDropzone.getInputProps}
          isGalleryDragActive={galleryDropzone.isDragActive}
          isUploadingGallery={isUploadingGallery}
          onRemoveGalleryPhoto={(index) =>
            setGalleryPaths((current) => current.filter((_, i) => i !== index))
          }
          onMoveGalleryPhoto={moveGalleryPhoto}
          priceRupees={priceRupees}
          setPriceRupees={setPriceRupees}
          mrpRupees={mrpRupees}
          setMrpRupees={setMrpRupees}
          stockInput={stockInput}
          setStockInput={setStockInput}
          watchedQuantityType={watchedQuantityType}
          groupOptions={groupOptions}
          nameSources={nameSources}
          isEditing={false}
        />
      )}

      {/* Products Table */}
      <div className="w-full bg-white rounded-2xl border border-slate-200 overflow-hidden shadow-sm">
        <div className="overflow-x-auto w-full">
          <table className="w-full text-left border-collapse min-w-[700px]">
            <thead className="bg-slate-50 border-b border-slate-200 text-xs font-bold text-slate-500 uppercase tracking-wider">
              <tr>
                <th className="px-4 py-3.5">Image</th>
                <th className="px-4 py-3.5">Product Name & SKU</th>
                <th className="px-4 py-3.5">Category</th>
                <th className="px-4 py-3.5">Quantity Type</th>
                <th className="px-4 py-3.5">Selling Price (₹)</th>
                <th className="px-4 py-3.5">Stock</th>
                <th className="px-4 py-3.5">Status</th>
                {canManage && <th className="px-4 py-3.5 text-right">Actions</th>}
              </tr>
            </thead>
            <tbody className="divide-y divide-slate-200 text-sm text-slate-700">
              {filteredProducts.map((prod) => {
                const isWeighted = prod.quantity_type?.toLowerCase() === "weighted";
                return (
                  <tr
                    key={prod.id}
                    className={
                      editingId === prod.id
                        ? "bg-primary-50/50"
                        : "hover:bg-slate-50/80 transition-colors"
                    }
                  >
                    {editingId === prod.id ? (
                      <td colSpan={canManage ? 8 : 7} className="p-4">
                        <ProductFormCard
                          form={form}
                          categories={categories}
                          onSubmit={onSubmit}
                          onCancel={cancelEdit}
                          title="Edit Product"
                          getRootProps={getRootProps}
                          getInputProps={getInputProps}
                          isDragActive={isDragActive}
                          isUploadingImage={isUploadingImage}
                          galleryPaths={galleryPaths}
                          getGalleryRootProps={galleryDropzone.getRootProps}
                          getGalleryInputProps={galleryDropzone.getInputProps}
                          isGalleryDragActive={galleryDropzone.isDragActive}
                          isUploadingGallery={isUploadingGallery}
                          onRemoveGalleryPhoto={(index) =>
                            setGalleryPaths((current) => current.filter((_, i) => i !== index))
                          }
                          onMoveGalleryPhoto={moveGalleryPhoto}
                          priceRupees={priceRupees}
                          setPriceRupees={setPriceRupees}
                          mrpRupees={mrpRupees}
                          setMrpRupees={setMrpRupees}
                          stockInput={stockInput}
                          setStockInput={setStockInput}
                          watchedQuantityType={watchedQuantityType}
                          groupOptions={groupOptions}
                          nameSources={nameSources}
                          isEditing
                        />
                      </td>
                    ) : (
                      <>
                        <td className="px-4 py-3">
                          <SafeImage
                            src={prod.image_path}
                            alt={prod.name}
                            className="h-12 w-12 object-contain p-1 rounded-xl border border-slate-200 bg-white shadow-xs"
                            fallback={
                              <div className="flex h-12 w-12 items-center justify-center rounded-xl border border-slate-200 bg-slate-100">
                                <Package className="h-6 w-6 text-slate-400" aria-hidden="true" />
                              </div>
                            }
                          />
                        </td>
                        <td className="px-4 py-3">
                          <p className="font-bold text-slate-900">{prod.name}</p>
                          <div className="flex flex-wrap items-center gap-2">
                            <p className="text-xs text-slate-500 font-mono">{prod.sku}</p>
                            {prod.variant_group_id && (
                              <span className="rounded-full bg-primary-100 px-2 py-0.5 text-[10px] font-bold text-primary-700">
                                GROUPED{prod.variant_label ? ` · ${prod.variant_label}` : ""}
                              </span>
                            )}
                          </div>
                        </td>
                        <td className="px-4 py-3">
                          <div className="flex flex-wrap gap-1">
                            {(prod.category_ids?.length
                              ? prod.category_ids
                              : prod.category_id
                                ? [prod.category_id]
                                : []
                            ).map((cid) => {
                              const isPrimary = cid === prod.category_id;
                              // The `categories` state holds active categories only, so a
                              // deactivated membership would otherwise be labelled "General",
                              // which reads like a real category rather than a missing one.
                              const name = categories.find((c) => c.id === cid)?.name;
                              return (
                                <span
                                  key={cid}
                                  title={isPrimary ? "Primary category" : "Additional category"}
                                  className={cn(
                                    "text-xs font-semibold px-2.5 py-1 rounded-lg",
                                    isPrimary
                                      ? "text-slate-700 bg-slate-200"
                                      : "text-slate-600 bg-slate-100",
                                  )}
                                >
                                  {name || "Inactive category"}
                                </span>
                              );
                            })}
                          </div>
                        </td>
                        <td className="px-4 py-3">
                          <span
                            className={cn(
                              "inline-flex items-center gap-1 px-2.5 py-0.5 text-xs font-bold rounded-full",
                              isWeighted
                                ? "bg-blue-100 text-blue-800"
                                : "bg-primary-100 text-primary-800",
                            )}
                          >
                            {isWeighted ? (
                              <Weight className="h-3 w-3" />
                            ) : (
                              <Layers className="h-3 w-3" />
                            )}
                            {isWeighted ? "WEIGHTED (g/kg)" : "PACKED (1 pc)"}
                          </span>
                        </td>
                        <td className="px-4 py-3 font-semibold text-slate-900">
                          <div>
                            ₹{(prod.price_paise / 100).toFixed(2)}
                            <span className="text-xs text-slate-400 ml-1">
                              / {isWeighted ? "1 kg" : prod.unit_label || "1 pc"}
                            </span>
                          </div>
                          {isWeighted && prod.price_display_qty && (
                            <div className="text-xs font-normal text-slate-500">
                              Shown as{" "}
                              {shownWeightPrice(
                                prod.price_paise,
                                prod.price_basis_qty,
                                prod.price_display_qty,
                              )}
                            </div>
                          )}
                          {prod.mrp_paise && prod.mrp_paise > prod.price_paise && (
                            <div className="text-xs text-slate-400 line-through">
                              MRP ₹{(prod.mrp_paise / 100).toFixed(2)}
                            </div>
                          )}
                        </td>
                        <td className="px-4 py-3">
                          <span
                            className={cn(
                              "font-bold text-sm",
                              prod.stock_qty <= prod.low_stock_threshold && prod.stock_qty > 0
                                ? "text-amber-600"
                                : prod.stock_qty === 0
                                  ? "text-red-600"
                                  : "text-slate-900",
                            )}
                          >
                            {isWeighted
                              ? `${(prod.stock_qty / 1000).toFixed(1)} kg`
                              : `${prod.stock_qty} pcs`}
                          </span>
                        </td>
                        <td className="px-4 py-3">
                          <span
                            className={cn(
                              "inline-flex items-center px-2.5 py-0.5 text-xs font-bold rounded-full",
                              prod.active
                                ? prod.available
                                  ? "bg-primary-100 text-primary-800"
                                  : "bg-amber-100 text-amber-800"
                                : "bg-slate-100 text-slate-600",
                            )}
                          >
                            {prod.active
                              ? prod.available
                                ? "Available"
                                : "Unavailable"
                              : "Archived"}
                          </span>
                        </td>
                        {canManage && (
                          <td className="px-4 py-3 text-right">
                            <div className="flex items-center justify-end gap-1">
                              <button
                                onClick={() => startEdit(prod)}
                                className="p-2 text-slate-500 hover:text-slate-900 hover:bg-slate-100 rounded-lg transition-colors"
                                aria-label={`Edit ${prod.name}`}
                              >
                                <Edit className="h-4 w-4" />
                              </button>
                              <button
                                onClick={() => handleDelete(prod.id)}
                                className="p-2 text-slate-500 hover:text-red-600 hover:bg-red-50 rounded-lg transition-colors"
                                aria-label={`Archive ${prod.name}`}
                              >
                                <Trash2 className="h-4 w-4" />
                              </button>
                            </div>
                          </td>
                        )}
                      </>
                    )}
                  </tr>
                );
              })}
            </tbody>
          </table>
        </div>
        {filteredProducts.length === 0 && (
          <div className="p-12 text-center text-slate-400 font-medium">
            {search
              ? "No products match this search."
              : canManage
                ? "No products found in catalogue. Click + Add New Product above to add one."
                : "No products found in catalogue."}
          </div>
        )}
      </div>

      <Toaster position="top-right" />
    </div>
  );
}

function ProductFormCard({
  form,
  categories,
  onSubmit,
  onCancel,
  title,
  getRootProps,
  getInputProps,
  isDragActive,
  isUploadingImage,
  galleryPaths,
  getGalleryRootProps,
  getGalleryInputProps,
  isGalleryDragActive,
  isUploadingGallery,
  onRemoveGalleryPhoto,
  onMoveGalleryPhoto,
  priceRupees,
  setPriceRupees,
  mrpRupees,
  setMrpRupees,
  stockInput,
  setStockInput,
  watchedQuantityType,
  groupOptions,
  nameSources,
  isEditing,
}: {
  form: ReturnType<typeof useForm<ProductInput, unknown, Product>>;
  categories: { id: string; name: string }[];
  onSubmit: (data: Product) => void;
  onCancel: () => void;
  title: string;
  getRootProps: () => DropzoneRootProps;
  getInputProps: () => DropzoneInputProps;
  isDragActive: boolean;
  isUploadingImage: boolean;
  galleryPaths: string[];
  getGalleryRootProps: () => DropzoneRootProps;
  getGalleryInputProps: () => DropzoneInputProps;
  isGalleryDragActive: boolean;
  isUploadingGallery: boolean;
  onRemoveGalleryPhoto: (index: number) => void;
  onMoveGalleryPhoto: (index: number, direction: -1 | 1) => void;
  priceRupees: number;
  setPriceRupees: (val: number) => void;
  mrpRupees: string;
  setMrpRupees: (val: string) => void;
  stockInput: number;
  setStockInput: (val: number) => void;
  watchedQuantityType: string;
  groupOptions: { id: string; name: string; count: number }[];
  nameSources: NameSources;
  isEditing: boolean;
}) {
  const isWeighted = watchedQuantityType?.toLowerCase() === "weighted";
  const imagePath = form.watch("image_path");
  const errors = form.formState.errors;
  const primaryCategoryId = form.watch("category_id");
  const selectedCategoryIds = form.watch("category_ids") ?? [];
  const quantityTypeRegister = form.register("quantity_type");
  const stepQty = form.watch("step_qty");
  const shownPriceText = shownWeightPrice(
    Math.round((Number.isFinite(priceRupees) ? priceRupees : 0) * 100),
    form.watch("price_basis_qty"),
    form.watch("price_display_qty"),
  );

  /**
   * Unit defaults for a quantity type, applied only when the manager actually picks a
   * type - never on `form.reset()`. That distinction is what lets editing keep a
   * product's saved price basis, unit label, step and minimum instead of overwriting
   * them with the defaults for its type.
   */
  const applyQuantityTypeDefaults = (value: string) => {
    const weighted = value?.toLowerCase() === "weighted";
    form.setValue("price_basis_qty", weighted ? 1000 : 1);
    form.setValue("price_display_qty", null);
    form.setValue("unit_label", weighted ? "kg" : "pack");
    form.setValue("step_qty", weighted ? 10 : 1);
    form.setValue("min_qty", weighted ? 100 : 1);
    form.setValue("pack_size_label", weighted ? null : "1 pc");
    form.setValue("low_stock_threshold", weighted ? 5000 : 5);
  };

  /**
   * Membership and primary are one set: the primary is always a member, and at least one
   * category must survive. Ticking is free; unchecking the primary moves it to the first
   * remaining selection, and unchecking the last box is refused. That keeps the form unable
   * to produce a state the RPC would have to reject, instead of letting a manager submit a
   * product with no category and read an error after the save.
   */
  const toggleCategory = (id: string, on: boolean) => {
    const next = on
      ? Array.from(new Set([...selectedCategoryIds, id]))
      : selectedCategoryIds.filter((x) => x !== id);

    if (next.length === 0) {
      form.setValue("category_ids", primaryCategoryId ? [primaryCategoryId] : [], {
        shouldValidate: true,
      });
      return;
    }

    form.setValue("category_ids", next, { shouldValidate: true, shouldDirty: true });

    if (!next.includes(primaryCategoryId)) {
      form.setValue("category_id", next[0], { shouldValidate: true, shouldDirty: true });
    }
  };

  const onInvalid = (formErrors: FieldErrors<ProductInput>) => {
    const first = Object.values(formErrors).find((error) => Boolean(error?.message));
    toast.error(first?.message ? String(first.message) : "Please fix the highlighted fields.");
  };

  return (
    <div className="bg-white border border-primary-300 rounded-3xl p-6 shadow-xl space-y-6 w-full">
      <div className="flex items-center justify-between border-b border-slate-100 pb-3">
        <div className="flex items-center gap-2">
          <Package className="h-5 w-5 text-primary-600" />
          <h3 className="text-lg font-extrabold text-slate-900">{title}</h3>
        </div>
        <button
          type="button"
          onClick={onCancel}
          className="p-1.5 text-slate-400 hover:text-slate-600 rounded-lg hover:bg-slate-100"
          aria-label="Close product form"
        >
          <X className="h-5 w-5" />
        </button>
      </div>

      <form onSubmit={form.handleSubmit(onSubmit, onInvalid)} className="space-y-5" noValidate>
        {/* Step 1: Select Quantity Type First */}
        <div className="p-4 bg-primary-50/60 border border-primary-200 rounded-2xl space-y-2">
          <label className="block text-xs font-bold text-primary-900 uppercase tracking-wider">
            Step 1: Select Quantity Type First *
          </label>
          <div className="grid grid-cols-1 sm:grid-cols-2 gap-3">
            <label
              className={cn(
                "flex items-center gap-3 p-3.5 border-2 rounded-xl cursor-pointer transition-all",
                !isWeighted
                  ? "border-primary-600 bg-white shadow-sm"
                  : "border-slate-200 bg-slate-50 hover:bg-white",
              )}
            >
              <input
                type="radio"
                value="PACKED"
                {...quantityTypeRegister}
                onChange={(event) => {
                  quantityTypeRegister.onChange(event);
                  applyQuantityTypeDefaults(event.target.value);
                }}
                className="h-4 w-4 text-primary-600 focus:ring-primary-500"
              />
              <div className="flex flex-col">
                <span className="text-sm font-bold text-slate-900">
                  📦 Packed Unit (1 Pc / Pack)
                </span>
                <span className="text-xs text-slate-500">
                  Priced per single piece/pack (e.g., Atta 5kg, Biscuits, Oil 1L)
                </span>
              </div>
            </label>

            <label
              className={cn(
                "flex items-center gap-3 p-3.5 border-2 rounded-xl cursor-pointer transition-all",
                isWeighted
                  ? "border-primary-600 bg-white shadow-sm"
                  : "border-slate-200 bg-slate-50 hover:bg-white",
              )}
            >
              <input
                type="radio"
                value="WEIGHTED"
                {...quantityTypeRegister}
                onChange={(event) => {
                  quantityTypeRegister.onChange(event);
                  applyQuantityTypeDefaults(event.target.value);
                }}
                className="h-4 w-4 text-primary-600 focus:ring-primary-500"
              />
              <div className="flex flex-col">
                <span className="text-sm font-bold text-slate-900">
                  ⚖️ Weighted (By 1 kg / Grams)
                </span>
                <span className="text-xs text-slate-500">
                  Priced per 1 kg. Customers can select custom weight in grams/kg.
                </span>
              </div>
            </label>
          </div>
          <FieldError message={errors.quantity_type?.message} />
        </div>

        {/* Product image */}
        <div className="space-y-2">
          <label className="block text-xs font-semibold text-slate-700">
            Cover image (product cards)
          </label>
          <div
            {...getRootProps()}
            className={cn(
              "flex cursor-pointer flex-col items-center justify-center gap-2 rounded-2xl border-2 border-dashed p-6 text-center transition-colors",
              isDragActive
                ? "border-primary-500 bg-primary-50"
                : "border-slate-300 bg-slate-50 hover:bg-white",
              isUploadingImage && "cursor-wait opacity-70",
            )}
          >
            <input {...getInputProps()} />
            <SafeImage
              src={imagePath}
              alt="Product image preview"
              className="h-28 w-28 rounded-xl border border-slate-200 object-contain p-2 bg-white"
              fallback={
                <div className="flex h-14 w-14 items-center justify-center rounded-full bg-primary-100">
                  <ImageIcon className="h-7 w-7 text-primary-600" aria-hidden="true" />
                </div>
              }
            />
            <p className="text-sm font-semibold text-slate-700" aria-live="polite">
              {isUploadingImage
                ? "Uploading image..."
                : imagePath
                  ? "Drop or click to replace"
                  : "Drop or click to upload"}
            </p>
            <p className="text-xs text-slate-500">JPEG, PNG or WebP · max 2 MB</p>
          </div>
          <div className="flex items-center justify-between gap-3">
            <p className="text-[11px] text-slate-500">Shown to customers in the Android app.</p>
            {imagePath && (
              <button
                type="button"
                onClick={() => form.setValue("image_path", "", { shouldDirty: true })}
                className="text-xs font-semibold text-red-600 hover:underline"
              >
                Remove image
              </button>
            )}
          </div>
          <div>
            <label
              htmlFor="product-image-url"
              className="mb-1 block text-xs font-semibold text-slate-700"
            >
              Or paste a public image URL
            </label>
            <input
              id="product-image-url"
              {...form.register("image_path")}
              type="text"
              inputMode="url"
              placeholder="https://example.com/product.jpg"
              className="w-full rounded-xl border border-slate-300 bg-slate-50 px-3.5 py-2.5 text-sm text-slate-900 focus:ring-2 focus:ring-primary-500"
            />
            <p className="mt-1 text-[11px] text-slate-500">
              Must be a public https URL. Uploading a file above replaces this value.
            </p>
          </div>
          {imagePath?.startsWith("data:") && (
            <p
              role="status"
              className="rounded-lg bg-amber-50 px-3 py-2 text-xs font-medium text-amber-800"
            >
              This image was saved inline by an older upload and is not shown in the Android app.
              Upload it again to publish it.
            </p>
          )}
        </div>

        {/* Extra gallery photos */}
        <div className="space-y-3">
          <div>
            <label className="block text-xs font-semibold text-slate-700">
              More photos (optional)
            </label>
            <p className="mt-1 text-[11px] text-slate-500">
              Shown after the cover on the product page. The first cover image above is what
              customers see on product cards.
            </p>
          </div>
          {galleryPaths.length > 0 && (
            <ul className="grid grid-cols-2 gap-3 sm:grid-cols-4">
              {galleryPaths.map((path, index) => (
                <li
                  key={`${path}-${index}`}
                  className="relative rounded-xl border border-slate-200 bg-white p-2"
                >
                  <SafeImage
                    src={path}
                    alt={`Gallery photo ${index + 1}`}
                    className="h-24 w-full rounded-lg object-contain"
                    fallback={
                      <div className="flex h-24 w-full items-center justify-center rounded-lg bg-slate-100">
                        <Images className="h-6 w-6 text-slate-400" aria-hidden="true" />
                      </div>
                    }
                  />
                  <div className="mt-2 flex items-center justify-between gap-1">
                    <div className="flex items-center gap-1">
                      <button
                        type="button"
                        onClick={() => onMoveGalleryPhoto(index, -1)}
                        disabled={index === 0}
                        aria-label={`Move photo ${index + 1} earlier`}
                        className="rounded-lg p-1 text-slate-500 hover:bg-slate-100 disabled:opacity-30"
                      >
                        <ChevronLeft className="h-4 w-4" />
                      </button>
                      <button
                        type="button"
                        onClick={() => onMoveGalleryPhoto(index, 1)}
                        disabled={index === galleryPaths.length - 1}
                        aria-label={`Move photo ${index + 1} later`}
                        className="rounded-lg p-1 text-slate-500 hover:bg-slate-100 disabled:opacity-30"
                      >
                        <ChevronRight className="h-4 w-4" />
                      </button>
                    </div>
                    <button
                      type="button"
                      onClick={() => onRemoveGalleryPhoto(index)}
                      aria-label={`Remove photo ${index + 1}`}
                      className="rounded-lg px-2 py-1 text-xs font-semibold text-red-600 hover:bg-red-50"
                    >
                      Remove
                    </button>
                  </div>
                </li>
              ))}
            </ul>
          )}
          <div
            {...getGalleryRootProps()}
            className={cn(
              "flex cursor-pointer flex-col items-center justify-center gap-2 rounded-2xl border-2 border-dashed p-5 text-center transition-colors",
              isGalleryDragActive
                ? "border-primary-500 bg-primary-50"
                : "border-slate-300 bg-slate-50 hover:bg-white",
              isUploadingGallery && "cursor-wait opacity-70",
            )}
          >
            <input {...getGalleryInputProps()} />
            <Images className="h-6 w-6 text-primary-600" aria-hidden="true" />
            <p className="text-sm font-semibold text-slate-700" aria-live="polite">
              {isUploadingGallery
                ? "Uploading photos..."
                : galleryPaths.length >= PRODUCT_GALLERY_MAX_IMAGES
                  ? "Gallery is full"
                  : "Drop or click to add photos"}
            </p>
            <p className="text-xs text-slate-500">
              Up to {PRODUCT_GALLERY_MAX_IMAGES} photos · JPEG, PNG or WebP · max 2 MB each
            </p>
          </div>
        </div>

        {/* Step 2: Product Name, Category & Dynamic Pricing */}
        <div className="grid grid-cols-1 md:grid-cols-2 lg:grid-cols-3 gap-4">
          <div>
            <label
              htmlFor="product-name"
              className="block text-xs font-semibold text-slate-700 mb-1"
            >
              Product Name *
            </label>
            <input
              id="product-name"
              {...form.register("name")}
              aria-required="true"
              aria-invalid={Boolean(errors.name)}
              aria-describedby={errors.name ? "product-name-error" : undefined}
              className={cn(
                "w-full px-3.5 py-2.5 bg-slate-50 border rounded-xl text-slate-900 text-sm focus:ring-2 focus:ring-primary-500",
                errors.name ? "border-red-400" : "border-slate-300",
              )}
              placeholder={isWeighted ? "e.g. Fresh Red Onions" : "e.g. Aashirvaad Atta 5kg"}
            />
            <FieldError id="product-name-error" message={errors.name?.message} />
          </div>

          <div>
            <span
              id="product-categories-label"
              className="block text-xs font-semibold text-slate-700 mb-1"
            >
              Categories *
            </span>
            {categories.length === 0 && (
              <p className="text-xs text-slate-500">Create a category first.</p>
            )}
            <div
              role="group"
              aria-labelledby="product-categories-label"
              className="grid grid-cols-1 sm:grid-cols-2 gap-2"
            >
              {categories.map((c) => {
                const checked = selectedCategoryIds.includes(c.id);
                const isPrimary = primaryCategoryId === c.id;
                return (
                  <div
                    key={c.id}
                    className={cn(
                      "flex items-center gap-2 px-3 py-2 border rounded-xl text-sm",
                      checked ? "border-primary-400 bg-primary-50" : "border-slate-300 bg-slate-50",
                    )}
                  >
                    <input
                      type="checkbox"
                      id={`product-cat-${c.id}`}
                      checked={checked}
                      onChange={(e) => toggleCategory(c.id, e.target.checked)}
                      className="h-4 w-4 shrink-0 accent-primary-600"
                    />
                    <label htmlFor={`product-cat-${c.id}`} className="flex-1 text-slate-800">
                      {c.name}
                    </label>
                    <input
                      type="radio"
                      name="product-primary-category"
                      id={`product-primary-${c.id}`}
                      value={c.id}
                      checked={isPrimary}
                      disabled={!checked}
                      onChange={() =>
                        form.setValue("category_id", c.id, {
                          shouldValidate: true,
                          shouldDirty: true,
                        })
                      }
                      className="h-4 w-4 shrink-0 accent-primary-600"
                    />
                    <label
                      htmlFor={`product-primary-${c.id}`}
                      className={cn("text-xs", checked ? "text-slate-600" : "text-slate-400")}
                    >
                      Primary
                    </label>
                  </div>
                );
              })}
            </div>
            <p className="mt-1 text-xs text-slate-500">
              A product can be listed in several categories. The primary is the one reports and
              coupons use, and it always stays ticked.
            </p>
            <FieldError id="product-category-error" message={errors.category_id?.message} />
          </div>

          {groupOptions.length > 0 && (
            <div>
              <label
                htmlFor="product-group"
                className="block text-xs font-semibold text-slate-700 mb-1"
              >
                Group with another pack (optional)
              </label>
              <select
                id="product-group"
                {...form.register("variant_group_id", {
                  setValueAs: (value) => (value ? value : null),
                })}
                className="w-full px-3.5 py-2.5 bg-slate-50 border border-slate-300 rounded-xl text-slate-900 text-sm focus:ring-2 focus:ring-primary-500"
              >
                <option value="">Not grouped</option>
                {groupOptions.map((group) => (
                  <option key={group.id} value={group.id}>
                    {group.name}
                    {group.count > 1 ? ` (${group.count} packs)` : ""}
                  </option>
                ))}
              </select>
              <span className="text-[11px] text-slate-500 mt-1 block">
                Grouped packs appear on one customer product page; each pack keeps its own SKU,
                price and stock.
              </span>
            </div>
          )}

          <div>
            <label
              htmlFor="product-variant-label"
              className="block text-xs font-semibold text-slate-700 mb-1"
            >
              Pack selector label
            </label>
            <input
              id="product-variant-label"
              {...form.register("variant_label")}
              className="w-full px-3.5 py-2.5 bg-slate-50 border border-slate-300 rounded-xl text-slate-900 text-sm focus:ring-2 focus:ring-primary-500"
              placeholder="e.g. 500 g, 1 L, 5 kg"
            />
            <span className="text-[11px] text-slate-500 mt-1 block">
              Shown in the pack selector. Falls back to the pack size or unit.
            </span>
            <FieldError message={errors.variant_label?.message} />
          </div>

          <div>
            <label
              htmlFor="product-price"
              className="block text-xs font-semibold text-slate-700 mb-1"
            >
              {isWeighted ? "Selling Price per 1 kg (₹) *" : "Selling Price per 1 Pc / Pack (₹) *"}
            </label>
            <input
              id="product-price"
              type="number"
              min="0"
              step="0.01"
              value={Number.isFinite(priceRupees) ? priceRupees : ""}
              onChange={(e) => setPriceRupees(parseFloat(e.target.value) || 0)}
              aria-required="true"
              className="w-full px-3.5 py-2.5 bg-slate-50 border border-slate-300 rounded-xl text-slate-900 text-sm font-bold focus:ring-2 focus:ring-primary-500"
              placeholder={isWeighted ? "e.g. 60.00 per kg" : "e.g. 120.00 per pack"}
            />
            <span className="text-[11px] text-slate-500 mt-1 block">
              {isWeighted
                ? "Price entered is for 1 kilogram (1000g)"
                : "Price entered is for 1 unit / pack"}
            </span>
          </div>

          {isWeighted && (
            <div>
              <label
                htmlFor="product-display-qty"
                className="block text-xs font-semibold text-slate-700 mb-1"
              >
                Show the price for (grams)
              </label>
              <input
                id="product-display-qty"
                type="number"
                min="1"
                max="1000"
                step="1"
                aria-invalid={Boolean(errors.price_display_qty)}
                aria-describedby={
                  errors.price_display_qty
                    ? "product-display-qty-error"
                    : "product-display-qty-hint"
                }
                {...form.register("price_display_qty", {
                  setValueAs: (value) =>
                    value === "" || value === null || value === undefined ? null : Number(value),
                })}
                className={cn(
                  "w-full px-3.5 py-2.5 bg-slate-50 border rounded-xl text-slate-900 text-sm font-semibold focus:ring-2 focus:ring-primary-500",
                  errors.price_display_qty ? "border-red-400" : "border-slate-300",
                )}
                placeholder="Empty shows it per kg"
              />
              <span id="product-display-qty-hint" className="text-[11px] text-slate-500 mt-1 block">
                Customers see <strong>{shownPriceText}</strong>. Only the display changes: the
                basket, bills and stock still use the price per kg.
              </span>
              <FieldError
                id="product-display-qty-error"
                message={errors.price_display_qty?.message}
              />
            </div>
          )}

          <div>
            <label
              htmlFor="product-mrp"
              className="block text-xs font-semibold text-slate-700 mb-1"
            >
              MRP (Printed Maximum Retail Price ₹) (Optional)
            </label>
            <input
              id="product-mrp"
              type="number"
              min="0"
              step="0.01"
              value={mrpRupees}
              onChange={(e) => setMrpRupees(e.target.value)}
              className="w-full px-3.5 py-2.5 bg-slate-50 border border-slate-300 rounded-xl text-slate-900 text-sm font-semibold focus:ring-2 focus:ring-primary-500"
              placeholder="e.g. 150.00"
            />
            <span className="text-[11px] text-slate-500 mt-1 block">
              If higher than selling price, MRP is shown crossed-through in the customer app.
            </span>
          </div>

          <div>
            <label
              htmlFor="product-min-qty"
              className="block text-xs font-semibold text-slate-700 mb-1"
            >
              {isWeighted ? "Minimum quantity (grams) *" : "Minimum quantity (packs / pcs) *"}
            </label>
            <input
              id="product-min-qty"
              type="number"
              min={isWeighted ? stepQty : 1}
              step={isWeighted ? stepQty : 1}
              aria-required="true"
              aria-invalid={Boolean(errors.min_qty)}
              aria-describedby={errors.min_qty ? "product-min-qty-error" : "product-min-qty-hint"}
              {...form.register("min_qty", { valueAsNumber: true })}
              className={cn(
                "w-full px-3.5 py-2.5 bg-slate-50 border rounded-xl text-slate-900 text-sm font-semibold focus:ring-2 focus:ring-primary-500",
                errors.min_qty ? "border-red-400" : "border-slate-300",
              )}
              placeholder={isWeighted ? "e.g. 100 (100 g)" : "e.g. 1 (1 pack)"}
            />
            <span id="product-min-qty-hint" className="text-[11px] text-slate-500 mt-1 block">
              {isWeighted
                ? `Customers cannot order less than this. In grams, in steps of ${stepQty} g (e.g. 100, 250, 500).`
                : "Customers cannot order fewer packs than this. Leave at 1 to sell singles."}
            </span>
            <FieldError id="product-min-qty-error" message={errors.min_qty?.message} />
          </div>

          <div>
            <label
              htmlFor="product-stock"
              className="block text-xs font-semibold text-slate-700 mb-1"
            >
              {isWeighted
                ? "Available Stock (in Kilograms - kg) *"
                : "Available Stock (in Packs / Pcs) *"}
            </label>
            <input
              id="product-stock"
              type="number"
              min="0"
              value={Number.isFinite(stockInput) ? stockInput : ""}
              onChange={(e) => setStockInput(parseFloat(e.target.value) || 0)}
              disabled={isEditing}
              aria-required="true"
              className="w-full px-3.5 py-2.5 bg-slate-50 border border-slate-300 rounded-xl text-slate-900 text-sm font-semibold focus:ring-2 focus:ring-primary-500 disabled:cursor-not-allowed disabled:opacity-60"
              placeholder={isWeighted ? "e.g. 50 (50 kg)" : "e.g. 50 (50 pcs)"}
            />
            <span className="text-[11px] text-slate-500 mt-1 block">
              {isEditing
                ? "Stock can only be changed through Inventory → Adjust Stock"
                : isWeighted
                  ? "Initial stock in kg (e.g. 50 kg), recorded as an audited movement"
                  : "Initial quantity in packs, recorded as an audited movement"}
            </span>
          </div>

          {/* Only shown for PACKED items */}
          {!isWeighted && (
            <div>
              <label
                htmlFor="product-pack-size"
                className="block text-xs font-semibold text-slate-700 mb-1"
              >
                Pack size (weight / volume)
              </label>
              <input
                id="product-pack-size"
                {...form.register("pack_size_label")}
                className="w-full px-3.5 py-2.5 bg-slate-50 border border-slate-300 rounded-xl text-slate-900 text-sm focus:ring-2 focus:ring-primary-500"
                placeholder="e.g. 5 kg, 1 L, 200 g"
              />
              <span className="text-[11px] text-slate-500 mt-1 block">
                Weight or volume per single unit pack
              </span>
              <FieldError message={errors.pack_size_label?.message} />
            </div>
          )}

          <div>
            <label
              htmlFor="product-sku"
              className="block text-xs font-semibold text-slate-700 mb-1"
            >
              SKU (Auto-Generated if Blank)
            </label>
            <input
              id="product-sku"
              {...form.register("sku")}
              className="w-full px-3.5 py-2.5 bg-slate-50 border border-slate-300 rounded-xl text-slate-900 text-sm font-mono focus:ring-2 focus:ring-primary-500"
              placeholder="Auto-generated if left blank"
            />
            <span className="text-[11px] text-slate-500 mt-1 block">
              Each pack needs its own SKU. Use the pack-group field above to show sizes together.
            </span>
          </div>
        </div>

        <div>
          <label
            htmlFor="product-description"
            className="block text-xs font-semibold text-slate-700 mb-1"
          >
            Description (Optional)
          </label>
          <textarea
            id="product-description"
            {...form.register("description")}
            rows={2}
            className="w-full px-3.5 py-2.5 bg-slate-50 border border-slate-300 rounded-xl text-slate-900 text-sm focus:ring-2 focus:ring-primary-500"
            placeholder="Product details or highlights..."
          />
        </div>

        <OtherNamesField
          productName={form.watch("name") ?? ""}
          initial={form.getValues("other_names") ?? []}
          autoFill={!isEditing}
          sources={nameSources}
          error={form.formState.errors.other_names?.message}
          onChange={(names) => form.setValue("other_names", names, { shouldDirty: true })}
        />

        <fieldset className="rounded-2xl border border-slate-200 bg-slate-50 p-4">
          <legend className="px-1 text-xs font-bold uppercase tracking-wider text-slate-600">
            Store visibility
          </legend>
          <div className="mt-2 flex flex-col gap-3 sm:flex-row sm:gap-8">
            <label className="flex items-start gap-3 text-sm">
              <input
                type="checkbox"
                {...form.register("active")}
                className="mt-0.5 h-4 w-4 rounded border-slate-300 text-primary-600 focus:ring-primary-500"
              />
              <span>
                <span className="block font-semibold text-slate-900">Published</span>
                <span className="block text-xs text-slate-500">
                  Clear this to archive the product.
                </span>
              </span>
            </label>
            <label className="flex items-start gap-3 text-sm">
              <input
                type="checkbox"
                {...form.register("available")}
                className="mt-0.5 h-4 w-4 rounded border-slate-300 text-primary-600 focus:ring-primary-500"
              />
              <span>
                <span className="block font-semibold text-slate-900">Available to order</span>
                <span className="block text-xs text-slate-500">
                  Uncheck while the item is temporarily unavailable.
                </span>
              </span>
            </label>
          </div>
        </fieldset>

        <div className="flex items-center justify-end gap-3 pt-3 border-t border-slate-100">
          <button
            type="button"
            onClick={onCancel}
            className="px-4 py-2 border border-slate-300 rounded-xl text-sm font-semibold text-slate-700 hover:bg-slate-50"
          >
            Cancel
          </button>
          <button
            type="submit"
            disabled={isUploadingImage || isUploadingGallery}
            className="flex items-center gap-2 px-5 py-2.5 bg-primary-600 hover:bg-primary-700 disabled:cursor-not-allowed disabled:opacity-60 text-white text-sm font-bold rounded-xl shadow-md"
          >
            {isUploadingImage || isUploadingGallery ? (
              <Loader2 className="h-4 w-4 animate-spin" />
            ) : (
              <Save className="h-4 w-4" />
            )}
            {isUploadingImage || isUploadingGallery ? "Uploading..." : "Save Product"}
          </button>
        </div>
      </form>
    </div>
  );
}
