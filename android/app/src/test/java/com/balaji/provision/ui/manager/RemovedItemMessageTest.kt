package com.balaji.provision.ui.manager

import com.balaji.provision.data.repository.RemoveItemOutcome
import org.junit.Assert.assertTrue
import org.junit.Test

class RemovedItemMessageTest {

    private fun message(cancelled: Boolean, couponRemoved: Boolean) =
        removedItemMessage("Rice", RemoveItemOutcome(cancelled, couponRemoved))

    @Test
    fun `plain removal mentions the new total`() {
        assertTrue(message(false, false).contains("recalculated"))
    }

    @Test
    fun `removed coupon is called out`() {
        assertTrue(message(false, true).contains("coupon was taken off"))
    }

    @Test
    fun `cancellation wins over the coupon note`() {
        assertTrue(message(true, true).contains("cancelled"))
    }
}
