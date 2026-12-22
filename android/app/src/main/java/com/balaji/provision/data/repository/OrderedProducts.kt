package com.balaji.provision.data.repository

import com.balaji.provision.BuildConfig
import com.balaji.provision.data.auth.AuthRepository
import com.balaji.provision.data.network.SupabaseApi
import kotlinx.coroutines.CancellationException
import javax.inject.Inject

/**
 * What the signed-in customer has ordered before, newest first. RLS limits `orders` to the caller.
 * Lines removed before billing were never bought, so they are skipped. Null means it is not known:
 * signed out, or the request failed.
 */
class OrderedProducts @Inject constructor(
    private val api: SupabaseApi,
    private val authRepository: AuthRepository
) {
    suspend fun ids(): List<String>? {
        val userId = authRepository.session.value?.userId ?: return null
        val token = authRepository.authorizedToken() ?: return null
        return try {
            val response = api.getOrders(
                apiKey = BuildConfig.SUPABASE_ANON_KEY,
                auth = "Bearer $token",
                customerId = "eq.$userId"
            )
            response.body()?.takeIf { response.isSuccessful }
                ?.flatMap { it.order_items.orEmpty() }
                ?.filter { it.removed_at.isNullOrBlank() }
                ?.mapNotNull { it.product_id }
                ?.distinct()
        } catch (e: CancellationException) {
            throw e
        } catch (_: Exception) {
            null
        }
    }
}
