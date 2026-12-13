package com.balaji.provision.ui.swipe

import com.balaji.provision.domain.model.Product
import com.balaji.provision.domain.model.QuantityType
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * The rules behind a swipe, tested as pure functions.
 *
 * These are the decisions the feature must get right - what may be offered, what a quantity step
 * means, and when an add is refused - so they are asserted here without Compose, a device or a
 * database in the way.
 */
class SwipeDeckTest {

    private fun packed(
        id: String,
        name: String = "Product $id",
        variantGroupId: String? = null,
        variantLabel: String? = null,
        stockQty: Long = 10,
        minQty: Long = 1,
        stepQty: Long = 1,
        maxQty: Long? = null,
        active: Boolean = true,
        available: Boolean = true
    ) = Product(
        id = id,
        sku = "SKU-$id",
        name = name,
        description = null,
        categoryId = "cat-1",
        imagePath = null,
        quantityType = QuantityType.PACKED,
        pricePaise = 1000,
        mrpPaise = null,
        priceBasisQty = 1,
        unitLabel = "pack",
        packSizeLabel = variantLabel,
        stepQty = stepQty,
        minQty = minQty,
        maxQty = maxQty,
        stockQty = stockQty,
        lowStockThreshold = 3,
        active = active,
        available = available,
        variantGroupId = variantGroupId,
        variantLabel = variantLabel
    )

    private fun weighted(
        id: String,
        stockQty: Long = 5000,
        minQty: Long = 250,
        stepQty: Long = 250,
        maxQty: Long? = null
    ) = Product(
        id = id,
        sku = "SKU-$id",
        name = "Loose $id",
        description = null,
        categoryId = "cat-1",
        imagePath = null,
        quantityType = QuantityType.WEIGHTED,
        pricePaise = 6000,
        mrpPaise = null,
        priceBasisQty = 1000,
        unitLabel = "kg",
        packSizeLabel = null,
        stepQty = stepQty,
        minQty = minQty,
        maxQty = maxQty,
        stockQty = stockQty,
        lowStockThreshold = 500,
        active = true,
        available = true
    )

    @Test
    fun `a product whose every pack is out of stock never enters the deck`() {
        val soldOut = packed("p1", stockQty = 0)
        val inStock = packed("p2", stockQty = 5)

        val deck = swipeDeck(listOf(soldOut, inStock))

        assertEquals(listOf("p2"), deck.flatMap { it.variants }.map { it.id })
    }

    @Test
    fun `a group with one buyable pack stays in the deck even when another pack is sold out`() {
        val soldOutPack = packed("p1", variantGroupId = "g1", variantLabel = "500 ml", stockQty = 0)
        val buyablePack = packed("p2", variantGroupId = "g1", variantLabel = "1 L", stockQty = 5)

        val deck = swipeDeck(listOf(soldOutPack, buyablePack))

        assertEquals(1, deck.size)
        assertEquals(2, deck.first().variants.size)
    }

    @Test
    fun `groups already seen in this session are not offered again`() {
        val first = packed("p1", variantGroupId = "g1")
        val second = packed("p2", variantGroupId = "g2")

        val deck = swipeDeck(listOf(first, second), excludeGroupIds = setOf("g1"))

        assertEquals(listOf("p2"), deck.flatMap { it.variants }.map { it.id })
    }

    @Test
    fun `inactive or unavailable products are never swiped`() {
        val hidden = packed("p1", active = false)
        val unavailable = packed("p2", available = false)

        assertTrue(swipeDeck(listOf(hidden, unavailable)).isEmpty())
    }

    @Test
    fun `a switched-off pack does not hide a buyable pack in the same family`() {
        val switchedOff = packed("p1", variantGroupId = "g1", available = false, stockQty = 10)
        val buyable = packed("p2", variantGroupId = "g1", stockQty = 10)

        val deck = swipeDeck(listOf(switchedOff, buyable))

        assertEquals(1, deck.size)
        assertEquals(2, deck.first().variants.size)
    }

    @Test
    fun `a packed product starts at one pack and steps in whole packs`() {
        val product = packed("p1", minQty = 1, stepQty = 1, stockQty = 10)

        assertEquals(1L, swipeDefaultQuantity(product))
        assertEquals(2L, swipeQuantity(product, 1L, 1L))
        assertEquals(1L, swipeQuantity(product, 2L, -1L))
    }

    @Test
    fun `a packed product can be sold in multiples, not only ones`() {
        val sixPack = packed("p1", minQty = 6, stepQty = 6, stockQty = 24)

        assertEquals(6L, swipeDefaultQuantity(sixPack))
        assertEquals(12L, swipeQuantity(sixPack, 6L, 1L))
        // Never below its own minimum.
        assertEquals(6L, swipeQuantity(sixPack, 6L, -1L))
    }

    @Test
    fun `a weighted product moves in its configured gram step, not in ones`() {
        val loose = weighted("p1", minQty = 250, stepQty = 250, stockQty = 5000)

        assertEquals(250L, swipeDefaultQuantity(loose))
        assertEquals(500L, swipeQuantity(loose, 250L, 1L))
        assertEquals(250L, swipeQuantity(loose, 500L, -1L))
    }

    @Test
    fun `a weighted product with a 100 g step is not forced to a 1 g step`() {
        val loose = weighted("p1", minQty = 100, stepQty = 100, stockQty = 2000)

        assertEquals(100L, swipeDefaultQuantity(loose))
        assertEquals(200L, swipeQuantity(loose, 100L, 1L))
    }

    @Test
    fun `quantity never exceeds the maximum the product allows`() {
        val capped = packed("p1", minQty = 1, stepQty = 1, maxQty = 3, stockQty = 50)

        assertEquals(3L, swipeQuantity(capped, 3L, 1L))
    }

    @Test
    fun `quantity never exceeds what is on the shelf`() {
        val nearlyGone = packed("p1", stockQty = 2, minQty = 1)

        assertEquals(2L, swipeQuantity(nearlyGone, 2L, 1L))
    }

    @Test
    fun `an out of stock pack cannot be added even inside a buyable group`() {
        val soldOutPack = packed("p1", stockQty = 0, minQty = 1)
        val buyablePack = packed("p2", stockQty = 5)

        assertFalse(swipeCanAdd(soldOutPack))
        assertTrue(swipeCanAdd(buyablePack))
    }

    @Test
    fun `a pack under its own minimum quantity is not addable`() {
        val belowMinimum = packed("p1", stockQty = 3, minQty = 6)

        assertFalse(swipeCanAdd(belowMinimum))
    }

    @Test
    fun `quantity labels speak the product's own unit`() {
        assertEquals("1 pack", swipeQuantityLabel(packed("p1"), 1L))
        assertEquals("3 pack", swipeQuantityLabel(packed("p1"), 3L))
        assertEquals("500 g", swipeQuantityLabel(weighted("p2"), 500L))
        assertEquals("1 kg", swipeQuantityLabel(weighted("p2"), 1000L))
    }
}
