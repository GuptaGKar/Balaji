package com.balaji.provision.domain.model

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class ShoppingListTest {

    private val dairy = Category(
        id = "cat-dairy",
        name = "Dairy",
        slug = "dairy",
        sortOrder = 1,
        active = true
    )

    private fun product(
        id: String = "p1",
        name: String = "Amul Toned Milk",
        quantityType: QuantityType = QuantityType.PACKED,
        packSizeLabel: String? = "500 ml",
        minQty: Long = 1,
        maxQty: Long? = null,
        stockQty: Long = 20,
        stepQty: Long = 1,
        unitLabel: String = "pack"
    ) = Product(
        id = id,
        sku = "SKU-$id",
        name = name,
        description = null,
        categoryId = "cat-dairy",
        imagePath = null,
        quantityType = quantityType,
        pricePaise = 2500,
        priceBasisQty = if (quantityType == QuantityType.WEIGHTED) 1000 else 1,
        unitLabel = unitLabel,
        packSizeLabel = packSizeLabel,
        stepQty = stepQty,
        minQty = minQty,
        maxQty = maxQty,
        stockQty = stockQty,
        lowStockThreshold = 3,
        active = true,
        available = true
    )

    @Test
    fun `blank quantity means the product minimum`() {
        val resolution = ShoppingListMatcher.resolveQuantity(product(minQty = 2), "")

        assertEquals(2L, resolution.qtyBase)
        assertNull(resolution.issue)
    }

    @Test
    fun `packed goods take a whole number of packs`() {
        val resolution = ShoppingListMatcher.resolveQuantity(product(), "3")

        assertEquals(3L, resolution.qtyBase)
    }

    @Test
    fun `packed goods refuse a fractional pack`() {
        val resolution = ShoppingListMatcher.resolveQuantity(product(), "1.5")

        assertEquals(ShoppingListIssue.QUANTITY_WHOLE_PACKS, resolution.issue)
        assertNull(resolution.qtyBase)
    }

    @Test
    fun `kilogram request converts to whole packs using the pack label`() {
        val resolution = ShoppingListMatcher.resolveQuantity(product(packSizeLabel = "500 g"), "1 kg")

        assertEquals(2L, resolution.qtyBase)
    }

    @Test
    fun `a weight that is not a whole number of packs is refused`() {
        val resolution = ShoppingListMatcher.resolveQuantity(product(packSizeLabel = "500 g"), "750 g")

        assertEquals(ShoppingListIssue.QUANTITY_WHOLE_PACKS, resolution.issue)
    }

    @Test
    fun `litres convert to millilitre packs`() {
        val resolution = ShoppingListMatcher.resolveQuantity(product(packSizeLabel = "1 L"), "2 l")

        assertEquals(2L, resolution.qtyBase)
    }

    @Test
    fun `weighted goods take kg and convert to grams`() {
        val resolution = ShoppingListMatcher.resolveQuantity(
            product(quantityType = QuantityType.WEIGHTED, packSizeLabel = null, minQty = 100, stockQty = 5000, stepQty = 100),
            "1.5 kg"
        )

        assertEquals(1500L, resolution.qtyBase)
    }

    @Test
    fun `weighted goods with no unit are grams`() {
        val resolution = ShoppingListMatcher.resolveQuantity(
            product(quantityType = QuantityType.WEIGHTED, packSizeLabel = null, minQty = 100, stockQty = 5000, stepQty = 50),
            "250"
        )

        assertEquals(250L, resolution.qtyBase)
    }

    @Test
    fun `a small bare number for loose goods means kilos`() {
        val onion = onionLoose()
        assertEquals(2000L, ShoppingListMatcher.resolveQuantity(onion, "2").qtyBase)
        assertEquals(1500L, ShoppingListMatcher.resolveQuantity(onion, "1.5").qtyBase)
        assertEquals(500L, ShoppingListMatcher.resolveQuantity(onion, "500").qtyBase)
        assertEquals(2000L, ShoppingListMatcher.resolveQuantity(onion, "2 किलो").qtyBase)
    }

    @Test
    fun `an item out of stock is replaced by the next one that is in stock`() {
        val match = ShoppingListMatcher.match(
            listOf(ShoppingListLine("l1", "onion", "2")),
            listOf(onionLoose().copy(stockQty = 0), onionPack()),
            listOf(dairy)
        ).single()
        assertEquals("p-pack", match.product?.id)
        assertEquals("p-loose", match.insteadOf?.id)
        assertTrue(match.canAdd)
    }

    @Test
    fun `the customer's own choice wins, and is replaced only when it runs out`() {
        val line = ShoppingListLine("l1", "onion", "500 g", productId = "p-pack")
        fun matched(pack: Product) =
            ShoppingListMatcher.match(listOf(line), listOf(onionLoose(), pack), listOf(dairy)).single()

        assertEquals("p-pack", matched(onionPack()).product?.id)
        assertEquals("p-loose", matched(onionPack().copy(stockQty = 0)).product?.id)
        assertEquals("p-loose", ShoppingListMatcher.match(listOf(line), listOf(onionLoose()), listOf(dairy)).single().product?.id)
    }

    @Test
    fun `weighted goods refuse a volume request`() {
        val resolution = ShoppingListMatcher.resolveQuantity(
            product(quantityType = QuantityType.WEIGHTED, packSizeLabel = null, minQty = 100),
            "1 l"
        )

        assertEquals(ShoppingListIssue.QUANTITY_UNIT_MISMATCH, resolution.issue)
    }

    @Test
    fun `below minimum is reported instead of silently raised`() {
        val resolution = ShoppingListMatcher.resolveQuantity(
            product(quantityType = QuantityType.WEIGHTED, packSizeLabel = null, minQty = 100, stockQty = 5000),
            "50 g"
        )

        assertEquals(ShoppingListIssue.QUANTITY_BELOW_MIN, resolution.issue)
    }

    @Test
    fun `above available stock is reported instead of silently lowered`() {
        val resolution = ShoppingListMatcher.resolveQuantity(product(maxQty = 5), "6")

        assertEquals(ShoppingListIssue.QUANTITY_ABOVE_MAX, resolution.issue)
    }

    @Test
    fun `weighted step is enforced`() {
        val resolution = ShoppingListMatcher.resolveQuantity(
            product(quantityType = QuantityType.WEIGHTED, packSizeLabel = null, minQty = 100, stockQty = 5000, stepQty = 250),
            "300 g"
        )

        assertEquals(ShoppingListIssue.QUANTITY_STEP, resolution.issue)
    }

    @Test
    fun `two numbers in one quantity are rejected rather than guessed`() {
        assertNull(ShoppingListMatcher.parseQuantityText("2 x 500 g"))
    }

    @Test
    fun `unmatched line offers no product and says why`() {
        val line = ShoppingListLine("l1", "cement", "1")
        val match = ShoppingListMatcher.match(
            listOf(line),
            listOf(product()),
            listOf(dairy)
        ).single()

        assertEquals(ShoppingListIssue.NOT_FOUND, match.issue)
        assertNull(match.product)
        assertFalse(match.canAdd)
    }

    @Test
    fun `a matched line carries the product and parsed quantity`() {
        val line = ShoppingListLine("l1", "amul milk", "2")
        val match = ShoppingListMatcher.match(
            listOf(line),
            listOf(product()),
            listOf(dairy)
        ).single()

        assertTrue(match.canAdd)
        assertEquals("p1", match.product?.id)
        assertEquals(2L, match.qtyBase)
        assertNull(match.issue)
    }

    @Test
    fun `out-of-stock products are not added`() {
        val line = ShoppingListLine("l1", "amul milk", "2")
        val match = ShoppingListMatcher.match(
            listOf(line),
            listOf(product(stockQty = 0, minQty = 1)),
            listOf(dairy)
        ).single()

        assertEquals(ShoppingListIssue.OUT_OF_STOCK, match.issue)
        assertFalse(match.canAdd)
    }

    @Test
    fun `an empty item row is not sent anywhere`() {
        val match = ShoppingListMatcher.match(
            listOf(ShoppingListLine("l1", "  ", "2")),
            listOf(product()),
            listOf(dairy)
        ).single()

        assertEquals(ShoppingListIssue.EMPTY_ITEM, match.issue)
        assertFalse(match.canAdd)
    }

    /** The store stocks the same goods loose AND in a pack, as two listings. */
    private fun onionLoose() = Product(
        id = "p-loose",
        sku = "SKU-LOOSE",
        name = "Onions",
        description = null,
        categoryId = "cat-dairy",
        imagePath = null,
        quantityType = QuantityType.WEIGHTED,
        pricePaise = 6000,
        priceBasisQty = 1000,
        unitLabel = "kg",
        packSizeLabel = null,
        stepQty = 10,
        minQty = 100,
        maxQty = null,
        stockQty = 50000,
        lowStockThreshold = 5000,
        active = true,
        available = true
    )

    private fun onionPack() = Product(
        id = "p-pack",
        sku = "SKU-PACK",
        name = "Onions 1 kg pack",
        description = null,
        categoryId = "cat-dairy",
        imagePath = null,
        quantityType = QuantityType.PACKED,
        pricePaise = 7000,
        priceBasisQty = 1,
        unitLabel = "pack",
        packSizeLabel = "1 kg",
        stepQty = 1,
        minQty = 1,
        maxQty = null,
        stockQty = 20,
        lowStockThreshold = 3,
        active = true,
        available = true
    )

    @Test
    fun `gram unit picks the weighted listing when the store sells both forms`() {
        val match = ShoppingListMatcher.match(
            listOf(ShoppingListLine("l1", "onion", "500 g")),
            listOf(onionPack(), onionLoose()),
            listOf(dairy)
        ).single()

        assertNull(match.issue)
        assertEquals("p-loose", match.product?.id)
        assertEquals(500L, match.qtyBase)
        assertTrue(match.canAdd)
    }

    @Test
    fun `packet unit picks the packed listing when the store sells both forms`() {
        val match = ShoppingListMatcher.match(
            listOf(ShoppingListLine("l1", "onion", "2 packets")),
            listOf(onionLoose(), onionPack()),
            listOf(dairy)
        ).single()

        assertNull(match.issue)
        assertEquals("p-pack", match.product?.id)
        assertEquals(2L, match.qtyBase)
        assertTrue(match.canAdd)
    }

    @Test
    fun `piece unit picks the packed listing`() {
        val match = ShoppingListMatcher.match(
            listOf(ShoppingListLine("l1", "onion", "3 pcs")),
            listOf(onionLoose(), onionPack()),
            listOf(dairy)
        ).single()

        assertEquals("p-pack", match.product?.id)
        assertEquals(3L, match.qtyBase)
        assertTrue(match.canAdd)
    }

    @Test
    fun `no unit keeps the best name match`() {
        val match = ShoppingListMatcher.match(
            listOf(ShoppingListLine("l1", "onions 1 kg pack", "")),
            listOf(onionLoose(), onionPack()),
            listOf(dairy)
        ).single()

        assertEquals("p-pack", match.product?.id)
        assertEquals(1L, match.qtyBase)
        assertTrue(match.canAdd)
    }

    @Test
    fun `pack unit on a weighted-only item says the item is sold by weight`() {
        val match = ShoppingListMatcher.match(
            listOf(ShoppingListLine("l1", "onion", "2 packets")),
            listOf(onionLoose()),
            listOf(dairy)
        ).single()

        assertEquals(ShoppingListIssue.QUANTITY_UNIT_MISMATCH, match.issue)
        assertEquals("Onions is sold by weight. Enter grams or kg.", match.message)
        assertFalse(match.canAdd)
    }

    @Test
    fun `unit preference never invents a match when nothing shares the item name`() {
        val match = ShoppingListMatcher.match(
            listOf(ShoppingListLine("l1", "cement", "2 packets")),
            listOf(onionLoose(), onionPack()),
            listOf(dairy)
        ).single()

        assertEquals(ShoppingListIssue.NOT_FOUND, match.issue)
        assertFalse(match.canAdd)
    }
}
