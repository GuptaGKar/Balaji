package com.balaji.provision.domain.model

import androidx.compose.runtime.Immutable
import kotlinx.serialization.Serializable

@Immutable
@Serializable
data class Cart(
    val items: List<CartItem> = emptyList()
) {
    companion object {
        fun empty(): Cart = Cart(emptyList())
    }
    
    val itemCount: Int
        get() = items.sumOf { it.qtyBase.toInt() }
    
    val isEmpty: Boolean
        get() = items.isEmpty()
}

@Immutable
@Serializable
data class CartItem(
    val productId: String,
    val qtyBase: Long
)

@Immutable
@Serializable
data class QuoteBreakdown(
    val lines: List<Line> = emptyList(),
    val itemSubtotalPaise: Long = 0,
    val discountPaise: Long = 0,
    val deliveryFeePaise: Long = 0,
    val feeRuleNote: String = "",
    val taxPaise: Long = 0,
    val grandTotalPaise: Long = 0,
    val belowChargeThreshold: Boolean = false,
    val amountToFreeDelivery: Long = 0,
    val couponCode: String? = null,
    val couponApplied: Boolean = false,
    val couponError: String? = null,
    /** Gifts the customer may pick one of, when a free-item coupon is applied. */
    val freeItemOptions: List<FreeItemOption> = emptyList(),
    val freeItemSelectedId: String? = null,
    val freeItemSelectionRequired: Boolean = false,
    val freeItemError: String? = null,
    /** MRP savings plus coupon discount, as the server counted them. */
    val savedPaise: Long = 0
) {

    @Immutable
    @Serializable
    data class FreeItemOption(
        val productId: String,
        val name: String,
        val imagePath: String? = null,
        val displayQty: String = "",
        val regularPricePaise: Long = 0,
        val claimable: Boolean = true
    )

    @Immutable
    @Serializable
    data class Line(
        val productId: String,
        val name: String,
        val qtyBase: Long,
        val displayQty: String,
        val unitPricePaise: Long,
        val lineTotalPaise: Long,
        val available: Boolean,
        val error: String?,
        val isFreeItem: Boolean = false,
        val mrpSavingsPaise: Long = 0
    )
}

/**
 * One coupon row returned by `list_available_coupons`. Every amount is computed by
 * the server; the app only chooses how to phrase it. Low-percentage percent coupons
 * (`showAsRupees`) are shown as a rupee amount off rather than a small percentage.
 */
@Immutable
@Serializable
data class AvailableCoupon(
    val code: String,
    val description: String = "",
    val discountType: String = "",
    val discountValue: Long = 0,
    val minOrderPaise: Long = 0,
    val maxDiscountPaise: Long? = null,
    val expiresAt: String? = null,
    val ownerOnly: Boolean = false,
    val source: String = "manual",
    val eligible: Boolean = false,
    val discountPaise: Long = 0,
    val displayAmountPaise: Long = 0,
    val deliverySavingsPaise: Long = 0,
    val showAsRupees: Boolean = false,
    val reason: String? = null,
    val freeItemOptions: List<QuoteBreakdown.FreeItemOption> = emptyList()
) {
    /** Short saving label, e.g. "₹40 off" for a low-percentage coupon. */
    val savingLabel: String
        get() = when {
            // The rupee amount is the server's own difference in delivery charge for this basket.
            discountType == "free_delivery" && deliverySavingsPaise > 0 ->
                "Free delivery · saves ${formatRupees(deliverySavingsPaise)}"
            discountType == "free_delivery" -> "Free delivery"
            discountType == "free_item" -> "Free item"
            showAsRupees && displayAmountPaise > 0 -> "${formatRupees(displayAmountPaise)} off"
            discountType == "percent_off" && discountValue > 0 -> "$discountValue% off"
            discountType == "rupees_off" && discountValue > 0 -> "${formatRupees(discountValue)} off"
            else -> description
        }
}

/** Result of loading the customer's available coupons for the current basket. */
data class AvailableCouponsResult(
    val coupons: List<AvailableCoupon> = emptyList(),
    val error: String? = null
)

