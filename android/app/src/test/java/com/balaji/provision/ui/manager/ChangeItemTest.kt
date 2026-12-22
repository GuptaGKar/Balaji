package com.balaji.provision.ui.manager

import com.balaji.provision.data.repository.ChangeItemOutcome
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class ChangeItemTest {
    @Test
    fun `only fewer than ordered can be sent`() {
        assertEquals(1L, quantityToSend("1", ordered = 2, step = 1))
        assertEquals(0L, quantityToSend("0", ordered = 2, step = 1))
        listOf("2", "3", "-1", "", "one", "99999999999999999999").forEach {
            assertNull(it, quantityToSend(it, ordered = 2, step = 1))
        }
    }

    @Test
    fun `a weight must be one the shop sells`() {
        assertEquals(750L, quantityToSend(" 750 ", ordered = 1000, step = 50))
        assertNull(quantityToSend("760", ordered = 1000, step = 50))
    }

    @Test
    fun `a free gift is sent whole or not at all`() {
        assertEquals(0L, quantityToSend("0", ordered = 2, step = 2))
        assertNull(quantityToSend("1", ordered = 2, step = 2))
    }

    @Test
    fun `staff are told the server's total, a lost coupon and a cancelled order`() {
        fun message(cancelled: Boolean, coupon: Boolean, total: Long?, outOfStock: Boolean = false) =
            changedItemMessage(ChangeItemOutcome(cancelled, coupon, total), outOfStock)
        assertEquals("Order updated. New total: ₹130.00", message(false, false, 13000))
        assertEquals("The coupon no longer fits and was taken off. New total: ₹200.00", message(false, true, 20000))
        assertEquals("No items are left, so the order was cancelled.", message(true, false, 0))
        assertEquals("Order updated.", message(false, false, null))
        assertEquals(
            "Order updated. New total: ₹130.00\nThe item is out of stock now.",
            message(false, false, 13000, outOfStock = true)
        )
    }
}
