package com.balaji.provision.data.repository

import com.balaji.provision.data.auth.AuthRepository
import com.balaji.provision.data.network.EnterReferralCodeRequest
import com.balaji.provision.data.network.EnterReferralCodeResponse
import com.balaji.provision.data.network.ReferralRewardResponse
import com.balaji.provision.data.network.ReferralSummaryResponse
import com.balaji.provision.data.network.ScratchCardResponse
import com.balaji.provision.data.network.ScratchCardsResponse
import com.balaji.provision.data.network.ScratchMyCardRequest
import com.balaji.provision.data.network.ScratchMyCardResponse
import com.balaji.provision.data.network.SupabaseApi
import kotlinx.coroutines.test.runTest
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.ResponseBody.Companion.toResponseBody
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.mockito.kotlin.any
import org.mockito.kotlin.argumentCaptor
import org.mockito.kotlin.eq
import org.mockito.kotlin.mock
import org.mockito.kotlin.never
import org.mockito.kotlin.verify
import org.mockito.kotlin.whenever
import retrofit2.Response

class RewardsRepositoryTest {

    private val api: SupabaseApi = mock()
    private val auth: AuthRepository = mock()
    private val repository = RewardsRepositoryImpl(api, auth)

    private suspend fun signIn() {
        whenever(auth.authorizedToken()).thenReturn("access")
    }

    private fun errorBody(json: String) =
        json.toResponseBody("application/json".toMediaType())

    @Test
    fun `referral summary sends the customer token and maps rewards with caps`() = runTest {
        signIn()
        val authCaptor = argumentCaptor<String>()
        whenever(api.getMyReferralSummary(any(), authCaptor.capture(), any(), any())).thenReturn(
            Response.success(
                ReferralSummaryResponse(
                    enabled = true,
                    code = "BPSABC234",
                    can_enter_code = true,
                    has_delivered_order = false,
                    pending_referrals = 2,
                    rewarded_referrals = 1,
                    referrer_reward_issued = true,
                    rewards = listOf(
                        ReferralRewardResponse(
                            role = "referrer",
                            coupon_code = "REF-XXXX",
                            description = "Referral reward",
                            discount_type = "percent_off",
                            discount_value = 10,
                            min_order_paise = 10000,
                            max_discount_paise = 10000,
                            times_used = 0,
                            usage_limit = 1
                        )
                    )
                )
            )
        )

        val result = repository.loadReferralSummary()

        assertTrue(result is RewardsResult.Success)
        val summary = (result as RewardsResult.Success).value
        assertEquals("Bearer access", authCaptor.firstValue)
        assertEquals("BPSABC234", summary.code)
        assertTrue(summary.canEnterCode)
        assertEquals(2, summary.pendingReferrals)
        assertEquals(1, summary.rewardedReferrals)
        assertEquals(1, summary.rewards.size)
        val reward = summary.rewards.single()
        assertEquals("referrer", reward.role)
        assertEquals("REF-XXXX", reward.couponCode)
        assertEquals(10000L, reward.maxDiscountPaise)
        assertEquals(10000L, reward.minOrderPaise)
        assertFalse(reward.isUsed)
        assertTrue(reward.discountLabel.startsWith("Up to ₹100"))
        assertTrue(reward.discountLabel.contains("₹100 or more"))
    }

    @Test
    fun `referral offers say what the friend and the customer get`() = runTest {
        signIn()
        val json = """{"enabled":true,"code":"BPSABC234","rewarded_referrals":1,
            "friend_offer":{"discount_type":"rupees_off","discount_value":3000,"min_order_paise":20000,"max_discount_paise":null,"free_item_names":[]},
            "offers":[{"referral_count":1,"discount_type":"percent_off","discount_value":25,"min_order_paise":0,"max_discount_paise":10000,"free_item_names":[]},
                      {"referral_count":3,"discount_type":"free_item","discount_value":0,"min_order_paise":0,"max_discount_paise":null,"free_item_names":["Tea","Sugar"]}]}"""
        whenever(api.getMyReferralSummary(any(), any(), any(), any())).thenReturn(
            Response.success(kotlinx.serialization.json.Json.decodeFromString<ReferralSummaryResponse>(json))
        )

        val summary = (repository.loadReferralSummary() as RewardsResult.Success).value

        assertEquals("₹30 off on orders of ₹200 or more", summary.friendOffer?.label)
        assertEquals(listOf("25% off (up to ₹100)", "Free Tea or Sugar"), summary.offers.map { it.label })
        assertEquals("one friend is done, so three is next", 3, summary.nextOffer?.referralCount)
        assertEquals(null, summary.copy(rewardedReferrals = 3).nextOffer)
        assertTrue(summary.isShown)
        assertFalse("nothing is shown while referrals are off", summary.copy(enabled = false).isShown)
        assertTrue(summary.isWorthSharing)
        assertTrue("the friend still gains", summary.copy(offers = emptyList()).isWorthSharing)
        assertFalse(summary.copy(enabled = false).isWorthSharing)
        assertFalse(summary.copy(code = null).isWorthSharing)
        assertFalse(summary.copy(offers = emptyList(), friendOffer = null).isWorthSharing)
    }