@Immutable
@Serializable
data class Product(
    val id: String,
    val sku: String,
    val name: String,
    val description: String?,
    val categoryId: String,
    /**
     * Every category this product is listed under, always including [categoryId]. Listing,
     * category filters and category-name search read this; variant grouping, coupon scope and
     * reports keep reading [categoryId], which stays the product's primary category.
     * Empty on a database that has not run migration 20261105000001.
     */
    val categoryIds: Set<String> = emptySet(),
    val imagePath: String?,
    /**
     * Ordered gallery images from `product_images`, cover first when the backfill ran.
     * Empty on a database that has not run migration 20261203000001; [galleryImages]
     * then falls back to [imagePath] so an older store still shows its one image.
     */
    val imagePaths: List<String> = emptyList(),
    val quantityType: QuantityType,
    val pricePaise: Long,
    val mrpPaise: Long? = null,
    val priceBasisQty: Long,
    val unitLabel: String,
    val packSizeLabel: String?,
    val stepQty: Long,
    val minQty: Long,
    val maxQty: Long?,
    val stockQty: Long,
    val lowStockThreshold: Long,
    val active: Boolean,
    val available: Boolean,
    val variantGroupId: String? = null,
    val variantLabel: String? = null,
    /**
     * Persistent scannable barcode assigned by the label module. Null on a database
     * that has not run migration 20261214000001, or before the product is first printed.
     */
    val barcode: String? = null,
    /**
     * Grams a loose item's price is shown for, chosen by the manager: "₹50 / 10 g" instead of
     * "₹5,000 / kg". Only the shown… values below read it. What a line costs is always worked out
     * from [pricePaise] and [priceBasisQty].
     */
    val displayQty: Long? = null
) {
    /** The weight or pack the shown price is for. */
    val shownQty: Long
        get() = displayQty?.takeIf {
            // A price that would round to nothing is shown the usual way.
            quantityType == QuantityType.WEIGHTED && it > 0 &&
                lineTotalPaise(pricePaise, priceBasisQty, it) > 0
        } ?: priceBasisQty

    /** The price to show beside [priceUnitLabel] or [packLabel]. Never for a calculation. */
    val shownPricePaise: Long
        get() = shown(pricePaise)

    val shownMrpPaise: Long?
        get() = mrpPaise?.let(::shown)

    private fun shown(paise: Long): Long =
        if (shownQty == priceBasisQty) paise else lineTotalPaise(paise, priceBasisQty, shownQty)

    val displayPrice: String
        get() = "${formatPaise(shownPricePaise)} / $priceUnitLabel"

    /**
     * Every image the product page should page through, cover first and without duplicates.
     *
     * `image_path` stays the cover on a database that predates the gallery, and the backfill
     * put it in `image_paths` too, so the cover is prepended rather than blindly concatenated.
     */
    val galleryImages: List<String>
        get() {
            val cover = imagePath?.trim()?.takeIf { it.isNotEmpty() }
            val ordered = imagePaths.map { it.trim() }.filter { it.isNotEmpty() }
            return (listOfNotNull(cover) + ordered).distinct()
        }

    val hasDiscount: Boolean
        get() = (shownMrpPaise ?: 0L) > shownPricePaise

    /** MRP less the selling price, for the pack or weight shown; 0 when there is no offer. */
    val savingPaise: Long
        get() = if (hasDiscount) shownMrpPaise!! - shownPricePaise else 0L

    val displayMrp: String?
        get() = if (hasDiscount) "${formatPaise(shownMrpPaise!!)} / $priceUnitLabel" else null

    val discountPercent: Int
        get() {
            val list = mrpPaise ?: return 0
            if (list <= pricePaise || list <= 0L) return 0
            return ((list - pricePaise) * 100 / list).toInt()
        }

    /**
     * True only when the discount rounds down to at least one percent. A one-paise saving is a
     * real struck-through MRP but a "0% OFF" badge reads like a bug, so badges use this while
     * the detail screen can still state the actual rupee saving.
     */
    val hasVisibleDiscount: Boolean
        get() = discountPercent > 0

    val priceUnitLabel: String
        get() = if (shownQty == priceBasisQty) {
            priceBasisLabel(quantityType, priceBasisQty)
        } else {
            formatWeightGrams(shownQty)
        }

    val displayStep: String
        get() = when (quantityType) {
            QuantityType.PACKED -> "1 ${unitLabel}"
            QuantityType.WEIGHTED -> "${stepQty} g"
        }

    /**
     * Short pack-size text used by cards, the cart and the details screen.
     * Prefer the explicit variant label; otherwise fall back to the pack size
     * and finally the plain unit label. Weighted goods keep their basis weight.
     */
    val packLabel: String
        // The label sits beside the shown price, so it has to name the same weight.
        get() = shownQty.takeIf { it != priceBasisQty }?.let(::formatWeightGrams)
            ?: variantLabel?.takeIf { it.isNotBlank() }?.let(::tidyMeasure)
            ?: packSizeLabel?.takeIf { it.isNotBlank() }?.let(::tidyMeasure)
            ?: when (quantityType) {
                QuantityType.WEIGHTED -> formatWeightGrams(priceBasisQty)
                QuantityType.PACKED -> unitLabel
            }

    val minOrderQty: Long
        get() = minQty
    
    val maxOrderQty: Long
        get() = maxQty ?: stockQty
    
    val isLowStock: Boolean
        get() = stockQty <= lowStockThreshold && stockQty > 0
    
    val isInStock: Boolean
        get() = stockQty >= minQty
}

