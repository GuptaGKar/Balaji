package com.balaji.provision.ui.orders

import com.balaji.provision.ui.i18n.AppLanguage
import com.balaji.provision.ui.i18n.AppStrings
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class OrderFiltersTest {

    private fun order(id: String, status: String, created: String?) = OrderView(
        id = id,
        publicOrderNumber = id,
        status = status,
        itemSubtotalPaise = 0,
        deliveryFeePaise = 0,
        grandTotalPaise = 0,
        createdAt = "",
        createdAtRaw = created,
        items = emptyList()
    )

    private val orders = listOf(
        order("old-delivered", "delivered", "2026-12-01T10:00:00+00:00"),
        order("newest", "preparing", "2026-12-03T10:00:00.5+00:00"),
        order("cancelled", "cancelled", "2026-12-02T10:00:00+00:00"),
        order("same-day", "pending_review", "2026-12-03T10:00:00+00:00"),
        order("undated", "rejected", null)
    )

    @Test
    fun `only finished orders stop being live`() {
        listOf("delivered", "cancelled", "rejected", "delivery_failed", "DELIVERED").forEach {
            assertFalse(it, isLiveOrder(it))
        }
        listOf("pending_review", "accepted", "preparing", "ready_for_dispatch", "out_for_delivery")
            .forEach { assertTrue(it, isLiveOrder(it)) }
    }

    @Test
    fun `a status this app does not know yet is live, not hidden in previous`() {
        assertTrue(isLiveOrder("awaiting_pickup"))
    }

    @Test
    fun `all is every order, newest first`() {
        assertEquals(
            listOf("newest", "same-day", "cancelled", "old-delivered", "undated"),
            ordersFor(OrdersTab.ALL, orders).map { it.id }
        )
    }

    @Test
    fun `current and previous split the list without losing or repeating an order`() {
        val current = ordersFor(OrdersTab.CURRENT, orders).map { it.id }
        val previous = ordersFor(OrdersTab.PREVIOUS, orders).map { it.id }
        assertEquals(listOf("newest", "same-day"), current)
        assertEquals(listOf("cancelled", "old-delivered", "undated"), previous)
        assertEquals(orders.size, (current + previous).toSet().size)
    }

    @Test
    fun `filter labels and the live label are translated`() {
        val hindi = AppStrings(AppLanguage.HINDI)
        (OrdersTab.entries.map { it.label } + "Live order").forEach {
            assertNotEquals("missing Hindi for: $it", it, hindi.text(it))
        }
    }
}