    @Test
    fun `a code copied with spaces or a dash is cleaned`() {
        assertEquals("BPSABC234", cleanReferralCode(" bps-abc 234\n"))
    }

    @Test
    fun `referral summary requires a signed in customer`() = runTest {
        whenever(auth.authorizedToken()).thenReturn(null)

        val result = repository.loadReferralSummary()

        assertTrue(result is RewardsResult.Failure)
        assertTrue((result as RewardsResult.Failure).message.contains("Sign in"))
        verify(api, never()).getMyReferralSummary(any(), any(), any(), any())
    }

    @Test
    fun `referral summary maps a server error payload`() = runTest {
        signIn()
        whenever(api.getMyReferralSummary(any(), any(), any(), any())).thenReturn(
            Response.error(403, errorBody("""{"message":"Customer access required"}"""))
        )

        val result = repository.loadReferralSummary()

        assertEquals(
            "Customer access required",
            (result as RewardsResult.Failure).message
        )
    }

    @Test
    fun `a missing server function never shows database text to the customer`() = runTest {
        signIn()
        whenever(api.getMyReferralSummary(any(), any(), any(), any())).thenReturn(
            Response.error(
                404,
                errorBody(
                    """{"code":"PGRST202","message":"Could not find the function public.get_my_referral_summary"}"""
                )
            )
        )

        val result = repository.loadReferralSummary()

        assertEquals(
            "Could not load your referral details.",
            (result as RewardsResult.Failure).message
        )
    }

    @Test
    fun `entering a referral code normalises the code and returns the server message`() = runTest {
        signIn()
        val requestCaptor = argumentCaptor<EnterReferralCodeRequest>()
        whenever(api.enterReferralCode(any(), eq("Bearer access"), any(), requestCaptor.capture()))
            .thenReturn(
                Response.success(
                    EnterReferralCodeResponse(
                        success = true,
                        redemption_id = "red-1",
                        status = "pending",
                        message = "Referral code saved."
                    )
                )
            )

        val result = repository.enterReferralCode("  bpsabc234 ")

        assertEquals(RewardsResult.Success("Referral code saved."), result)
        assertEquals("BPSABC234", requestCaptor.firstValue.p_code)
    }

    @Test
    fun `a short referral code is rejected locally without calling the server`() = runTest {
        signIn()

        val result = repository.enterReferralCode(" ab ")

        assertTrue(result is RewardsResult.Failure)
        verify(api, never()).enterReferralCode(any(), any(), any(), any())
    }

    @Test
    fun `entering a referral code surfaces the server rejection message`() = runTest {
        signIn()
        whenever(api.enterReferralCode(any(), any(), any(), any())).thenReturn(
            Response.success(
                EnterReferralCodeResponse(
                    error = "SELF_REFERRAL",
                    message = "You cannot use your own referral code."
                )
            )
        )

        val result = repository.enterReferralCode("BPSOWN123")

        assertEquals(
            "You cannot use your own referral code.",
            (result as RewardsResult.Failure).message
        )
    }

    @Test
    fun `scratch cards map progress and card states`() = runTest {
        signIn()
        whenever(api.getMyScratchCards(any(), any(), any(), any())).thenReturn(
            Response.success(
                ScratchCardsResponse(
                    enabled = true,
                    orders_per_card = 5,
                    reward_expiry_days = 30,
                    delivered_count = 12,
                    available_count = 1,
                    orders_until_next = 3,
                    cards = listOf(
                        ScratchCardResponse(
                            id = "card-1",
                            earned_at = "2026-12-01T10:00:00+00:00",
                            status = "available"
                        ),
                        ScratchCardResponse(
                            id = "card-2",
                            earned_at = "2026-11-20T10:00:00+00:00",
                            status = "revealed",
                            reward_title = "10% off",
                            reward_discount_type = "percent_off",
                            reward_discount_value = 10,
                            reward_max_discount_paise = 10000,
                            coupon_code = "SCR-1234",
                            coupon_expires_at = "2026-12-20T10:00:00+00:00",
                            coupon_times_used = 0,
                            coupon_usage_limit = 1
                        )
                    )
                )
            )
        )

        val result = repository.loadScratchCards()

        assertTrue(result is RewardsResult.Success)
        val summary = (result as RewardsResult.Success).value
        assertEquals(5, summary.ordersPerCard)
        assertEquals(12, summary.deliveredCount)
        assertEquals(3, summary.ordersUntilNext)
        assertEquals(1, summary.availableCount)
        assertFalse(summary.cards[0].isRevealed)
        assertTrue(summary.cards[1].isRevealed)
        assertEquals("SCR-1234", summary.cards[1].couponCode)
        assertFalse(summary.cards[1].couponUsed)
        assertTrue(summary.cards[1].rewardLabel.startsWith("Up to ₹100"))
    }

