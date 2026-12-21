package com.balaji.provision.ui.requests

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class ProductRequestsViewModelTest {

    @Test
    fun `note without url passes through capped at the column limit`() {
        val note = "a".repeat(600)
        val composed = ProductRequestsViewModel.composeNote(note, null)

        assertEquals(500, composed!!.length)
    }

    @Test
    fun `url alone becomes a labelled product link`() {
        val composed = ProductRequestsViewModel.composeNote(null, "https://example.com/p/1")

        assertEquals("Product link: https://example.com/p/1", composed)
    }

    @Test
    fun `note and url are joined with the link intact`() {
        val composed = ProductRequestsViewModel.composeNote("Please stock the 5 kg pack", "https://shop.test/x")

        assertEquals("Please stock the 5 kg pack\nProduct link: https://shop.test/x", composed)
    }

    @Test
    fun `a long note is trimmed rather than cutting the url`() {
        val note = "n".repeat(480)
        val composed = ProductRequestsViewModel.composeNote(note, "https://example.com/a-very-long-product-path")!!

        assertTrue(composed.endsWith("Product link: https://example.com/a-very-long-product-path"))
        assertTrue(composed.length <= 500)
    }

    @Test
    fun `blank inputs produce no note at all`() {
        assertNull(ProductRequestsViewModel.composeNote("   ", "  "))
        assertNull(ProductRequestsViewModel.composeNote(null, null))
    }

    @Test
    fun `brand is labelled and placed at the top for staff triage`() {
        val composed = ProductRequestsViewModel.composeNote(
            note = "Please stock",
            url = null,
            brand = "Aashirvaad"
        )

        assertEquals("Brand: Aashirvaad\nPlease stock", composed)
    }

    @Test
    fun `pack size is labelled under the brand`() {
        val composed = ProductRequestsViewModel.composeNote(
            note = null,
            url = null,
            brand = "Aashirvaad",
            packSize = "1 kg"
        )

        assertEquals("Brand: Aashirvaad\nPack size: 1 kg", composed)
    }

    @Test
    fun `blank brand and pack size add nothing`() {
        val composed = ProductRequestsViewModel.composeNote(
            note = "Just this",
            url = null,
            brand = "   ",
            packSize = "  "
        )

        assertEquals("Just this", composed)
    }

    @Test
    fun `brand, pack size, note and url all survive together within the column cap`() {
        val composed = ProductRequestsViewModel.composeNote(
            note = "n".repeat(300),
            url = "https://shop.test/x",
            brand = "Amul",
            packSize = "500 ml"
        )!!

        assertTrue(composed.startsWith("Brand: Amul\nPack size: 500 ml\n"))
        assertTrue(composed.endsWith("Product link: https://shop.test/x"))
        assertTrue(composed.length <= 500)
    }
}
