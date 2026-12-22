package com.balaji.provision.domain.model

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

/** The staff app's one next step, and the group an order is listed in. */
class OrderStepsTest {
    private fun order(status: String) = ManagerOrder(
        id = "o", orderNumber = "1", status = status, grandTotalPaise = 0, createdAt = "", paymentMethod = null,
        paymentStatus = null, codCollectedPaise = null, recipientName = "", phone = "", addressLines = "",
        customerNote = null, itemSubtotalPaise = 0, deliveryFeePaise = 0, taxPaise = 0
    )

    @Test
    fun `every open order has one next step, and stopping is kept apart`() {
        val path = listOf("pending_review", "accepted", "preparing", "ready_for_dispatch", "out_for_delivery", "delivered")
        path.zipWithNext().forEach { (now, next) ->
            assertEquals(next, order(now).nextStep?.toStatus)
            assertEquals(true, order(now).stopAction?.requiresReason)
        }
        assertNull(order("delivered").nextStep)
        assertNull(order("cancelled").stopAction)
    }

    @Test
    fun `sending and delivering need their own photo`() {
        assertEquals("dispatch", order("ready_for_dispatch").nextStep?.proofStage)
        assertEquals("delivery", order("out_for_delivery").nextStep?.proofStage)
        assertNull(order("accepted").nextStep?.proofStage)
    }

    @Test
    fun `orders are new, in progress or done`() {
        assertEquals(OrderGroup.New, order("pending_review").group)
        listOf("accepted", "preparing", "ready_for_dispatch", "out_for_delivery").forEach {
            assertEquals(it, OrderGroup.InProgress, order(it).group)
        }
        listOf("delivered", "cancelled", "rejected", "delivery_failed").forEach {
            assertEquals(it, OrderGroup.Done, order(it).group)
        }
    }

    @Test
    fun `a loose item reads as a weight however the shop stores its type`() {
        listOf("WEIGHTED", "weighted").forEach {
            assertEquals("500 g", formatBaseQuantity(it, 500, "kg"))
            assertEquals("1 kg 250 g", formatBaseQuantity(it, 1250, "kg"))
        }
        assertEquals("2 x pack", formatBaseQuantity("PACKED", 2, "pack"))
    }

    @Test
    fun `items are ticked after accepting and changed until packed`() {
        assertEquals(listOf("accepted", "preparing"), statuses.filter { order(it).isPacking })
        assertEquals(listOf("pending_review", "accepted", "preparing"), statuses.filter { order(it).canChangeItems })
    }

    private val statuses = listOf(
        "pending_review", "accepted", "preparing", "ready_for_dispatch", "out_for_delivery", "delivered",
        "rejected", "cancelled", "delivery_failed"
    )
}