/**
 * Case-insensitive match used by catalogue search. Covers the pack label and
 * SKU so a query like "1 l" or "family pack" finds the right variant.
 */
fun Product.variantsMatch(query: String): Boolean {
    val needle = query.trim().lowercase()
    if (needle.isEmpty()) return false
    return packLabel.lowercase().contains(needle) ||
        sku.lowercase().contains(needle) ||
        (variantLabel?.lowercase()?.contains(needle) == true) ||
        (packSizeLabel?.lowercase()?.contains(needle) == true)
}

enum class QuantityType {
    WEIGHTED, PACKED
}

@Immutable
@Serializable
data class Category(
    val id: String,
    val name: String,
    val slug: String,
    val sortOrder: Int,
    val active: Boolean,
    val imagePath: String? = null
)

@Immutable
@Serializable
data class Order(
    val id: String,
    val publicOrderNumber: String,
    val customerId: String,
    val status: OrderStatus,
    val paymentMethod: PaymentMethod,
    val paymentStatus: PaymentStatus,
    val itemSubtotalPaise: Long,
    val discountPaise: Long,
    val deliveryFeePaise: Long,
    val taxPaise: Long,
    val grandTotalPaise: Long,
    val items: List<OrderItem> = emptyList(),
    val createdAt: String,
    val acceptedAt: String?,
    val deliveredAt: String?
) {
    val formattedTotal: String
        get() = formatPaise(grandTotalPaise)
}

enum class OrderStatus {
    PENDING_REVIEW, ACCEPTED, PREPARING, READY_FOR_DISPATCH,
    OUT_FOR_DELIVERY, DELIVERED, REJECTED, CANCELLED, DELIVERY_FAILED
}

enum class PaymentMethod {
    COD, ONLINE
}

enum class PaymentStatus {
    UNPAID, PENDING, PAID, FAILED, REFUND_PENDING, PARTIALLY_REFUNDED, REFUNDED
}

@Immutable
@Serializable
data class OrderItem(
    val id: String,
    val productId: String?,
    val name: String,
    val qtyBase: Long,
    val unitLabel: String,
    val quantityType: QuantityType,
    val unitPricePaise: Long,
    val lineTotalPaise: Long
)

@Immutable
@Serializable
data class Address(
    val id: String,
    val recipientName: String,
    val phone: String,
    val addressLines: String,
    val landmark: String?,
    val area: String?,
    val city: String?,
    val state: String?,
    val postalCode: String,
    val isDefault: Boolean
) {
    val fullAddress: String
        get() = "$addressLines${landmark?.let { ", $it" } ?: ""}${area?.let { ", $it" } ?: ""}, $city - $postalCode"
}

