package com.balaji.provision.ui.orders

import com.balaji.provision.ui.i18n.AppLanguage
import com.balaji.provision.ui.i18n.AppStrings
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class OrderActionsTest {

    @Test
    fun `an order can be modified only before the store accepts it`() {
        assertEquals(OrderAction.MODIFY, orderActionFor("pending_review"))
        assertEquals(OrderAction.MODIFY, orderActionFor("PENDING_REVIEW"))
    }

    @Test
    fun `from acceptance to the doorstep the button tracks the order`() {
        listOf("accepted", "preparing", "ready_for_dispatch", "out_for_delivery").forEach {
            assertEquals(it, OrderAction.TRACK, orderActionFor(it))
        }
    }

    @Test
    fun `finished orders show their details`() {
        listOf("delivered", "cancelled", "rejected", "delivery_failed").forEach {
            assertEquals(it, OrderAction.DETAILS, orderActionFor(it))
        }
    }

    @Test
    fun `an unknown status is never modifiable`() {
        assertEquals(OrderAction.TRACK, orderActionFor("awaiting_pickup"))
        assertEquals(OrderAction.TRACK, orderActionFor(""))
    }

    @Test
    fun `saving is only offered when something changed`() {
        val state = OrderEditState(
            orderId = "o",
            quantities = mapOf("a" to 1L, "b" to 2L),
            originalQuantities = mapOf("b" to 2L, "a" to 1L)
        )
        assertFalse(state.hasChanges)
        assertTrue(state.copy(quantities = mapOf("a" to 2L, "b" to 2L)).hasChanges)
        assertTrue(state.copy(quantities = mapOf("a" to 1L)).hasChanges)
    }

    @Test
    fun `every button label is translated`() {
        val hindi = AppStrings(AppLanguage.HINDI)
        OrderAction.entries.forEach {
            assertNotEquals("missing Hindi for: ${it.label}", it.label, hindi.text(it.label))
        }
    }

    private fun steps(status: String) = trackingSteps(
        OrderView(
            id = "o",
            publicOrderNumber = "o",
            status = status,
            grandTotalPaise = 0,
            createdAt = "",
            createdAtRaw = "2026-12-01T10:00:00+00:00",
            acceptedAtRaw = if (status == "pending_review") null else "2026-12-01T11:00:00+00:00"
        )
    )

    @Test
    fun `an order the store has not accepted is placed, not confirmed`() {
        val steps = steps("pending_review")
        assertEquals("Order placed", steps.single { it.current }.title)
        assertTrue(steps.none { it.done })
        assertEquals(null, steps[1].subtitle)
    }

    @Test
    fun `each status points at its own step`() {
        assertEquals("Order confirmed", steps("accepted").single { it.current }.title)
        assertEquals("Preparing", steps("preparing").single { it.current }.title)
        assertEquals("Preparing", steps("ready_for_dispatch").single { it.current }.title)
        assertEquals("Out for delivery", steps("out_for_delivery").single { it.current }.title)
        assertTrue(steps("delivered").all { it.done })
    }
}
