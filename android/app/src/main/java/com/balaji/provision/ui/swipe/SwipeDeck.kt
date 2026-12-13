package com.balaji.provision.ui.swipe

import com.balaji.provision.domain.model.Product
import com.balaji.provision.domain.model.ProductVariantGroup
import com.balaji.provision.domain.model.toVariantGroups

/**
 * Deck building and quantity rules for Swipe to Shop.
 *
 * Everything here is a pure function of the catalogue, so the rules that decide *what a swipe
 * does* are testable without Compose, a device or a database. The ViewModel and the screen only
 * orchestrate these; they do not re-derive them.
 */

/**
 * The groups a discovery session may offer, in catalogue order.
 *
 * A group is kept when at least one of its packs can actually be ordered: a product whose every
 * pack is out of stock is not a discovery candidate, because swiping right on it could only ever
 * produce a refused add. Individual out-of-stock packs *inside* a kept group are still shown -
 * the customer may pick a different pack, and the add is refused if they do not (see
 * [swipeCanAdd]). [excludeGroupIds] carries the groups already consumed in this session so a
 * reload cannot show the same product twice.
 */
fun swipeDeck(
    products: List<Product>,
    excludeGroupIds: Set<String> = emptySet()
): List<ProductVariantGroup> =
    products.toVariantGroups()
        .filter { it.groupId !in excludeGroupIds }
        // swipeCanAdd, not just isInStock: a pack the manager has switched off is on the shelf
        // but not for sale, and offering it on a card could only ever produce a refused add.
        .filter { group -> group.variants.any { swipeCanAdd(it) } }

/** The increment a quantity control moves by for this product. Never zero. */
fun swipeStep(product: Product): Long = product.stepQty.coerceAtLeast(1L)

/**
 * The most a customer can order right now: the product's own maximum, capped by what is on the
 * shelf. Both are server-provided; this only mirrors them for the control, it does not decide
 * anything the order path trusts.
 */
fun swipeQuantityCeiling(product: Product): Long =
    minOf(product.maxOrderQty, product.stockQty).coerceAtLeast(swipeStep(product))

/**
 * The quantity a card starts on. A weighted product starts at its configured minimum (grams), a
 * packed one at its minimum pack count - never at an assumed 1, because not every product is
 * sold in ones.
 */
fun swipeDefaultQuantity(product: Product): Long {
    val floor = maxOf(product.minQty, swipeStep(product))
    return floor.coerceAtMost(swipeQuantityCeiling(product))
}

/**
 * The quantity after moving [deltaSteps] increments from [current], clamped to this product's
 * floor and ceiling. Weighted products move in their configured step (which need not be 1 g);
 * packed ones move in whole packs.
 */
fun swipeQuantity(product: Product, current: Long, deltaSteps: Long): Long {
    val step = swipeStep(product)
    val floor = swipeDefaultQuantity(product)
    val ceiling = swipeQuantityCeiling(product).coerceAtLeast(floor)
    return (current + deltaSteps * step).coerceIn(floor, ceiling)
}

/**
 * Whether this exact pack may be added at all.
 *
 * `active`/`available` are the manager's switches, `isInStock` is the shelf (stock >= minimum).
 * The order path re-checks all of this; refusing here only avoids offering an action that would
 * be rejected later.
 */
fun swipeCanAdd(product: Product): Boolean =
    product.active && product.available && product.isInStock

/** Short, human label for the quantity control: "3 packs" or "500 g". */
fun swipeQuantityLabel(product: Product, quantityBase: Long): String =
    if (product.quantityType == com.balaji.provision.domain.model.QuantityType.WEIGHTED) {
        if (quantityBase >= 1000L && quantityBase % 1000L == 0L) {
            "${quantityBase / 1000L} kg"
        } else {
            "$quantityBase g"
        }
    } else {
        if (quantityBase == 1L) "1 ${product.unitLabel}" else "$quantityBase ${product.unitLabel}"
    }