@Immutable
@Serializable
data class UserProfile(
    val id: String,
    val role: UserRole,
    val displayName: String,
    val phone: String,
    val loginId: String?,
    val isActive: Boolean,
    val mustChangePassword: Boolean
)

enum class UserRole {
    CUSTOMER, STAFF, MANAGER, DELIVERY
}

fun formatPaise(paise: Long): String {
    val negative = paise < 0
    val absolute = kotlin.math.abs(paise)
    val rupees = absolute / 100
    val fraction = absolute % 100
    val digits = rupees.toString()
    val grouped = if (digits.length <= 3) {
        digits
    } else {
        val head = digits.dropLast(3)
        val tail = digits.takeLast(3)
        head.reversed().chunked(2).joinToString(",").reversed() + "," + tail
    }
    val sign = if (negative) "-" else ""
    return "$sign₹$grouped.${fraction.toString().padStart(2, '0')}"
}

/**
 * A price as customers read it: "₹62", or "₹62.50" when there are paise. It never rounds.
 * Bills keep [formatPaise], where every amount lines up to the paisa.
 */
fun formatRupees(paise: Long): String = formatPaise(paise).removeSuffix(".00")

private val MEASURE = Regex(
    "(\\d+(?:\\.\\d+)?)\\s*(g|gms?|grams?|kgs?|ml|l|lt|ltrs?|lit(?:re|er)s?)\\.?",
    RegexOption.IGNORE_CASE
)

/**
 * One way to write a weight or a volume. Labels are typed by hand, and the server writes
 * "1.000 kg", so "1000g", "1000 gm" and "1.000 kg" all read "1 kg", and "1 ltr" reads "1 L".
 * Anything that is not simply an amount ("250g + 30g free", "Pack of 3") stays as written.
 */
fun tidyMeasure(label: String): String {
    val text = label.trim()
    val (number, unit) = MEASURE.matchEntire(text)?.destructured ?: return text
    val name = unit.lowercase()
    val liquid = name == "ml" || name.startsWith("l")
    val alreadyLarge = name.startsWith("k") || name.startsWith("l")
    val thousand = 1000.toBigDecimal()
    val small = number.toBigDecimal().let { if (alreadyLarge) it * thousand else it }
    val useLarge = small >= thousand
    val amount = (if (useLarge) small.divide(thousand) else small).stripTrailingZeros().toPlainString()
    return amount + when {
        liquid && useLarge -> " L"
        liquid -> " ml"
        useLarge -> " kg"
        else -> " g"
    }
}

fun formatWeightGrams(grams: Long): String {
    if (grams < 1000) return "$grams g"
    val kg = grams / 1000
    val remainder = grams % 1000
    if (remainder == 0L) return "$kg kg"
    val fraction = remainder.toString().padStart(3, '0').trimEnd('0')
    return "$kg.$fraction kg"
}

fun lineTotalPaise(pricePaise: Long, priceBasisQty: Long, qtyBase: Long): Long {
    if (priceBasisQty <= 0) return 0
    return (pricePaise * qtyBase + priceBasisQty / 2) / priceBasisQty
}

fun priceBasisLabel(quantityType: QuantityType, priceBasisQty: Long): String =
    when (quantityType) {
        QuantityType.PACKED -> "pack"
        QuantityType.WEIGHTED -> when (priceBasisQty) {
            1000L -> "kg"
            100L -> "100g"
            else -> "g"
        }
    }

fun formatPrice(pricePaise: Long, priceBasisQty: Long, quantityType: QuantityType): String =
    formatPaise(pricePaise) + " / " + priceBasisLabel(quantityType, priceBasisQty)

/**
 * A base product and its pack-size variants.
 *
 * The catalogue is a flat `products` table where each pack size is its own row
 * (own SKU, price, stock, availability). Rows that share a `variantGroupId` are
 * pack sizes of one base product; the client groups them so one card can offer
 * a pack selector. `defaultVariant` is the variant shown on the listing card and
 * pre-selected when the details screen opens.
 */
