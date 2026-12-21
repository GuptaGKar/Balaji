package com.balaji.provision.domain.label

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * The label is physically 50 × 25 mm, but a 58 mm-class 203 dpi head only exposes 384
 * dots. These tests pin both the physical maths and the guarantee that no box or bar
 * leaves the printable area, because a clipped barcode does not scan.
 */
class LabelLayoutTest {

    private fun content(
        name: String = "Amul Taaza Toned Milk",
        variant: String? = "500 ml",
        barcode: String = "200000000001",
        price: String? = "₹28.00 / pack",
        mrp: String? = "MRP ₹30.00"
    ) = LabelContent(
        productName = name,
        variantLabel = variant,
        barcode = barcode,
        priceText = price,
        mrpText = mrp
    )

    @Test
    fun `fifty by twenty five millimetres at 203 dpi is capped to the 384 dot head`() {
        // 50 mm * 8 dots/mm = 400 dots, but the printable width is capped at 48 mm.
        assertEquals(384, LabelLayout.printableWidthPx(50f))
        assertEquals(384, LabelLayout.printableWidthPx(60f))
        assertEquals(200, LabelLayout.heightPx(25f))
        assertEquals(160, LabelLayout.heightPx(20f))
        assertEquals(8, Math.round(LabelLayout.DOTS_PER_MM))
    }

    @Test
    fun `every box stays inside the label and in reading order`() {
        val plan = LabelLayout.plan(content(), LabelSpec())
        assertEquals(384, plan.widthPx)
        assertEquals(200, plan.heightPx)

        val boxes = listOfNotNull(
            plan.storeBox, plan.nameBox, plan.variantBox, plan.priceBox,
            plan.barcodeBox, plan.humanReadableBox
        )
        boxes.forEach { box ->
            assertTrue("left ${box.left}", box.left >= 0)
            assertTrue("top ${box.top}", box.top >= 0)
            assertTrue("right ${box.right}", box.right <= plan.widthPx)
            assertTrue("bottom ${box.bottom}", box.bottom <= plan.heightPx)
            assertTrue(box.width > 0 && box.height > 0)
        }

        plan.storeBox!!.let { assertTrue(plan.nameBox.top >= it.bottom) }
        val variant = plan.variantBox!!
        val price = plan.priceBox!!
        assertTrue(variant.top >= plan.nameBox.bottom)
        assertTrue(price.top >= variant.bottom)
        assertTrue(plan.barcodeBox.top >= price.bottom)
        assertTrue(plan.humanReadableBox.top >= plan.barcodeBox.bottom)
    }

    @Test
    fun `the barcode gets the remaining height and fits its box`() {
        val plan = LabelLayout.plan(content(), LabelSpec())
        assertTrue(plan.moduleWidthDots >= 2)
        assertTrue(plan.barcodeWidthPx <= plan.barcodeBox.width)
        assertTrue(plan.barcodeLeftPx >= plan.barcodeBox.left)
        assertEquals(
            plan.barcodeLeftPx + plan.barcodeWidthPx <= plan.barcodeBox.right,
            true
        )
        // Quiet zone included, so a scanner sees white on both sides.
        assertEquals(
            Code128.encodeWithQuietZone("200000000001").size,
            plan.barcodeModules.size
        )
    }

    @Test
    fun `a label without a variant omits the variant box`() {
        val plan = LabelLayout.plan(content(variant = null), LabelSpec())
        assertNull(plan.variantBox)
        assertTrue(plan.barcodeBox.top >= plan.priceBox!!.bottom)
    }

    @Test
    fun `hiding the store name and prices gives the barcode more room`() {
        val full = LabelLayout.plan(content(), LabelSpec())
        val minimal = LabelLayout.plan(
            content(price = null, mrp = null),
            LabelSpec(showStoreName = false, showPrice = false, showMrp = false)
        )
        assertNull(minimal.storeBox)
        assertNull(minimal.priceBox)
        assertTrue(minimal.barcodeBox.height > full.barcodeBox.height)
    }

    @Test
    fun `hiding only MRP keeps the selling price`() {
        val plan = LabelLayout.plan(
            content(),
            LabelSpec(showStoreName = true, showPrice = true, showMrp = false)
        )
        assertNotNull(plan.priceBox)
    }

    @Test
    fun `alignment offsets shift the artwork but are clamped inside the label`() {
        val plain = LabelLayout.plan(content(), LabelSpec())
        val shifted = LabelLayout.plan(content(), LabelSpec(offsetXMm = 3f, offsetYMm = 3f))

        assertTrue(shifted.barcodeLeftPx >= plain.barcodeLeftPx)
        assertTrue(shifted.nameBox.top >= plain.nameBox.top)
        assertTrue(shifted.humanReadableBox.bottom <= shifted.heightPx)
        assertTrue(shifted.barcodeLeftPx + shifted.barcodeWidthPx <= shifted.widthPx)

        val negative = LabelLayout.plan(content(), LabelSpec(offsetXMm = -3f, offsetYMm = -3f))
        assertTrue(negative.nameBox.top >= 0)
        assertTrue(negative.barcodeLeftPx >= 0)
    }

    @Test(expected = IllegalArgumentException::class)
    fun `a label outside the supported width is rejected`() {
        LabelSpec(widthMm = 100f)
    }

    @Test(expected = IllegalArgumentException::class)
    fun `an offset beyond three millimetres is rejected`() {
        LabelSpec(offsetXMm = 4f)
    }

    @Test(expected = IllegalArgumentException::class)
    fun `a barcode Code 128 cannot encode is rejected before rendering`() {
        content(barcode = "टेस्ट")
    }

    @Test
    fun `a long product name does not change the geometry`() {
        val short = LabelLayout.plan(content(name = "Milk"), LabelSpec())
        val long = LabelLayout.plan(content(name = "A".repeat(200)), LabelSpec())
        assertEquals(short.barcodeBox, long.barcodeBox)
        assertEquals(short.nameBox, long.nameBox)
    }
}
