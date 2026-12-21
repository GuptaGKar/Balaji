package com.balaji.provision.data.repository

import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.emptyPreferences
import androidx.datastore.preferences.core.stringPreferencesKey
import com.balaji.provision.data.auth.AuthRepository
import com.balaji.provision.data.network.AddressRequest
import com.balaji.provision.data.network.AvailableCouponResponse
import com.balaji.provision.data.network.AvailableCouponsResponse
import com.balaji.provision.data.network.ListAvailableCouponsRequest
import com.balaji.provision.data.network.PlaceOrderPayload
import com.balaji.provision.data.network.PlaceOrderRequest
import com.balaji.provision.data.network.PlaceOrderResponse
import com.balaji.provision.data.network.QuoteCartResponse
import com.balaji.provision.data.network.QuoteCartRequest
import com.balaji.provision.data.network.SupabaseApi
import com.balaji.provision.domain.model.CartItem
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.filterNotNull
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.mockito.Mockito.anyString
import org.mockito.Mockito.mock
import org.mockito.kotlin.any
import org.mockito.kotlin.argumentCaptor
import org.mockito.kotlin.whenever
import retrofit2.Response

class CartRepositoryTest {

    private val api: SupabaseApi = mock(SupabaseApi::class.java)
    private val auth: AuthRepository = mock(AuthRepository::class.java)
    private val dataStore = FakePreferencesDataStore()
    private val cartKey = stringPreferencesKey("cart_items_test")

    private fun repository() = CartRepositoryImpl(api, auth, dataStore, cartKey)

    private fun quoteResponse(
        couponApplied: Boolean = false,
        couponCode: String? = null,
        couponError: String? = null
    ) = QuoteCartResponse(
        lines = emptyList(),
        item_subtotal_paise = 50000,
        discount_paise = 0,
        delivery_fee_paise = 0,
        fee_rule_note = "",
        tax_paise = 0,
        grand_total_paise = 50000,
        below_charge_threshold = false,
        amount_to_free_delivery = 0,
        coupon_code = couponCode,
        coupon_applied = couponApplied,
        coupon_error = couponError
    )

    @Test
    fun `quote uses the signed in customer token so personal coupons work`() = runBlocking {
        whenever(auth.authorizedToken()).thenReturn("user-token")
        val authCaptor = argumentCaptor<String>()
        whenever(api.quoteCart(anyString(), authCaptor.capture(), anyString(), anyString(), any()))
            .thenReturn(Response.success(quoteResponse()))

        val repo = repository()
        repo.addItem(CartItem("product-1", 1))
        repo.refreshQuote()
        withTimeout(5_000) { repo.quoteFlow.filterNotNull().first() }

        assertEquals("Bearer user-token", authCaptor.firstValue)
    }

    @Test
    fun `a rejected coupon is dropped and never blocks placing the order`() = runBlocking {
        whenever(auth.authorizedToken()).thenReturn("user-token")
        val quoteCaptor = argumentCaptor<QuoteCartRequest>()
        whenever(api.quoteCart(anyString(), anyString(), anyString(), anyString(), quoteCaptor.capture()))
            .thenReturn(
                Response.success(
                    quoteResponse(couponApplied = false, couponError = "Coupon code not found.")
                )
            )
        val placeCaptor = argumentCaptor<PlaceOrderRequest>()
        whenever(api.placeOrder(anyString(), anyString(), anyString(), anyString(), placeCaptor.capture()))
            .thenReturn(
                Response.success(
                    PlaceOrderResponse(order_id = "order-1", public_order_number = "BPS-1")
                )
            )

        val repo = repository()
        repo.addItem(CartItem("product-1", 1))
        repo.applyCoupon("BADCODE")
        withTimeout(5_000) { repo.quoteFlow.filterNotNull().first() }
        assertEquals("BADCODE", quoteCaptor.firstValue.p_coupon_code)

        repo.placeOrderRemote(address(), null)

        val payload: PlaceOrderPayload = placeCaptor.firstValue.p_payload
        assertNull(payload.coupon_code)
        assertNull(payload.free_item_product_id)
    }

    @Test
    fun `a removed coupon is omitted from the placed order`() = runBlocking {
        whenever(auth.authorizedToken()).thenReturn("user-token")
        whenever(api.quoteCart(anyString(), anyString(), anyString(), anyString(), any()))
            .thenReturn(
                Response.success(
                    quoteResponse(couponApplied = true, couponCode = "SAVE10")
                )
            )
        val placeCaptor = argumentCaptor<PlaceOrderRequest>()
        whenever(api.placeOrder(anyString(), anyString(), anyString(), anyString(), placeCaptor.capture()))
            .thenReturn(
                Response.success(
                    PlaceOrderResponse(order_id = "order-1", public_order_number = "BPS-1")
                )
            )

        val repo = repository()
        repo.addItem(CartItem("product-1", 1))
        repo.applyCoupon("SAVE10")
        withTimeout(5_000) { repo.quoteFlow.filterNotNull().first() }
        repo.removeCoupon()

        repo.placeOrderRemote(address(), null)

        assertNull(placeCaptor.firstValue.p_payload.coupon_code)
    }

    @Test
    fun `available coupons carry the basket and map the rupee preview`() = runBlocking {
        whenever(auth.authorizedToken()).thenReturn("user-token")
        whenever(api.quoteCart(anyString(), anyString(), anyString(), anyString(), any()))
            .thenReturn(Response.success(quoteResponse()))
        val requestCaptor = argumentCaptor<ListAvailableCouponsRequest>()
        whenever(api.listAvailableCoupons(anyString(), anyString(), anyString(), requestCaptor.capture()))
            .thenReturn(
                Response.success(
                    AvailableCouponsResponse(
                        coupons = listOf(
                            AvailableCouponResponse(
                                code = "SAVE10",
                                description = "10% off",
                                discount_type = "percent_off",
                                discount_value = 10,
                                owner_only = true,
                                source = "scratch_card",
                                eligible = true,
                                discount_paise = 5000,
                                display_amount_paise = 5000,
                                show_as_rupees = true
                            )
                        )
                    )
                )
            )

        val repo = repository()
        repo.addItem(CartItem("product-1", 2))
        repo.setDeliveryPin("560001")

        val result = repo.fetchAvailableCoupons()

        assertNull(result.error)
        assertEquals(1, result.coupons.size)
        val coupon = result.coupons.single()
        assertTrue(coupon.showAsRupees)
        assertEquals(5000L, coupon.displayAmountPaise)
        assertEquals("₹50.00 off", coupon.savingLabel)
        assertTrue(coupon.ownerOnly)
        assertEquals("560001", requestCaptor.firstValue.p_pin_code)
        assertEquals(2L, requestCaptor.firstValue.p_items.single().qty_base)
    }

    @Test
    fun `available coupons require a signed in session`() = runBlocking {
        whenever(auth.authorizedToken()).thenReturn(null)
        val repo = repository()

        val result = repo.fetchAvailableCoupons()

        assertFalse(result.error.isNullOrBlank())
        assertTrue(result.coupons.isEmpty())
    }

    private fun address() = AddressRequest(
        recipient_name = "Test",
        phone = "9999999999",
        address_lines = "1 Test Street",
        postal_code = "560001"
    )

    private class FakePreferencesDataStore : DataStore<Preferences> {
        private val state = MutableStateFlow<Preferences>(emptyPreferences())
        override val data: Flow<Preferences> = state

        override suspend fun updateData(
            transform: suspend (t: Preferences) -> Preferences
        ): Preferences {
            val updated = transform(state.value)
            state.value = updated
            return updated
        }
    }
}