@Immutable
@Serializable
data class ProductVariantGroup(
    val groupId: String,
    val baseName: String,
    val description: String?,
    val imagePath: String?,
    val categoryId: String,
    val variants: List<Product>,
    val defaultVariant: Product
) {
    val hasMultipleVariants: Boolean
        get() = variants.size > 1

    /** Compact pack list for cards, e.g. "500 ml · 1 L · 2 L". */
    val packSummary: String
        get() = variants.joinToString(" · ") { it.packLabel }
}

/**
 * Groups a flat catalogue into [ProductVariantGroup]s.
 *
 * Products with no `variantGroupId` become single-variant groups keyed by their
 * own id, so the rest of the app can treat every listing uniformly. The default
 * variant prefers an in-stock, active, available row and otherwise falls back to
 * the cheapest option so a card never defaults to an unbuyable pack.
 *
 * Groups are listed by name. With [keepOrder] they stay in the order of this list instead,
 * each at its first product, so search results keep their best match on top.
 */
fun List<Product>.toVariantGroups(keepOrder: Boolean = false): List<ProductVariantGroup> {
    val active = filter { it.active }
    val grouped = active.groupBy { it.variantGroupId ?: "solo:${it.id}" }
    val groups = grouped.mapNotNull { (key, members) ->
        val ordered = members.sortedWith(
            compareByDescending<Product> { it.isInStock }
                .thenBy { it.pricePaise }
        )
        val default = ordered.firstOrNull() ?: return@mapNotNull null
        ProductVariantGroup(
            groupId = key,
            baseName = commonBaseName(members),
            description = members.firstOrNull { !it.description.isNullOrBlank() }?.description,
            imagePath = members.firstOrNull { !it.imagePath.isNullOrBlank() }?.imagePath
                ?: default.imagePath,
            categoryId = default.categoryId,
            variants = ordered,
            defaultVariant = default
        )
    }
    return if (keepOrder) groups else groups.sortedBy { it.baseName.lowercase() }
}

/**
 * Derives the shared display name for a group. Pack sizes are usually named
 * "Amul Milk 500ml" / "Amul Milk 1L"; when one name is a prefix of the others
 * the shortest one is the base name, otherwise the default variant's name is
 * used so the card always shows something real.
 */
private fun commonBaseName(members: List<Product>): String {
    val names = members.map { it.name.trim() }.filter { it.isNotBlank() }
    if (names.isEmpty()) return members.firstOrNull()?.name.orEmpty()
    val sorted = names.sortedBy { it.length }
    val shortest = sorted.first()
    if (sorted.all { it.startsWith(shortest, ignoreCase = true) }) return shortest
    return members.minByOrNull { it.pricePaise }?.name ?: shortest
}
@Immutable
data class ReferralReward(
    val role: String,
    val couponCode: String?,
    val description: String,
    val discountType: String?,
    val discountValue: Long,
    val minOrderPaise: Long = 0,
    val maxDiscountPaise: Long? = null,
    val expiresAt: String?,
    val timesUsed: Int,
    val usageLimit: Int?,
    val createdAt: String?
) {
    val roleLabel: String
        get() = if (role == "referrer") "Shared referral reward" else "Welcome referral reward"
    val discountLabel: String
        get() = rewardDiscountLabel(
            discountType,
            discountValue,
            maxDiscountPaise,
            minOrderPaise
        )
    val isUsed: Boolean
        get() = usageLimit != null && timesUsed >= usageLimit
}

/** A coupon the store promises: to a referred friend, or for [referralCount] friends' orders. */
@Immutable
data class ReferralOffer(
    val referralCount: Int,
    val discountType: String?,
    val discountValue: Long,
    val minOrderPaise: Long,
    val maxDiscountPaise: Long?,
    val freeItemNames: List<String>
) {
    val label: String
        get() {
            val label = rewardDiscountLabel(discountType, discountValue, maxDiscountPaise, minOrderPaise)
            return if (discountType == "free_item" && freeItemNames.isNotEmpty()) {
                label.replaceFirst("Free item", "Free " + freeItemNames.joinToString(" or "))
            } else {
                label
            }
        }
}

