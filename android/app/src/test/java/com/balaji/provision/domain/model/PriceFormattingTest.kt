package com.balaji.provision.domain.model

import org.junit.Assert.*
import org.junit.Test

class PriceFormattingTest {

    @Test
    fun `formatPaise formats correctly`() {
        assertEquals("₹0.00", formatPaise(0))
        assertEquals("₹1.00", formatPaise(100))
        assertEquals("₹1.50", formatPaise(150))
        assertEquals("₹10.00", formatPaise(1000))
        assertEquals("₹123.45", formatPaise(12345))
        assertEquals("₹1,234.56", formatPaise(123456))
        assertEquals("₹12,345.67", formatPaise(1234567))
        assertEquals("₹1,23,456.78", formatPaise(12345678))
        assertEquals("₹1,23,45,678.90", formatPaise(1234567890))
        assertEquals("-₹1,23,456.78", formatPaise(-12345678))
    }

    @Test
    fun `customers see whole rupees without paise`() {
        assertEquals("₹62", formatRupees(6200))
        assertEquals("₹0", formatRupees(0))
        assertEquals("₹1,23,456", formatRupees(12345600))
        assertEquals("-₹50", formatRupees(-5000))
    }

    @Test
    fun `an amount with paise is shown exactly and never rounded`() {
        assertEquals("₹62.50", formatRupees(6250))
        assertEquals("₹62.05", formatRupees(6205))
        assertEquals("₹0.33", formatRupees(33))
    }

    @Test
    fun `weights and volumes read one way however they were typed`() {
        assertEquals("100 g", tidyMeasure("100g"))
        assertEquals("100 g", tidyMeasure("100gm"))
        assertEquals("1 kg", tidyMeasure("1000 g"))
        assertEquals("1 kg", tidyMeasure("1kg"))
        assertEquals("1.5 kg", tidyMeasure("1500 GM"))
        assertEquals("500 g", tidyMeasure("0.5 kg"))
        assertEquals("180 ml", tidyMeasure("180ml"))
        assertEquals("1 L", tidyMeasure("1 litre"))
        assertEquals("2 L", tidyMeasure("2 ltr"))
        // The server writes a basket line's weight like this.
        assertEquals("1 kg", tidyMeasure("1.000 kg"))
        assertEquals("1.25 kg", tidyMeasure("1.250 kg"))
        assertEquals("100 g", tidyMeasure("0.100 kg"))
    }

    @Test
    fun `a pack label that is more than an amount stays as written`() {
        listOf(
            "250g + 30g free", "Pack of 3", "1 pc", "4 Pc Set", "Rs 20", "9W", "AA size",
            "25 mtr", "Small (2 pants)", "2 x 500 g", "2 pack"
        ).forEach { assertEquals(it, tidyMeasure(it)) }
    }

    @Test
    fun `formatWeightGrams uses integer arithmetic`() {
        assertEquals("250 g", formatWeightGrams(250))
        assertEquals("1 kg", formatWeightGrams(1000))
        assertEquals("1.5 kg", formatWeightGrams(1500))
        assertEquals("1.05 kg", formatWeightGrams(1050))
    }

    @Test
    fun `lineTotalPaise rounds half up`() {
        assertEquals(1500, lineTotalPaise(6000, 1000, 250))
        assertEquals(500, lineTotalPaise(999, 2, 1))
        assertEquals(0, lineTotalPaise(6000, 0, 250))
    }

    @Test
    fun `formatPrice packed`() {
        assertEquals("₹45.00 / pack", formatPrice(4500, 1, QuantityType.PACKED))
        assertEquals("₹123.45 / pack", formatPrice(12345, 1, QuantityType.PACKED))
    }

    @Test
    fun `formatPrice weighted per kg`() {
        assertEquals("₹60.00 / kg", formatPrice(6000, 1000, QuantityType.WEIGHTED))
    }

    @Test
    fun `formatPrice weighted per 100g`() {
        assertEquals("₹99.00 / 100g", formatPrice(9900, 100, QuantityType.WEIGHTED))
    }

    @Test
    fun `formatPrice weighted per g`() {
        assertEquals("₹5.00 / g", formatPrice(500, 1, QuantityType.WEIGHTED))
    }

    @Test
    fun `product discount calculation with mrp`() {
        val discountedProduct = Product(
            id = "prod-1",
            sku = "SKU-1",
            name = "Aashirvaad Atta 5kg",
            description = null,
            categoryId = "cat-1",
            imagePath = null,
            quantityType = QuantityType.PACKED,
            pricePaise = 25000,
            mrpPaise = 30000,
            priceBasisQty = 1,
            unitLabel = "pack",
            packSizeLabel = "5 kg",
            stepQty = 1,
            minQty = 1,
            maxQty = 10,
            stockQty = 50,
            lowStockThreshold = 5,
            active = true,
            available = true
        )
        assertTrue(discountedProduct.hasDiscount)
        assertTrue(discountedProduct.hasVisibleDiscount)
        assertEquals(16, discountedProduct.discountPercent)
        assertEquals("₹300.00 / pack", discountedProduct.displayMrp)
        assertEquals("pack", discountedProduct.priceUnitLabel)

        val tinySaving = discountedProduct.copy(pricePaise = 99800, mrpPaise = 99900)
        assertTrue(tinySaving.hasDiscount)
        assertEquals(0, tinySaving.discountPercent)
        assertFalse(tinySaving.hasVisibleDiscount)

        val nonDiscountedProduct = discountedProduct.copy(mrpPaise = 25000)
        assertFalse(nonDiscountedProduct.hasDiscount)
        assertEquals(0, nonDiscountedProduct.discountPercent)
        assertNull(nonDiscountedProduct.displayMrp)

        val nullMrpProduct = discountedProduct.copy(mrpPaise = null)
        assertFalse(nullMrpProduct.hasDiscount)
        assertEquals(0, nullMrpProduct.discountPercent)
        assertNull(nullMrpProduct.displayMrp)
    }
}