    @Test
    fun `an unrevealed card with null reward and coupon fields still parses`() = runTest {
        signIn()
        whenever(api.getMyScratchCards(any(), any(), any(), any())).thenReturn(
            Response.success(
                ScratchCardsResponse(
                    enabled = true,
                    orders_per_card = 5,
                    reward_expiry_days = 30,
                    delivered_count = 8,
                    available_count = 1,
                    orders_until_next = 5,
                    // Real server payload for an unrevealed card: every reward/coupon
                    // field is present as JSON null, not absent.
                    cards = listOf(
                        ScratchCardResponse(
                            id = "card-1",
                            earned_at = "2026-12-17T10:00:00+00:00",
                            status = "available"
                        )
                    )
                )
            )
        )

        val result = repository.loadScratchCards()

        assertTrue(result is RewardsResult.Success)
        val card = (result as RewardsResult.Success).value.cards.single()
        assertFalse(card.isRevealed)
        assertEquals(0, card.rewardDiscountValue)
        assertEquals(0, card.rewardMinOrderPaise)
        assertEquals(0, card.couponTimesUsed)
        assertNull(card.couponCode)
    }

    @Test
    fun `a referral reward whose coupon row was deleted still parses`() = runTest {
        signIn()
        whenever(api.getMyReferralSummary(any(), any(), any(), any())).thenReturn(
            Response.success(
                ReferralSummaryResponse(
                    enabled = true,
                    code = "BPSABC234",
                    rewards = listOf(
                        ReferralRewardResponse(
                            role = "referrer",
                            coupon_code = null,
                            discount_type = null,
                            discount_value = null,
                            min_order_paise = null,
                            times_used = null
                        )
                    )
                )
            )
        )

        val result = repository.loadReferralSummary()

        assertTrue(result is RewardsResult.Success)
        val reward = (result as RewardsResult.Success).value.rewards.single()
        assertNull(reward.couponCode)
        assertEquals(0, reward.discountValue)
        assertEquals(0, reward.minOrderPaise)
        assertEquals(0, reward.timesUsed)
    }

    @Test
    fun `scratching a card sends its id and maps the reveal`() = runTest {
        signIn()
        val requestCaptor = argumentCaptor<ScratchMyCardRequest>()
        whenever(api.scratchMyCard(any(), eq("Bearer access"), any(), requestCaptor.capture()))
            .thenReturn(
                Response.success(
                    ScratchMyCardResponse(
                        success = true,
                        card_id = "card-1",
                        coupon_code = "SCR-9999",
                        coupon_expires_at = "2026-12-31T10:00:00+00:00",
                        reward_title = "₹50 off",
                        reward_discount_type = "rupees_off",
                        reward_discount_value = 5000
                    )
                )
            )

        val result = repository.scratchCard("card-1")

        assertTrue(result is RewardsResult.Success)
        val reveal = (result as RewardsResult.Success).value
        assertEquals("card-1", requestCaptor.firstValue.p_card_id)
        assertEquals("SCR-9999", reveal.couponCode)
        assertEquals("₹50 off", reveal.rewardLabel)
        assertFalse(reveal.alreadyRevealed)
    }

    @Test
    fun `scratch failures keep the server message or a friendly fallback`() = runTest {
        signIn()
        whenever(api.scratchMyCard(any(), any(), any(), any())).thenReturn(
            Response.error(400, errorBody("""{"error":"CARD_UNAVAILABLE","message":"Card already used"}"""))
        )

        val result = repository.scratchCard("card-1")

        assertEquals("Card already used", (result as RewardsResult.Failure).message)
    }

    @Test
    fun `scratch without a card id does not call the server`() = runTest {
        signIn()

        val result = repository.scratchCard("  ")

        assertTrue(result is RewardsResult.Failure)
        verify(api, never()).scratchMyCard(any(), any(), any(), any())
    }

    @Test
    fun `network failures return a retryable message`() = runTest {
        signIn()
        whenever(api.getMyScratchCards(any(), any(), any(), any()))
            .thenThrow(RuntimeException("offline"))

        val result = repository.loadScratchCards()

        assertTrue(result is RewardsResult.Failure)
        assertTrue((result as RewardsResult.Failure).message.contains("connection"))
    }
}
