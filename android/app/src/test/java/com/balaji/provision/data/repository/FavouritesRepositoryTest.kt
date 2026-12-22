package com.balaji.provision.data.repository

import com.balaji.provision.data.auth.AuthRepository
import com.balaji.provision.data.auth.AuthSession
import com.balaji.provision.data.network.FavouriteRequest
import com.balaji.provision.data.network.SupabaseApi
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.test.runTest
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
 * The unfavourite DELETE sends the product id as a filter, and PostgREST rejects a bare
 * value with PGRST100 (HTTP 400). Found while verifying the restock-alert filter on
 * 2026-12-08: same root cause, pre-existing call site. The prefix is pinned here.
 */
class FavouritesRepositoryTest {

    private val api: SupabaseApi = mock()
    private val auth: AuthRepository = mock()
    private val repository = FavouritesRepositoryImpl(api, auth, CatalogRepository())

    private suspend fun signIn() {
        whenever(auth.session).thenReturn(
            MutableStateFlow(AuthSession("customer-1", "access", "refresh", Long.MAX_VALUE))
        )
        whenever(auth.authorizedToken()).thenReturn("access")
    }

    @Test
    fun `removing a favourite filters with an explicit eq operator`() = runTest {
        signIn()
        whenever(api.removeFavourite(any(), any(), any(), any()))
            .thenReturn(Response.success(Unit))

        val result = repository.remove("product-1")

        assertTrue(result is RequestOutcome.Success)
        verify(api).removeFavourite(any(), any(), eq("eq.product-1"), any())
    }

    @Test
    fun `adding a favourite sends the signed in customer and the product`() = runTest {
        signIn()
        whenever(api.addFavourite(any(), any(), any(), any(), any()))
            .thenReturn(Response.success(Unit))
        val captor = argumentCaptor<FavouriteRequest>()

        val result = repository.add("product-1")

        assertTrue(result is RequestOutcome.Success)
        verify(api).addFavourite(any(), any(), any(), any(), captor.capture())
        assertEquals("customer-1", captor.firstValue.customer_id)
        assertEquals("product-1", captor.firstValue.product_id)
    }

    @Test
    fun `removing without a session asks the customer to sign in`() = runTest {
        whenever(auth.session).thenReturn(MutableStateFlow(null))
        whenever(auth.authorizedToken()).thenReturn(null)

        val result = repository.remove("product-1")

        assertTrue(result is RequestOutcome.Failure)
        assertEquals(
            "Sign in to save favourites.",
            (result as RequestOutcome.Failure).message
        )
    }
}
