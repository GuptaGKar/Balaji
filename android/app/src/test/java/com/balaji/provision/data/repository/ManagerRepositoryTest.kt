package com.balaji.provision.data.repository

import com.balaji.provision.data.auth.AuthRepository
import com.balaji.provision.data.network.AdjustStockRequest
import com.balaji.provision.data.network.AdjustStockResponse
import com.balaji.provision.data.network.AssignOrderRequest
import com.balaji.provision.data.network.BroadcastRequest
import com.balaji.provision.data.network.BroadcastSentResponse
import com.balaji.provision.data.network.LowStockProductResponse
import com.balaji.provision.data.network.ManagerActionResponse
import com.balaji.provision.data.network.ManagerOrderItemResponse
import com.balaji.provision.data.network.ManagerOrderResponse
import com.balaji.provision.data.network.RiderAddressSnapshot
import com.balaji.provision.data.network.ReduceOrderItemRequest
import com.balaji.provision.data.network.ReduceOrderItemResponse
import com.balaji.provision.data.network.RiderProfileResponse
import com.balaji.provision.data.network.SupabaseApi
import com.balaji.provision.data.network.TransitionOrderRequest
import com.balaji.provision.data.network.UpdateProductPriceRpcRequest
import kotlinx.serialization.json.JsonObject
import kotlinx.coroutines.test.runTest
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.ResponseBody.Companion.toResponseBody
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.mockito.kotlin.any
import org.mockito.kotlin.anyOrNull
import org.mockito.kotlin.argumentCaptor
import org.mockito.kotlin.eq
import org.mockito.kotlin.isNull
import org.mockito.kotlin.mock
import org.mockito.kotlin.verify
import org.mockito.kotlin.whenever
import retrofit2.Response

class ManagerRepositoryTest {

    private val api: SupabaseApi = mock()
    private val auth: AuthRepository = mock()
    private lateinit var repository: ManagerRepositoryImpl

    @Before
    fun setUp() {
        repository = ManagerRepositoryImpl(api, auth)
    }

    @Test
    fun `load orders maps customer address and totals`() = runTest {
        signIn()
        whenever(
            api.getManagerOrders(any(), any(), anyOrNull(), any(), any(), any())
        ).thenReturn(
            Response.success(
                listOf(
                    ManagerOrderResponse(
                        id = "order-1",
                        public_order_number = "BPS-1001",
                        status = "pending_review",
                        grand_total_paise = 24900,
                        created_at = "2026-10-23T04:30:00Z",
                        payment_method = "cod",
                        payment_status = "unpaid",
                        address_snapshot = RiderAddressSnapshot(
                            recipient_name = "Asha",
                            phone = "9876543210",
                            address_lines = "12, MG Road",
                            city = "Pune",
                            postal_code = "411005"
                        ),
                        item_subtotal_paise = 22500,
                        delivery_fee_paise = 2400
                    )
                )
            )
        )

        val result = repository.loadOrders()

        assertTrue(result is ManagerResult.Success)
        val order = (result as ManagerResult.Success).value.single()
        assertEquals("BPS-1001", order.orderNumber)
        assertEquals("Asha", order.recipientName)
        assertEquals("12, MG Road, Pune, 411005", order.addressLines)
        assertEquals("pending_review", order.status)
        assertEquals(24900, order.grandTotalPaise)
        assertTrue(order.canAssignRider.not())
        assertEquals(
            listOf("accepted", "rejected"),
            order.actions.map { it.toStatus }
        )
    }

    @Test
    fun `order items format weighted quantity in integer units`() = runTest {
        signIn()
        whenever(
            api.getManagerOrderItems(any(), any(), any(), any(), anyOrNull())
        ).thenReturn(
            Response.success(
                listOf(
                    ManagerOrderItemResponse(
                        id = "item-1",
                        name_snapshot = "Basmati rice",
                        quantity_type_snapshot = "weighted",
                        unit_label_snapshot = "kg",
                        qty_base = 1500,
                        unit_price_paise = 12000,
                        line_total_paise = 18000
                    )
                )
            )
        )

        val result = repository.loadOrderItems("order-1")

        assertTrue(result is ManagerResult.Success)
        val item = (result as ManagerResult.Success).value.single()
        assertEquals("1 kg 500 g", item.quantityLabel)
        assertEquals(18000, item.lineTotalPaise)
    }

