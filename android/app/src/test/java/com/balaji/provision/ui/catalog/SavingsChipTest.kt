package com.balaji.provision.ui.catalog

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

/**
 * The savings indicator on Product Details.
 *
 * It is derived from the two server prices instead of from a promo field, so the one place the
 * app states a saving cannot state one that the bill will not show.
 */
class SavingsChipTest {

    @Test
    fun `a saving is stated in money, never as a percentage`() {
        assertEquals("₹4 OFF", savingsChipLabel(mrpPaise = 2400L, pricePaise = 2000L))
        assertEquals("₹0.50 OFF", savingsChipLabel(mrpPaise = 2050L, pricePaise = 2000L))
    }

    @Test
    fun `no MRP means no claim`() {
        assertNull(savingsChipLabel(mrpPaise = null, pricePaise = 2000L))
    }

    @Test
    fun `a price at or above the list price produces no chip`() {
        assertNull(savingsChipLabel(mrpPaise = 2000L, pricePaise = 2000L))
        assertNull(savingsChipLabel(mrpPaise = 1900L, pricePaise = 2000L))
    }
}
