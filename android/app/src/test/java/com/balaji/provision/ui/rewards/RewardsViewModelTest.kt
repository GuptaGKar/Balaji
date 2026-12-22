package com.balaji.provision.ui.rewards

import com.balaji.provision.data.repository.RewardsRepository
import com.balaji.provision.data.repository.RewardsResult
import com.balaji.provision.domain.model.ReferralReward
import com.balaji.provision.domain.model.ReferralSummary
import com.balaji.provision.domain.model.ScratchCard
import com.balaji.provision.domain.model.ScratchCardsSummary
import com.balaji.provision.domain.model.ScratchReveal
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.setMain
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test

@OptIn(ExperimentalCoroutinesApi::class)
class RewardsViewModelTest {

    private val dispatcher = UnconfinedTestDispatcher()
    private lateinit var repository: FakeRewardsRepository
    private lateinit var viewModel: RewardsViewModel

    @Before
    fun setUp() {
        Dispatchers.setMain(dispatcher)
        repository = FakeRewardsRepository()
        viewModel = RewardsViewModel(repository)
    }

    @After
    fun tearDown() {
        Dispatchers.resetMain()
    }

    @Test
    fun `refresh loads referral and scratch data`() = runTest(dispatcher) {
        viewModel.refresh()
        advanceUntilIdle()

        val state = viewModel.state.value
        assertEquals("BPSABC234", state.referral?.code)
        assertEquals(2, state.scratch?.availableCount)
        assertFalse(state.isLoadingReferral)
        assertFalse(state.isLoadingScratch)
        assertTrue(state.hasLoaded)
        assertNull(state.referralError)
        assertNull(state.scratchError)
    }

    @Test
    fun `load failures show errors without clearing existing state`() = runTest(dispatcher) {
        repository.failReferral = "Could not load referrals."
        repository.failScratch = "Could not load scratch cards."

        viewModel.refresh()
        advanceUntilIdle()

        assertEquals("Could not load referrals.", viewModel.state.value.referralError)
        assertEquals("Could not load scratch cards.", viewModel.state.value.scratchError)
        assertNull(viewModel.state.value.referral)
        assertNull(viewModel.state.value.scratch)
        assertFalse(viewModel.state.value.isLoadingReferral)
        assertFalse(viewModel.state.value.isLoadingScratch)
    }

    @Test
    fun `referral input stays as typed and is tidied when sent`() = runTest(dispatcher) {
        viewModel.onReferralInputChange("bps-abc 234")
        assertEquals("bps-abc 234", viewModel.state.value.referralInput)

        viewModel.submitReferralCode()
        advanceUntilIdle()

        assertEquals("BPSABC234", repository.lastCodeEntered)
    }

    @Test
    fun `short referral code is rejected locally`() = runTest(dispatcher) {
        viewModel.onReferralInputChange("ab")
        viewModel.submitReferralCode()
        advanceUntilIdle()

        assertTrue(viewModel.state.value.referralFeedbackIsError)
        assertEquals("Enter a valid referral code.", viewModel.state.value.referralFeedback)
        assertEquals(0, repository.enterCalls)
    }

    @Test
    fun `successful referral submission clears input, shows feedback and reloads summary`() = runTest(dispatcher) {
        viewModel.refresh()
        advanceUntilIdle()
        repository.enterResult = RewardsResult.Success("Referral code saved.")
        viewModel.onReferralInputChange("bpsfriend1")

        viewModel.submitReferralCode()
        advanceUntilIdle()

        assertEquals(1, repository.enterCalls)
        assertEquals("BPSFRIEND1", repository.lastCodeEntered)
        assertEquals("", viewModel.state.value.referralInput)
        assertEquals("Referral code saved.", viewModel.state.value.referralFeedback)
        assertFalse(viewModel.state.value.referralFeedbackIsError)
        assertFalse(viewModel.state.value.isSubmittingReferral)
        assertEquals(2, repository.referralLoads)
    }

    @Test
    fun `failed referral submission keeps the input and shows the error`() = runTest(dispatcher) {
        repository.enterResult = RewardsResult.Failure("You cannot use your own referral code.")
        viewModel.onReferralInputChange("bpsown123")

        viewModel.submitReferralCode()
        advanceUntilIdle()

        assertEquals("bpsown123", viewModel.state.value.referralInput)
        assertEquals("You cannot use your own referral code.", viewModel.state.value.referralFeedback)
        assertTrue(viewModel.state.value.referralFeedbackIsError)
        assertFalse(viewModel.state.value.isSubmittingReferral)
    }