@Immutable
data class ReferralSummary(
    val enabled: Boolean,
    val code: String?,
    val canEnterCode: Boolean,
    val hasDeliveredOrder: Boolean,
    val enteredCode: String?,
    val redemptionStatus: String?,
    val pendingReferrals: Int,
    val rewardedReferrals: Int,
    val referrerRewardIssued: Boolean,
    val refereeRewardIssued: Boolean,
    val rewards: List<ReferralReward>,
    val friendOffer: ReferralOffer? = null,
    val offers: List<ReferralOffer> = emptyList()
) {
    /** The next coupon this customer can earn by sharing, or null when there is none left. */
    val nextOffer: ReferralOffer?
        get() = offers.filter { it.referralCount > rewardedReferrals }.minByOrNull { it.referralCount }

    /** While the programme is off, only coupons already earned are worth showing. */
    val isShown: Boolean
        get() = enabled || rewards.isNotEmpty()

    /** Whether sharing the code would earn anyone anything, so it is worth suggesting. */
    val isWorthSharing: Boolean
        get() = enabled && !code.isNullOrBlank() &&
            (nextOffer != null || !friendOffer?.label.isNullOrBlank())
}

@Immutable
data class ScratchCard(
    val id: String,
    val earnedAt: String?,
    val status: String,
    val revealedAt: String?,
    val rewardTitle: String?,
    val rewardDiscountType: String?,
    val rewardDiscountValue: Long,
    val rewardMinOrderPaise: Long,
    val rewardMaxDiscountPaise: Long?,
    val couponCode: String?,
    val couponDescription: String?,
    val couponExpiresAt: String?,
    val couponTimesUsed: Int,
    val couponUsageLimit: Int?
) {
    val isRevealed: Boolean get() = status == "revealed"
    val couponUsed: Boolean get() = couponUsageLimit != null && couponTimesUsed >= couponUsageLimit
    val rewardLabel: String
        get() = rewardDiscountLabel(
            rewardDiscountType,
            rewardDiscountValue,
            rewardMaxDiscountPaise,
            rewardMinOrderPaise
        )
}

@Immutable
data class ScratchCardsSummary(
    val enabled: Boolean,
    val ordersPerCard: Int,
    val rewardExpiryDays: Int,
    val deliveredCount: Int,
    val availableCount: Int,
    val ordersUntilNext: Int?,
    val cards: List<ScratchCard>
)

@Immutable
data class ScratchReveal(
    val cardId: String?,
    val alreadyRevealed: Boolean,
    val couponCode: String?,
    val couponExpiresAt: String?,
    val rewardTitle: String?,
    val rewardDiscountType: String?,
    val rewardDiscountValue: Long,
    val rewardMinOrderPaise: Long,
    val rewardMaxDiscountPaise: Long?
) {
    val rewardLabel: String
        get() = rewardDiscountLabel(
            rewardDiscountType,
            rewardDiscountValue,
            rewardMaxDiscountPaise,
            rewardMinOrderPaise
        )
}

/**
 * Human label for a coupon/reward. Percent coupons below 20% are shown as a rupee
 * amount off (using the configured cap when available) instead of a small percentage,
 * matching the server's `show_as_rupees` rule in `list_available_coupons`.
 */
fun rewardDiscountLabel(
    discountType: String?,
    discountValue: Long,
    maxDiscountPaise: Long?,
    minOrderPaise: Long
): String {
    val base = when (discountType) {
        "percent_off" -> {
            val cap = maxDiscountPaise?.takeIf { it > 0 }
            when {
                discountValue in 1..19 && cap != null -> "Up to ${formatRupees(cap)} off"
                cap != null -> "$discountValue% off (up to ${formatRupees(cap)})"
                else -> "$discountValue% off"
            }
        }
        "rupees_off" -> "${formatRupees(discountValue)} off"
        "free_delivery" -> "Free delivery"
        "free_item" -> "Free item"
        else -> ""
    }
    if (base.isBlank()) return ""
    return if (minOrderPaise > 0) "$base on orders of ${formatRupees(minOrderPaise)} or more" else base
}
