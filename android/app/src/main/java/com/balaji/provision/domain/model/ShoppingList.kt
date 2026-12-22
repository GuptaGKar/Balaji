package com.balaji.provision.domain.model

import androidx.compose.runtime.Immutable
import kotlinx.serialization.Serializable
import java.math.BigDecimal

/**
 * One saved shopping-list line.
 *
 * [item] is what the customer wrote ("milk", "atta"), [quantity] is the second
 * column ("2", "500 g"). Both stay free text: the list is a notepad, not a form
 * that refuses a word the catalogue has not heard of yet. Matching happens when
 * the list is read, so a product added to the store later starts matching the
 * saved line without the customer retyping it.
 */
@Immutable
@Serializable
data class ShoppingListLine(
    val id: String,
    val item: String = "",
    val quantity: String = "",
    /** The product the customer picked for this line; null lets the matcher choose. */
    val productId: String? = null,
    /** Ticked off: already in the basket, or not needed this time. It stays for next month. */
    val done: Boolean = false
) {
    val isBlank: Boolean
        get() = item.isBlank() && quantity.isBlank()
}

/** A list kept under a name, such as "Monthly ration", to use again. */
@Immutable
@Serializable
data class SavedShoppingList(
    val id: String,
    val name: String,
    val lines: List<ShoppingListLine>
)

/** Every way a unit is written in a list, in English and Hindi. */
internal val SHOPPING_UNITS: Map<String, String> = mapOf(
    "kg" to "kg kgs kilo kilos kilogram kilograms किलो किलोग्राम",
    "g" to "g gm gms gram grams ग्राम",
    "l" to "l lt ltr ltrs litre litres liter liters लीटर लिटर",
    "ml" to "ml mls",
    "pack" to "pack packs packet packets pkt pkts pc pcs piece pieces nos unit units पैकेट पैक पीस"
).flatMap { (unit, words) -> words.split(' ').map { it to unit } }.toMap()

/** Why a saved line cannot go straight into the basket. */
enum class ShoppingListIssue {
    EMPTY_ITEM,
    NOT_FOUND,
    OUT_OF_STOCK,
    QUANTITY_NOT_A_NUMBER,
    QUANTITY_WHOLE_PACKS,
    QUANTITY_PACK_SIZE_UNKNOWN,
    QUANTITY_UNIT_MISMATCH,
    QUANTITY_BELOW_MIN,
    QUANTITY_ABOVE_MAX,
    QUANTITY_STEP
}

/**
 * A line resolved against the live catalogue. [product] is the best match and
 * [qtyBase] is the integer base-unit quantity to add. Both are null when the
 * line cannot be added; [issue] says why and [message] is the sentence shown
 * under the row.
 */
data class ShoppingListMatch(
    val line: ShoppingListLine,
    val product: Product? = null,
    val qtyBase: Long? = null,
    val issue: ShoppingListIssue? = null,
    val message: String? = null,
    /** The better match that is out of stock, when [product] stands in for it. */
    val insteadOf: Product? = null
) {
    val canAdd: Boolean
        get() = product != null && qtyBase != null && issue == null && qtyBase > 0
}

/**
 * Resolves saved notepad lines against the catalogue already loaded in the app.
 *
 * Matching reuses [ProductSearch] so "amul milk" finds the same pack the
 * catalogue search would. Quantity parsing works in integer base units only -
 * grams for weighted goods, packs for packed goods - and never goes through
 * floating point.
 */
object ShoppingListMatcher {

    fun match(
        lines: List<ShoppingListLine>,
        products: List<Product>,
        categories: List<Category>,
        words: SearchWords = SearchWords.None
    ): List<ShoppingListMatch> = lines.map { line ->
        if (line.item.isBlank()) {
            return@map ShoppingListMatch(
                line = line,
                issue = ShoppingListIssue.EMPTY_ITEM,
                message = "Write an item name."
            )
        }

        // A product the customer picked stays theirs even if the search no longer leads to it.
        val picked = products.firstOrNull { it.id == line.productId }
        val candidates = (listOfNotNull(picked) +
            ProductSearch.search(products, categories, line.item, words)).distinctBy { it.id }
        if (candidates.isEmpty()) {
            return@map ShoppingListMatch(
                line = line,
                issue = ShoppingListIssue.NOT_FOUND,
                message = "No matching item in the store."
            )
        }

        // A store can stock the same goods loose and in packs ("Onions" weighed out
        // beside "Onions 1 kg pack"). The unit written in the quantity column decides
        // which of them the row means: grams/kilograms ask for the weighted listing,
        // packets/pieces ask for the packed one. Without a unit the name ranking wins,
        // exactly as before.
        val spec = parseQuantityText(line.quantity)
        fun best(from: List<Product>) = selectByUnit(from, spec) ?: from.firstOrNull()
        val wanted = candidates.firstOrNull { it.id == line.productId } ?: best(candidates)!!
        // The next match that is in stock beats a row that can only say "out of stock".
        val product = if (wanted.isInStock) wanted else best(candidates.filter { it.isInStock }) ?: wanted

        if (!product.isInStock) {
            return@map ShoppingListMatch(
                line = line,
                product = product,
                issue = ShoppingListIssue.OUT_OF_STOCK,
                message = "${product.name} is out of stock."
            )
        }

        val quantity = resolveQuantity(product, line.quantity)
        ShoppingListMatch(
            line = line,
            product = product,
            qtyBase = quantity.qtyBase,
            issue = quantity.issue,
            message = quantity.message,
            insteadOf = wanted.takeIf { it.id != product.id }
        )
    }