    @Test
    fun `load order items does not order by the missing created_at column`() = runTest {
        signIn()
        whenever(
            api.getManagerOrderItems(any(), any(), any(), any(), anyOrNull())
        ).thenReturn(Response.success(emptyList()))

        repository.loadOrderItems("order-1")

        verify(api).getManagerOrderItems(any(), any(), any(), any(), isNull())
    }

    @Test
    fun `load low stock maps threshold and packed quantity`() = runTest {
        signIn()
        whenever(
            api.getLowStockProducts(any(), any(), any(), any())
        ).thenReturn(
            Response.success(
                listOf(
                    LowStockProductResponse(
                        id = "product-1",
                        sku = "SKU-1",
                        name = "Toor dal 1kg",
                        stock_qty = 2,
                        low_stock_threshold = 5,
                        quantity_type = "packed",
                        unit_label = "pack"
                    )
                )
            )
        )

        val result = repository.loadLowStock()

        assertTrue(result is ManagerResult.Success)
        val product = (result as ManagerResult.Success).value.single()
        assertEquals("2 x pack", product.quantityLabel)
        assertEquals(5, product.threshold)
    }

    @Test
    fun `load riders omits blank names and phones`() = runTest {
        signIn()
        whenever(
            api.getActiveRiders(any(), any(), any(), any(), any(), any())
        ).thenReturn(
            Response.success(
                listOf(
                    RiderProfileResponse(
                        id = "rider-1",
                        display_name = "",
                        login_id = "RIDER1",
                        phone = null,
                        is_active = true
                    )
                )
            )
        )

        val result = repository.loadRiders()

        assertTrue(result is ManagerResult.Success)
        val rider = (result as ManagerResult.Success).value.single()
        assertEquals("RIDER1", rider.name)
        assertEquals(null, rider.phone)
    }

    @Test
    fun `changing an item sends the new quantity, reason and stock choice, and reads back the total`() = runTest {
        signIn()
        whenever(api.reduceOrderItem(any(), any(), any(), any())).thenReturn(
            Response.success(ReduceOrderItemResponse(success = true, coupon_removed = true, grand_total_paise = 13000))
        )

        val result = repository.reduceOrderItem("order-1", "item-1", 1, "  Damaged ", outOfStock = true)

        assertEquals(
            ManagerResult.Success(ChangeItemOutcome(orderCancelled = false, couponRemoved = true, newTotalPaise = 13000)),
            result
        )
        val sent = argumentCaptor<ReduceOrderItemRequest>()
        verify(api).reduceOrderItem(any(), any(), any(), sent.capture())
        assertEquals(ReduceOrderItemRequest("order-1", "item-1", 1, "Damaged", p_out_of_stock = true), sent.firstValue)
    }

    @Test
    fun `reducing an item after its bill was made shows the server's reason`() = runTest {
        signIn()
        whenever(api.reduceOrderItem(any(), any(), any(), any())).thenReturn(
            Response.success(ReduceOrderItemResponse(error = "BILL_ISSUED", message = "The bill for this order is already made"))
        )
        assertEquals(
            ManagerResult.Failure("The bill for this order is already made"),
            repository.reduceOrderItem("order-1", "item-1", 1, "x", outOfStock = false)
        )
    }

    @Test
    fun `a notification is trimmed, and a refusal is not reported as sent`() = runTest {
        signIn()
        whenever(api.sendBroadcast(any(), any(), any())).thenReturn(
            Response.success(BroadcastSentResponse(success = true, device_count = 7)),
            Response.success(BroadcastSentResponse(error = "TOO_SOON", message = "Wait a moment"))
        )
        assertEquals(ManagerResult.Success(7), repository.sendAnnouncement(" Fresh rusk ", " In the shop now "))
        assertEquals(ManagerResult.Failure("Wait a moment"), repository.sendAnnouncement("Again", "Again"))
        val sent = argumentCaptor<BroadcastRequest>()
        verify(api, org.mockito.kotlin.times(2)).sendBroadcast(any(), any(), sent.capture())
        assertEquals(BroadcastRequest("Fresh rusk", "In the shop now"), sent.firstValue)
    }

