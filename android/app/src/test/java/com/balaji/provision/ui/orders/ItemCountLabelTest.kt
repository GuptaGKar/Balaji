package com.balaji.provision.ui.orders

import org.junit.Assert.assertEquals
import org.junit.Test

class ItemCountLabelTest {
    private fun item(removed: Boolean) =
        OrderItemView("i", "Rusk", 1, 100, "PACKED", "pack", removed = removed, removedReason = null)

    @Test
    fun `what the store left out is not counted`() {
        assertEquals("1 item", itemCountLabel(listOf(item(false), item(true))))
        assertEquals("2 items", itemCountLabel(listOf(item(false), item(false), item(true))))
    }

    @Test
    fun `an order with everything taken off still says what it was for`() {
        assertEquals("2 items", itemCountLabel(listOf(item(true), item(true))))
    }
}