    /** What the customer can pick instead for a line, best match first. */
    fun options(
        line: ShoppingListLine,
        products: List<Product>,
        categories: List<Category>,
        words: SearchWords = SearchWords.None
    ): List<Product> =
        if (line.item.isBlank()) {
            emptyList()
        } else {
            ProductSearch.search(products, categories, line.item, words).take(MAX_OPTIONS)
        }

    private const val MAX_OPTIONS = 20

    /**
     * Picks the candidate whose quantity type matches the unit the customer wrote, or
     * null when the unit says nothing (blank or unparseable quantity) so the caller
     * keeps the best name match.
     */
    private fun selectByUnit(
        candidates: List<Product>,
        spec: QuantitySpec?
    ): Product? {
        val preferred = when (spec?.unit) {
            "g", "kg" -> QuantityType.WEIGHTED
            "pack", "ml", "l" -> QuantityType.PACKED
            else -> return null
        }
        return candidates.firstOrNull { it.quantityType == preferred }
    }

    /** Parses the quantity column for [product]. Blank means the product minimum. */
    fun resolveQuantity(product: Product, raw: String): QuantityResolution {
        if (raw.isBlank()) {
            return QuantityResolution(qtyBase = product.minQty)
        }
        val spec = parseQuantityText(raw)
            ?: return QuantityResolution(
                issue = ShoppingListIssue.QUANTITY_NOT_A_NUMBER,
                message = "Enter a quantity like 2 or 500 g."
            )

        val qtyBase = when (product.quantityType) {
            QuantityType.PACKED -> packedBaseUnits(product, spec)
            QuantityType.WEIGHTED -> weightedBaseUnits(product, spec)
        }
        if (qtyBase.issue != null) return qtyBase

        val qty = qtyBase.qtyBase ?: return qtyBase
        if (qty < product.minQty) {
            return QuantityResolution(
                issue = ShoppingListIssue.QUANTITY_BELOW_MIN,
                message = "Minimum is ${quantityLabel(product, product.minQty)}."
            )
        }
        if (qty > product.maxOrderQty) {
            return QuantityResolution(
                issue = ShoppingListIssue.QUANTITY_ABOVE_MAX,
                message = "Only ${quantityLabel(product, product.maxOrderQty)} available."
            )
        }
        if (product.quantityType == QuantityType.WEIGHTED &&
            product.stepQty > 0 &&
            (qty - product.minQty) % product.stepQty != 0L
        ) {
            return QuantityResolution(
                issue = ShoppingListIssue.QUANTITY_STEP,
                message = "Sold in steps of ${product.stepQty} g."
            )
        }
        return QuantityResolution(qtyBase = qty)
    }

    private fun packedBaseUnits(product: Product, spec: QuantitySpec): QuantityResolution {
        when (spec.unit) {
            null, "pack" -> {
                if (spec.value.stripTrailingZeros().scale() > 0) {
                    return QuantityResolution(
                        issue = ShoppingListIssue.QUANTITY_WHOLE_PACKS,
                        message = "Enter a whole number of packs."
                    )
                }
                val packs = spec.value.toLong()
                if (packs <= 0L) {
                    return QuantityResolution(
                        issue = ShoppingListIssue.QUANTITY_NOT_A_NUMBER,
                        message = "Enter a quantity like 2 or 500 g."
                    )
                }
                return QuantityResolution(qtyBase = packs)
            }

            "g", "kg", "ml", "l" -> {
                val requested = measureInBase(spec) ?: return QuantityResolution(
                    issue = ShoppingListIssue.QUANTITY_NOT_A_NUMBER,
                    message = "Enter a quantity like 2 or 500 g."
                )
                val pack = measureInBase(parseQuantityText(product.packLabel) ?: return QuantityResolution(
                    issue = ShoppingListIssue.QUANTITY_PACK_SIZE_UNKNOWN,
                    message = "This pack is sold as ${product.packLabel}. Enter a number of packs."
                )) ?: return QuantityResolution(
                    issue = ShoppingListIssue.QUANTITY_PACK_SIZE_UNKNOWN,
                    message = "This pack is sold as ${product.packLabel}. Enter a number of packs."
                )
                if (requested.family != pack.family) {
                    return QuantityResolution(
                        issue = ShoppingListIssue.QUANTITY_UNIT_MISMATCH,
                        message = "This pack is ${product.packLabel}. Enter a number of packs."
                    )
                }
                if (requested.base <= 0L || pack.base <= 0L) {
                    return QuantityResolution(
                        issue = ShoppingListIssue.QUANTITY_NOT_A_NUMBER,
                        message = "Enter a quantity like 2 or 500 g."
                    )
                }
                if (requested.base % pack.base != 0L) {
                    return QuantityResolution(
                        issue = ShoppingListIssue.QUANTITY_WHOLE_PACKS,
                        message = "One pack is ${product.packLabel}. Enter a whole number of packs."
                    )
                }
                return QuantityResolution(qtyBase = requested.base / pack.base)
            }

            else -> return QuantityResolution(
                issue = ShoppingListIssue.QUANTITY_NOT_A_NUMBER,
                message = "Enter a quantity like 2 or 500 g."
            )
        }
    }