    @Test
    fun `scratching a card exposes the reveal and reloads the list`() = runTest(dispatcher) {
        viewModel.refresh()
        advanceUntilIdle()

        viewModel.scratch("card-1")
        advanceUntilIdle()

        val state = viewModel.state.value
        assertEquals("card-1", repository.lastScratchedId)
        assertNotNull(state.revealed)
        assertEquals("SCR-1234", state.revealed?.couponCode)
        assertNull(state.scratchingCardId)
        assertNull(state.scratchFeedback)
        assertEquals(2, repository.scratchLoads)
    }

    @Test
    fun `scratch failure reports feedback and clears the busy card`() = runTest(dispatcher) {
        repository.scratchResult = RewardsResult.Failure("Card already revealed.")
        viewModel.refresh()
        advanceUntilIdle()

        viewModel.scratch("card-1")
        advanceUntilIdle()

        assertNull(viewModel.state.value.revealed)
        assertNull(viewModel.state.value.scratchingCardId)
        assertEquals("Card already revealed.", viewModel.state.value.scratchFeedback)
    }

    @Test
    fun `dismiss and clear helpers reset transient feedback`() = runTest(dispatcher) {
        repository.enterResult = RewardsResult.Success("Saved")
        viewModel.onReferralInputChange("bpsfriend1")
        viewModel.submitReferralCode()
        advanceUntilIdle()
        viewModel.dismissRevealed()
        viewModel.clearReferralFeedback()
        viewModel.clearScratchFeedback()

        assertNull(viewModel.state.value.revealed)
        assertNull(viewModel.state.value.referralFeedback)
        assertNull(viewModel.state.value.scratchFeedback)
    }

    @Test
    fun `reset clears state when signed out`() = runTest(dispatcher) {
        viewModel.refresh()
        advanceUntilIdle()

        viewModel.reset()

        assertEquals(RewardsUiState(), viewModel.state.value)
    }

    private class FakeRewardsRepository : RewardsRepository {
        var referralLoads = 0
        var scratchLoads = 0
        var enterCalls = 0
        var lastCodeEntered: String? = null
        var lastScratchedId: String? = null
        var failReferral: String? = null
        var failScratch: String? = null
        var enterResult: RewardsResult<String> =
            RewardsResult.Success("Referral code saved.")
        var scratchResult: RewardsResult<ScratchReveal> = RewardsResult.Success(
            ScratchReveal(
                cardId = "card-1",
                alreadyRevealed = false,
                couponCode = "SCR-1234",
                couponExpiresAt = "2026-12-31T00:00:00+00:00",
                rewardTitle = "10% off",
                rewardDiscountType = "percent_off",
                rewardDiscountValue = 10,
                rewardMinOrderPaise = 0,
                rewardMaxDiscountPaise = 10000
            )
        )

        override suspend fun loadReferralSummary(): RewardsResult<ReferralSummary> {
            referralLoads += 1
            failReferral?.let { return RewardsResult.Failure(it) }
            return RewardsResult.Success(
                ReferralSummary(
                    enabled = true,
                    code = "BPSABC234",
                    canEnterCode = true,
                    hasDeliveredOrder = false,
                    enteredCode = null,
                    redemptionStatus = null,
                    pendingReferrals = 0,
                    rewardedReferrals = 0,
                    referrerRewardIssued = false,
                    refereeRewardIssued = false,
                    rewards = listOf(
                        ReferralReward(
                            role = "referee",
                            couponCode = "REF-1",
                            description = "Welcome reward",
                            discountType = "percent_off",
                            discountValue = 10,
                            maxDiscountPaise = 10000,
                            expiresAt = null,
                            timesUsed = 0,
                            usageLimit = 1,
                            createdAt = null
                        )
                    )
                )
            )
        }

        override suspend fun enterReferralCode(code: String): RewardsResult<String> {
            enterCalls += 1
            lastCodeEntered = code
            return enterResult
        }

        override suspend fun loadScratchCards(): RewardsResult<ScratchCardsSummary> {
            scratchLoads += 1
            failScratch?.let { return RewardsResult.Failure(it) }
            return RewardsResult.Success(
                ScratchCardsSummary(
                    enabled = true,
                    ordersPerCard = 5,
                    rewardExpiryDays = 30,
                    deliveredCount = 5,
                    availableCount = 2,
                    ordersUntilNext = 5,
                    cards = listOf(
                        ScratchCard(
                            id = "card-1",
                            earnedAt = "2026-12-01T00:00:00+00:00",
                            status = "available",
                            revealedAt = null,
                            rewardTitle = null,
                            rewardDiscountType = null,
                            rewardDiscountValue = 0,
                            rewardMinOrderPaise = 0,
                            rewardMaxDiscountPaise = null,
                            couponCode = null,
                            couponDescription = null,
                            couponExpiresAt = null,
                            couponTimesUsed = 0,
                            couponUsageLimit = null
                        )
                    )
                )
            )
        }

        override suspend fun scratchCard(cardId: String): RewardsResult<ScratchReveal> {
            lastScratchedId = cardId
            return scratchResult
        }
    }
}
