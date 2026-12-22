package com.balaji.provision.ui.profile

import org.junit.Assert.assertEquals
import org.junit.Test

class ReferralGoalTest {
    @Test
    fun `a goal names the number of friends and nothing about the offer`() {
        assertEquals("Refer 1 friend, get a coupon", referralGoal(1))
        assertEquals("Refer 3 friends, get a coupon", referralGoal(3))
    }
}
