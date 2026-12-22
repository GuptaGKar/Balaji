package com.balaji.provision.data.repository

import com.balaji.provision.BuildConfig
import com.balaji.provision.data.auth.AuthRepository
import com.balaji.provision.data.network.EnterReferralCodeRequest
import com.balaji.provision.data.network.ReferralOfferResponse
import com.balaji.provision.data.network.ScratchMyCardRequest
import com.balaji.provision.data.network.SupabaseApi
import com.balaji.provision.domain.model.ReferralOffer
import com.balaji.provision.domain.model.ReferralReward
import com.balaji.provision.domain.model.ReferralSummary
import com.balaji.provision.domain.model.ScratchCard
import com.balaji.provision.domain.model.ScratchCardsSummary
import com.balaji.provision.domain.model.ScratchReveal
import dagger.Module
import dagger.Provides
import dagger.hilt.InstallIn
import dagger.hilt.components.SingletonComponent
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import retrofit2.Response
import javax.inject.Inject
import javax.inject.Singleton

sealed interface RewardsResult<out T> {
    data class Success<T>(val value: T) : RewardsResult<T>
    /** [refused]: the server said no, so asking again gives the same answer. */
    data class Failure(val message: String, val refused: Boolean = false) : RewardsResult<Nothing>
}

/** Codes are letters and digits; copying one out of a message brings spaces or dashes along. */
fun cleanReferralCode(text: String): String = text.filter(Char::isLetterOrDigit).uppercase().take(16)

private fun ReferralOfferResponse.toDomain() = ReferralOffer(
    referralCount = referral_count,
    discountType = discount_type,
    discountValue = discount_value ?: 0,
    minOrderPaise = min_order_paise ?: 0,
    maxDiscountPaise = max_discount_paise,
    freeItemNames = free_item_names
)

interface RewardsRepository {
    suspend fun loadReferralSummary(): RewardsResult<ReferralSummary>
    suspend fun enterReferralCode(code: String): RewardsResult<String>
    suspend fun loadScratchCards(): RewardsResult<ScratchCardsSummary>
    suspend fun scratchCard(cardId: String): RewardsResult<ScratchReveal>
}

@Module
@InstallIn(SingletonComponent::class)
object RewardsModule {
    @Provides
    @Singleton
    fun provideRewardsRepository(
        api: SupabaseApi,
        authRepository: AuthRepository
    ): RewardsRepository = RewardsRepositoryImpl(api, authRepository)
}

