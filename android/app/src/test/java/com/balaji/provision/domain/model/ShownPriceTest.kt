package com.balaji.provision.domain.model

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Test

/** A loose item's price shown for a small weight. What is charged never changes. */
class ShownPriceTest {

    private fun loose(
        price: Long = 500_000,
        mrp: Long? = null,
        basis: Long = 1000,
        display: Long? = 10,
        type: QuantityType = QuantityType.WEIGHTED,
        label: String? = null
    ) = Product(
        id = "p", sku = "p", name = "Elaichi", description = null, categoryId = "c", imagePath = null,
        quantityType = type, pricePaise = price, mrpPaise = mrp, priceBasisQty = basis,
        unitLabel = "kg", packSizeLabel = null, stepQty = 10, minQty = 10, maxQty = null,
        stockQty = 5000, lowStockThreshold = 0, active = true, available = true,
        variantLabel = label, displayQty = display
    )

    @Test
    fun `the price is shown for the weight the manager chose`() {
        val elaichi = loose(mrp = 600_000)
        assertEquals(5_000, elaichi.shownPricePaise)
        assertEquals(6_000L, elaichi.shownMrpPaise)
        assertEquals(1_000, elaichi.savingPaise)
        assertEquals("10 g", elaichi.priceUnitLabel)
        assertEquals("10 g", elaichi.packLabel)
        assertEquals("10 g", loose(label = "1 kg").packLabel)
        assertEquals(617, loose(price = 12_345, display = 50).shownPricePaise)
        assertEquals(1_200, loose(price = 12_000, basis = 100).shownPricePaise)
    }

    @Test
    fun `without a chosen weight nothing changes`() {
        val usual = loose(mrp = 600_000, display = null)
        assertEquals(500_000, usual.shownPricePaise)
        assertEquals(100_000, usual.savingPaise)
        assertEquals("kg", usual.priceUnitLabel)
        assertEquals("1 kg", usual.packLabel)
    }

    @Test
    fun `a packed product ignores it, and a price never shows as nothing`() {
        val packed = loose(price = 4_000, basis = 1, type = QuantityType.PACKED)
        assertEquals(4_000, packed.shownPricePaise)
        assertEquals("pack", packed.priceUnitLabel)
        val cheap = loose(price = 10)
        assertEquals(10, cheap.shownPricePaise)
        assertEquals("kg", cheap.priceUnitLabel)
    }

    @Test
    fun `an offer that disappears in rounding is not advertised`() {
        assertFalse(loose(price = 10_000, mrp = 10_010).hasDiscount)
    }

    @Test
    fun `the amount charged comes from the full price`() {
        val item = loose(price = 12_345, display = 50)
        assertEquals(1_235, lineTotalPaise(item.pricePaise, item.priceBasisQty, 100))
        assertEquals(12_345, item.pricePaise)
        assertEquals(1000, item.priceBasisQty)
    }
}