    private fun weightedBaseUnits(product: Product, spec: QuantitySpec): QuantityResolution {
        when (spec.unit) {
            null -> {
                // "Onion 2" means 2 kg: nobody buys 2 g. From the smallest weight sold upwards a
                // bare number is grams, so "500" stays 500 g. The row shows what was understood.
                val unit = if (spec.value < BigDecimal(maxOf(product.minQty, 50L))) "kg" else "g"
                return weightedBaseUnits(product, spec.copy(unit = unit))
            }

            "g", "kg" -> {
                val measure = measureInBase(spec) ?: return QuantityResolution(
                    issue = ShoppingListIssue.QUANTITY_NOT_A_NUMBER,
                    message = "Enter a quantity like 2 or 500 g."
                )
                if (measure.base <= 0L) {
                    return QuantityResolution(
                        issue = ShoppingListIssue.QUANTITY_NOT_A_NUMBER,
                        message = "Enter a quantity like 2 or 500 g."
                    )
                }
                return QuantityResolution(qtyBase = measure.base)
            }

            // "ml", "l" and any pack/piece wording ("2 packets", "3 pcs") describe a
            // countable unit; a weighted listing has no pack to count, so say so instead
            // of the generic "enter a quantity" message that hid the real reason.
            "ml", "l", "pack" -> return QuantityResolution(
                issue = ShoppingListIssue.QUANTITY_UNIT_MISMATCH,
                message = "${product.name} is sold by weight. Enter grams or kg."
            )

            else -> return QuantityResolution(
                issue = ShoppingListIssue.QUANTITY_NOT_A_NUMBER,
                message = "Enter a quantity like 2 or 500 g."
            )
        }
    }

    private fun quantityLabel(product: Product, qty: Long): String =
        if (product.quantityType == QuantityType.WEIGHTED) {
            formatWeightGrams(qty)
        } else {
            "$qty ${product.unitLabel}"
        }

    /** One numeric value followed by an optional unit. */
    internal data class QuantitySpec(val value: BigDecimal, val unit: String?)

    internal fun parseQuantityText(raw: String): QuantitySpec? {
        val cleaned = raw.trim().lowercase().replace(',', '.')
        if (cleaned.isEmpty()) return null
        val numbers = Regex("""\d+(?:\.\d+)?""").findAll(cleaned).toList()
        // "2 x 500 g" has two numbers; guessing which one is the quantity would add
        // the wrong amount to the basket, so it is rejected instead.
        if (numbers.size != 1) return null
        val number = numbers.single()
        val unit = cleaned.removeRange(number.range)
            .replace(" ", "")
            .trim('.')
            .ifBlank { null }
            ?.let { normalizeUnit(it) ?: return null }
        return try {
            QuantitySpec(BigDecimal(number.value), unit)
        } catch (_: NumberFormatException) {
            null
        }
    }

    private fun normalizeUnit(raw: String): String? = SHOPPING_UNITS[raw]

    private data class Measure(val base: Long, val family: String)

    private fun measureInBase(spec: QuantitySpec): Measure? {
        val family = when (spec.unit) {
            "g", "kg" -> "weight"
            "ml", "l" -> "volume"
            else -> return null
        }
        val multiplier = when (spec.unit) {
            "kg", "l" -> BigDecimal(1000)
            else -> BigDecimal.ONE
        }
        val value = spec.value.multiply(multiplier)
        if (value.stripTrailingZeros().scale() > 0) return null
        return Measure(value.toLong(), family)
    }
}

data class QuantityResolution(
    val qtyBase: Long? = null,
    val issue: ShoppingListIssue? = null,
    val message: String? = null
)