@Singleton
class RewardsRepositoryImpl @Inject constructor(
    private val api: SupabaseApi,
    private val authRepository: AuthRepository
) : RewardsRepository {

    private val json = Json { ignoreUnknownKeys = true }

    override suspend fun loadReferralSummary(): RewardsResult<ReferralSummary> {
        val token = authRepository.authorizedToken() ?: return signedOut()
        return try {
            val response = api.getMyReferralSummary(
                apiKey = BuildConfig.SUPABASE_ANON_KEY,
                auth = "Bearer $token"
            )
            val body = response.body()
            when {
                !response.isSuccessful -> RewardsResult.Failure(
                    response.errorMessage("Could not load your referral details.")
                )
                body == null -> RewardsResult.Failure("Could not load your referral details.")
                body.error != null -> RewardsResult.Failure(
                    body.message ?: "Could not load your referral details."
                )
                else -> RewardsResult.Success(
                    ReferralSummary(
                        enabled = body.enabled,
                        code = body.code?.takeIf(String::isNotBlank),
                        canEnterCode = body.can_enter_code,
                        hasDeliveredOrder = body.has_delivered_order,
                        enteredCode = body.entered_code?.takeIf(String::isNotBlank),
                        redemptionStatus = body.redemption_status,
                        pendingReferrals = body.pending_referrals,
                        rewardedReferrals = body.rewarded_referrals,
                        referrerRewardIssued = body.referrer_reward_issued,
                        refereeRewardIssued = body.referee_reward_issued,
                        rewards = body.rewards.map { reward ->
                            ReferralReward(
                                role = reward.role,
                                couponCode = reward.coupon_code?.takeIf(String::isNotBlank),
                                description = reward.description.orEmpty(),
                                discountType = reward.discount_type,
                                discountValue = reward.discount_value ?: 0,
                                minOrderPaise = reward.min_order_paise ?: 0,
                                maxDiscountPaise = reward.max_discount_paise,
                                expiresAt = reward.expires_at,
                                timesUsed = reward.times_used ?: 0,
                                usageLimit = reward.usage_limit,
                                createdAt = reward.created_at
                            )
                        },
                        friendOffer = body.friend_offer?.toDomain(),
                        offers = body.offers.map { it.toDomain() }
                    )
                )
            }
        } catch (e: Exception) {
            logFailure("loadReferralSummary failed", e)
            RewardsResult.Failure("Could not reach the store. Check your connection and try again.")
        }
    }

    override suspend fun enterReferralCode(code: String): RewardsResult<String> {
        val clean = cleanReferralCode(code)
        if (clean.length < 4) {
            return RewardsResult.Failure("Enter a valid referral code.")
        }
        val token = authRepository.authorizedToken() ?: return signedOut()
        return try {
            val response = api.enterReferralCode(
                apiKey = BuildConfig.SUPABASE_ANON_KEY,
                auth = "Bearer $token",
                body = EnterReferralCodeRequest(p_code = clean)
            )
            val body = response.body()
            when {
                !response.isSuccessful -> RewardsResult.Failure(
                    response.errorMessage("Could not apply this referral code.")
                )
                body == null -> RewardsResult.Failure("Could not apply this referral code.")
                body.error != null -> RewardsResult.Failure(
                    body.message ?: "Could not apply this referral code.",
                    refused = true
                )
                body.success == true -> RewardsResult.Success(
                    body.message?.takeIf(String::isNotBlank)
                        ?: "Referral code saved. You will get a coupon after your first delivered order."
                )
                else -> RewardsResult.Failure("Could not apply this referral code.")
            }
        } catch (e: Exception) {
            logFailure("enterReferralCode failed", e)
            RewardsResult.Failure("Could not reach the store. Check your connection and try again.")
        }
    }

    override suspend fun loadScratchCards(): RewardsResult<ScratchCardsSummary> {
        val token = authRepository.authorizedToken() ?: return signedOut()
        return try {
            val response = api.getMyScratchCards(
                apiKey = BuildConfig.SUPABASE_ANON_KEY,
                auth = "Bearer $token"
            )
            val body = response.body()
            when {
                !response.isSuccessful -> RewardsResult.Failure(
                    response.errorMessage("Could not load your scratch cards.")
                )
                body == null -> RewardsResult.Failure("Could not load your scratch cards.")
                body.error != null -> RewardsResult.Failure(
                    body.message ?: "Could not load your scratch cards."
                )
                else -> RewardsResult.Success(
                    ScratchCardsSummary(
                        enabled = body.enabled,
                        ordersPerCard = body.orders_per_card,
                        rewardExpiryDays = body.reward_expiry_days,
                        deliveredCount = body.delivered_count,
                        availableCount = body.available_count,
                        ordersUntilNext = body.orders_until_next,
                        cards = body.cards.map { card ->
                            ScratchCard(
                                id = card.id,
                                earnedAt = card.earned_at,
                                status = card.status,
                                revealedAt = card.revealed_at,
                                rewardTitle = card.reward_title,
                                rewardDiscountType = card.reward_discount_type,
                                rewardDiscountValue = card.reward_discount_value ?: 0,
                                rewardMinOrderPaise = card.reward_min_order_paise ?: 0,
                                rewardMaxDiscountPaise = card.reward_max_discount_paise,
                                couponCode = card.coupon_code?.takeIf(String::isNotBlank),
                                couponDescription = card.coupon_description,
                                couponExpiresAt = card.coupon_expires_at,
                                couponTimesUsed = card.coupon_times_used ?: 0,
                                couponUsageLimit = card.coupon_usage_limit
                            )
                        }
                    )
                )
            }
        } catch (e: Exception) {
            logFailure("loadScratchCards failed", e)
            RewardsResult.Failure("Could not reach the store. Check your connection and try again.")
        }
    }

    override suspend fun scratchCard(cardId: String): RewardsResult<ScratchReveal> {
        if (cardId.isBlank()) return RewardsResult.Failure("Select a scratch card to reveal.")
        val token = authRepository.authorizedToken() ?: return signedOut()
        return try {
            val response = api.scratchMyCard(
                apiKey = BuildConfig.SUPABASE_ANON_KEY,
                auth = "Bearer $token",
                body = ScratchMyCardRequest(p_card_id = cardId)
            )
            val body = response.body()
            when {
                !response.isSuccessful -> RewardsResult.Failure(
                    response.errorMessage("Could not scratch this card. Please try again.")
                )
                body == null -> RewardsResult.Failure("Could not scratch this card. Please try again.")
                body.error != null -> RewardsResult.Failure(
                    body.message ?: "Could not scratch this card. Please try again."
                )
                body.success == true -> RewardsResult.Success(
                    ScratchReveal(
                        cardId = body.card_id,
                        alreadyRevealed = body.already_revealed,
                        couponCode = body.coupon_code?.takeIf(String::isNotBlank),
                        couponExpiresAt = body.coupon_expires_at,
                        rewardTitle = body.reward_title,
                        rewardDiscountType = body.reward_discount_type,
                        rewardDiscountValue = body.reward_discount_value ?: 0,
                        rewardMinOrderPaise = body.reward_min_order_paise ?: 0,
                        rewardMaxDiscountPaise = body.reward_max_discount_paise
                    )
                )
                else -> RewardsResult.Failure("Could not scratch this card. Please try again.")
            }
        } catch (e: Exception) {
            logFailure("scratchCard failed", e)
            RewardsResult.Failure("Could not reach the store. Check your connection and try again.")
        }
    }

    /** Logcat on device; unit tests run on the JVM where android.util.Log is not mocked. */
    private fun logFailure(message: String, error: Exception) {
        runCatching { android.util.Log.e("RewardsRepository", message, error) }
    }

    private fun signedOut() = RewardsResult.Failure("Sign in to view your referral and scratch rewards.")

    private fun Response<*>.errorMessage(fallback: String): String {
        val raw = errorBody()?.string().orEmpty()
        val parsed = runCatching { json.decodeFromString<RewardsApiError>(raw) }.getOrNull()
        // PGRST codes come from the API layer (function missing, bad request shape), never from our
        // business rules, so their text names database objects and is not for customers.
        if (parsed?.code?.startsWith("PGRST") == true) return fallback
        return parsed?.error_description
            ?: parsed?.message
            ?: parsed?.msg
            ?: fallback
    }
}

@Serializable
private data class RewardsApiError(
    val code: String? = null,
    val error: String? = null,
    val message: String? = null,
    val msg: String? = null,
    val error_description: String? = null
)
