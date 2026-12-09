package com.balaji.provision.data.repository

import com.balaji.provision.BuildConfig
import com.balaji.provision.data.auth.AuthRepository
import com.balaji.provision.data.network.StockAlertRequest
import com.balaji.provision.data.network.SupabaseApi
import dagger.Module
import dagger.Provides
import dagger.hilt.InstallIn
import dagger.hilt.components.SingletonComponent
import retrofit2.Response
import javax.inject.Inject
import javax.inject.Singleton

/**
 * "Notify me when back in stock" (owner decision 2026-12-08).
 *
 * The row is a customer preference, not a stock reservation; the restock trigger in
 * migration 20261208000001 is what turns it into a push. Owner-only RLS means the
 * repository never has to send a user filter on delete, and the app cannot read or
 * write anybody else's alert even if it tried.
 */
interface StockAlertsRepository {
    suspend fun isSubscribed(productId: String): RequestOutcome<Boolean>
    suspend fun subscribe(productId: String): RequestOutcome<Unit>
    suspend fun unsubscribe(productId: String): RequestOutcome<Unit>
}

@Module
@InstallIn(SingletonComponent::class)
object StockAlertsModule {
    @Provides
    @Singleton
    fun provideStockAlertsRepository(
        api: SupabaseApi,
        authRepository: AuthRepository
    ): StockAlertsRepository = StockAlertsRepositoryImpl(api, authRepository)
}

@Singleton
class StockAlertsRepositoryImpl @Inject constructor(
    private val api: SupabaseApi,
    private val authRepository: AuthRepository
) : StockAlertsRepository {

    override suspend fun isSubscribed(productId: String): RequestOutcome<Boolean> {
        val token = authRepository.authorizedToken()
            ?: return RequestOutcome.Failure("Sign in to get restock alerts.")
        return try {
            // PostgREST needs an explicit operator: a bare value is rejected with PGRST100.
            val response = api.getStockAlerts(
                apiKey = BuildConfig.SUPABASE_ANON_KEY,
                auth = "Bearer $token",
                productId = "eq.$productId"
            )
            if (!response.isSuccessful) {
                return RequestOutcome.Failure("Could not check your restock alert.")
            }
            RequestOutcome.Success(response.body().orEmpty().isNotEmpty())
        } catch (e: Exception) {
            RequestOutcome.Failure("Could not check your restock alert. Check your connection.")
        }
    }

    override suspend fun subscribe(productId: String): RequestOutcome<Unit> =
        write(productId, subscribe = true)

    override suspend fun unsubscribe(productId: String): RequestOutcome<Unit> =
        write(productId, subscribe = false)

    private suspend fun write(productId: String, subscribe: Boolean): RequestOutcome<Unit> {
        val userId = authRepository.session.value?.userId
            ?: return RequestOutcome.Failure("Sign in to get restock alerts.")
        val token = authRepository.authorizedToken()
            ?: return RequestOutcome.Failure("Your session expired. Please sign in again.")
        return try {
            val response: Response<Unit> = if (subscribe) {
                api.addStockAlert(
                    apiKey = BuildConfig.SUPABASE_ANON_KEY,
                    auth = "Bearer $token",
                    body = StockAlertRequest(user_id = userId, product_id = productId)
                )
            } else {
                api.removeStockAlert(
                    apiKey = BuildConfig.SUPABASE_ANON_KEY,
                    auth = "Bearer $token",
                    productId = "eq.$productId"
                )
            }
            if (response.isSuccessful) {
                RequestOutcome.Success(Unit)
            } else {
                RequestOutcome.Failure("Could not update your restock alert.")
            }
        } catch (e: Exception) {
            RequestOutcome.Failure("Could not update your restock alert. Check your connection.")
        }
    }
}
