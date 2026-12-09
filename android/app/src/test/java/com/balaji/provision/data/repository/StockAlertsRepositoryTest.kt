package com.balaji.provision.data.repository

import com.balaji.provision.data.auth.AuthRepository
import com.balaji.provision.data.auth.AuthSession
import com.balaji.provision.data.network.StockAlertRequest
import com.balaji.provision.data.network.StockAlertResponse
import com.balaji.provision.data.network.SupabaseApi
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.test.runTest
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.ResponseBody.Companion.toResponseBody
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.mockito.kotlin.any
import org.mockito.kotlin.argumentCaptor
import org.mockito.kotlin.eq
import org.mockito.kotlin.mock
import org.mockito.kotlin.verify
import org.mockito.kotlin.whenever
import retrofit2.Response

/**
 * PostgREST rejects a bare filter value with PGRST100, so every filter has to carry an
 * explicit operator. The on-device run of 2026-12-08 hit exactly that: the check came back
 * 400 and the screen showed "Could not check your restock alert." even though the table
 * existed. These tests pin the "eq." prefix so it cannot regress.
 */
class StockAlertsRepositoryTest {

    private val api: SupabaseApi = mock()
    private val auth: AuthRepository = mock()
    private val repository = StockAlertsRepositoryImpl(api, auth)

    private suspend fun signIn() {
        whenever(auth.session).thenReturn(
            MutableStateFlow(AuthSession("customer-1", "access", "refresh", Long.MAX_VALUE))
        )
        whenever(auth.authorizedToken()).thenReturn("access")
    }

    @Test
    fun `checking an alert filters with an explicit eq operator`() = runTest {
        signIn()
        whenever(api.getStockAlerts(any(), any(), any(), any()))
            .thenReturn(Response.success(listOf(StockAlertResponse(product_id = "product-1"))))

        val result = repository.isSubscribed("product-1")

        assertTrue(result is RequestOutcome.Success)
        assertEquals(true, (result as RequestOutcome.Success).value)
        verify(api).getStockAlerts(any(), any(), eq("eq.product-1"), any())
    }

    @Test
    fun `an empty result means not subscribed`() = runTest {
        signIn()
        whenever(api.getStockAlerts(any(), any(), any(), any()))
            .thenReturn(Response.success(emptyList()))

        val result = repository.isSubscribed("product-1")

        assertTrue(result is RequestOutcome.Success)
        assertEquals(false, (result as RequestOutcome.Success).value)
    }

    @Test
    fun `a rejected check reports the honest message`() = runTest {
        signIn()
        whenever(api.getStockAlerts(any(), any(), any(), any())).thenReturn(
            Response.error(
                400,
                """{"code":"PGRST100"}""".toResponseBody("application/json".toMediaType())
            )
        )

        val result = repository.isSubscribed("product-1")

        assertTrue(result is RequestOutcome.Failure)
        assertEquals(
            "Could not check your restock alert.",
            (result as RequestOutcome.Failure).message
        )
    }

    @Test
    fun `unsubscribing deletes with an explicit eq operator`() = runTest {
        signIn()
        whenever(api.removeStockAlert(any(), any(), any(), any()))
            .thenReturn(Response.success(Unit))

        val result = repository.unsubscribe("product-1")

        assertTrue(result is RequestOutcome.Success)
        verify(api).removeStockAlert(any(), any(), eq("eq.product-1"), any())
    }

    @Test
    fun `subscribing sends the signed in customer and the product`() = runTest {
        signIn()
        whenever(api.addStockAlert(any(), any(), any(), any(), any()))
            .thenReturn(Response.success(Unit))
        val captor = argumentCaptor<StockAlertRequest>()

        val result = repository.subscribe("product-1")

        assertTrue(result is RequestOutcome.Success)
        verify(api).addStockAlert(any(), any(), any(), any(), captor.capture())
        assertEquals("customer-1", captor.firstValue.user_id)
        assertEquals("product-1", captor.firstValue.product_id)
    }

    @Test
    fun `checking without a session asks the customer to sign in`() = runTest {
        whenever(auth.session).thenReturn(MutableStateFlow(null))
        whenever(auth.authorizedToken()).thenReturn(null)

        val result = repository.isSubscribed("product-1")

        assertTrue(result is RequestOutcome.Failure)
        assertEquals(
            "Sign in to get restock alerts.",
            (result as RequestOutcome.Failure).message
        )
    }
}