    @Test
    fun `transition sends reason and surfaces server rejection`() = runTest {
        signIn()
        val body = """{"error":"INVALID_TRANSITION","message":"Invalid status transition"}"""
            .toResponseBody("application/json".toMediaType())
        whenever(api.transitionOrder(any(), any(), any(), any()))
            .thenReturn(Response.error(400, body))

        val result = repository.transitionOrder("order-1", "cancelled", "  out of stock  ")

        assertTrue(result is ManagerResult.Failure)
        assertEquals("Invalid status transition", (result as ManagerResult.Failure).message)
        val captor = argumentCaptor<TransitionOrderRequest>()
        verify(api).transitionOrder(any(), any(), any(), captor.capture())
        assertEquals("out of stock", captor.firstValue.p_reason)
    }

    @Test
    fun `assign sends selected rider`() = runTest {
        signIn()
        whenever(api.assignOrder(any(), any(), any(), any()))
            .thenReturn(Response.success(ManagerActionResponse(success = true)))

        val result = repository.assignOrder("order-1", "rider-1")

        assertEquals(ManagerResult.Success(Unit), result)
        val captor = argumentCaptor<AssignOrderRequest>()
        verify(api).assignOrder(any(), any(), any(), captor.capture())
        assertEquals("rider-1", captor.firstValue.p_delivery_user_id)
    }

    @Test
    fun `adjust stock returns the new level`() = runTest {
        signIn()
        whenever(api.adjustStock(any(), any(), any(), any()))
            .thenReturn(Response.success(AdjustStockResponse(success = true, new_stock = 12)))

        val result = repository.adjustStock("product-1", 10, "manual_adjustment", "delivery")

        assertTrue(result is ManagerResult.Success)
        assertEquals(12L, (result as ManagerResult.Success).value)
        val captor = argumentCaptor<AdjustStockRequest>()
        verify(api).adjustStock(any(), any(), any(), captor.capture())
        assertEquals(10, captor.firstValue.p_delta_qty)
        assertEquals("delivery", captor.firstValue.p_note)
    }

    @Test
    fun `update price sends exact paise and MRP`() = runTest {
        signIn()
        whenever(api.updateProductPrice(any(), any(), any(), any()))
            .thenReturn(Response.success(JsonObject(emptyMap())))

        val result = repository.updateProductPrice("product-1", 47500, 49500)

        assertTrue(result is ManagerResult.Success)
        val captor = argumentCaptor<UpdateProductPriceRpcRequest>()
        verify(api).updateProductPrice(any(), any(), any(), captor.capture())
        assertEquals("product-1", captor.firstValue.p_product_id)
        assertEquals(47500L, captor.firstValue.p_price_paise)
        assertEquals(49500L, captor.firstValue.p_mrp_paise)
    }

    @Test
    fun `clearing MRP sends null rather than zero`() = runTest {
        signIn()
        whenever(api.updateProductPrice(any(), any(), any(), any()))
            .thenReturn(Response.success(JsonObject(emptyMap())))

        repository.updateProductPrice("product-1", 47500, null)

        val captor = argumentCaptor<UpdateProductPriceRpcRequest>()
        verify(api).updateProductPrice(any(), any(), any(), captor.capture())
        assertNull(captor.firstValue.p_mrp_paise)
    }

    @Test
    fun `expired session does not call the api`() = runTest {
        whenever(auth.authorizedToken()).thenReturn(null)

        val result = repository.loadOrders()

        assertTrue(result is ManagerResult.Failure)
        assertTrue((result as ManagerResult.Failure).message.contains("session expired"))
    }

    private suspend fun signIn() {
        whenever(auth.authorizedToken()).thenReturn("access")
    }
}
