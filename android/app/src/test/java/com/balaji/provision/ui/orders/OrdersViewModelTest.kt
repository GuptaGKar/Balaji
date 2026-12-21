package com.balaji.provision.ui.orders

import com.balaji.provision.data.auth.AuthRepository
import com.balaji.provision.data.auth.AuthSession
import com.balaji.provision.data.network.ModifyOrderItemsRequest
import com.balaji.provision.data.network.ModifyOrderItemsResponse
import com.balaji.provision.data.network.OrderItemResponse
import com.balaji.provision.data.network.OrderResponse
import com.balaji.provision.data.network.ProductResponse
import com.balaji.provision.data.network.SupabaseApi
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.setMain
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.ResponseBody.Companion.toResponseBody
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.mockito.kotlin.any
import org.mockito.kotlin.argumentCaptor
import org.mockito.kotlin.mock
import org.mockito.kotlin.never
import org.mockito.kotlin.times
import org.mockito.kotlin.verify
import org.mockito.kotlin.whenever
import retrofit2.Response

@OptIn(ExperimentalCoroutinesApi::class)
class OrdersViewModelTest {

    private val dispatcher = UnconfinedTestDispatcher()
    private val api: SupabaseApi = mock()
    private val auth: AuthRepository = mock()

    @Before
    fun setUp() {
        Dispatchers.setMain(dispatcher)
        whenever(auth.session).thenReturn(
            MutableStateFlow(
                AuthSession(
                    userId = "user-1",
                    accessToken = "access",
                    refreshToken = "refresh",
                    expiresAtMillis = Long.MAX_VALUE
                )
            )
        )
    }

    @After
    fun tearDown() {
        Dispatchers.resetMain()
    }

    private fun product(
        id: String,
        name: String = "Product $id",
        quantityType: String = "PACKED",
        pricePaise: Long = 1000,
        priceBasisQty: Long = 1,
        unitLabel: String = "pack",
        stepQty: Long = 1,
        minQty: Long = 1,
        maxQty: Long? = null,
        stockQty: Long = 10,
        active: Boolean = true,
        available: Boolean = true
    ) = ProductResponse(
        id = id,
        sku = "SKU-$id",
        name = name,
        quantity_type = quantityType,
        price_paise = pricePaise,
        price_basis_qty = priceBasisQty,
        unit_label = unitLabel,
        step_qty = stepQty,
        min_qty = minQty,
        max_qty = maxQty,
        stock_qty = stockQty,
        low_stock_threshold = 2,
        active = active,
        available = available
    )

    private fun pendingOrder(
        status: String = "pending_review",
        items: List<OrderItemResponse> = listOf(
            OrderItemResponse(
                name_snapshot = "Rice",
                qty_base = 500,
                line_total_paise = 5000,
                product_id = "p1",
                quantity_type_snapshot = "WEIGHTED",
                unit_label_snapshot = "g",
                price_basis_qty_snapshot = 1000,
                unit_price_paise = 10000
            ),
            OrderItemResponse(
                name_snapshot = "Free Gift",
                qty_base = 1,
                line_total_paise = 0,
                product_id = "pfree",
                quantity_type_snapshot = "PACKED",
                unit_label_snapshot = "pack",
                is_free_item = true
            )
        )
    ) = OrderResponse(
        id = "order-1",
        public_order_number = "BPS-1001",
        status = status,
        item_subtotal_paise = 40000,
        discount_paise = 4000,
        delivery_fee_paise = 0,
        tax_paise = 0,
        grand_total_paise = 36000,
        coupon_code = "SAVE10",
        created_at = "2026-12-17T10:00:00+00:00",
        order_items = items
    )

    private suspend fun createViewModel(
        orders: List<OrderResponse> = listOf(pendingOrder())
    ): OrdersViewModel {
        whenever(auth.authorizedToken()).thenReturn("access")
        whenever(api.getOrders(any(), any(), any(), any(), any(), any()))
            .thenReturn(Response.success(orders))
        return OrdersViewModel(api, auth)
    }

    @Test
    fun `fetchOrders maps coupon, discount, free item and editability`() = runTest(dispatcher) {
        val viewModel = createViewModel()
        advanceUntilIdle()

        val order = viewModel.orders.value.single()
        assertEquals("SAVE10", order.couponCode)
        assertEquals(4000L, order.discountPaise)
        assertTrue(order.canEdit)
        assertTrue(order.canCancel)
        assertEquals(2, order.items.size)
        assertEquals("p1", order.items[0].productId)
        assertEquals(10000L, order.items[0].unitPricePaise)
        assertEquals(1000L, order.items[0].priceBasisQty)
        assertTrue(order.items[1].isFreeItem)
    }

    @Test
    fun `accepted orders are not editable`() = runTest(dispatcher) {
        val viewModel = createViewModel(listOf(pendingOrder(status = "accepted")))
        advanceUntilIdle()

        val order = viewModel.orders.value.single()
        assertFalse(order.canEdit)

        viewModel.startEditing(order)
        advanceUntilIdle()

        assertNull(viewModel.editState.value)
    }

    @Test
    fun `startEditing loads product rules and lists missing and legacy items as unavailable`() =
        runTest(dispatcher) {
            val order = pendingOrder(
                items = listOf(
                    OrderItemResponse(
                        name_snapshot = "Rice",
                        qty_base = 500,
                        line_total_paise = 5000,
                        product_id = "p1",
                        quantity_type_snapshot = "WEIGHTED"
                    ),
                    OrderItemResponse(
                        name_snapshot = "Old Chips",
                        qty_base = 2,
                        line_total_paise = 4000,
                        product_id = "p2",
                        quantity_type_snapshot = "PACKED"
                    ),
                    OrderItemResponse(
                        name_snapshot = "Deleted Product",
                        qty_base = 1,
                        line_total_paise = 1000
                    )
                )
            )
            val viewModel = createViewModel(listOf(order))
            advanceUntilIdle()
            whenever(api.getProductRulesByIds(any(), any(), any(), any())).thenReturn(
                Response.success(
                    listOf(
                        product(
                            id = "p1",
                            name = "Rice",
                            quantityType = "WEIGHTED",
                            pricePaise = 10000,
                            priceBasisQty = 1000,
                            unitLabel = "kg",
                            stepQty = 100,
                            minQty = 100,
                            stockQty = 300
                        )
                    )
                )
            )

            viewModel.startEditing(viewModel.orders.value.single())
            advanceUntilIdle()

            val state = viewModel.editState.value
            assertNotNull(state)
            assertEquals("order-1", state?.orderId)
            assertEquals(mapOf("p1" to 500L), state?.quantities)
            assertTrue(state?.products?.containsKey("p1") == true)
            assertEquals(
                listOf("Deleted Product", "Old Chips"),
                state?.unavailableItems?.map { it.name }
            )
            assertFalse(state!!.isLoadingProducts)
            assertNull(state.productsError)
        }

    @Test
    fun `edit quantities respect step, minimum, cap and reserved stock`() = runTest(dispatcher) {
        val viewModel = createViewModel()
        advanceUntilIdle()
        whenever(api.getProductRulesByIds(any(), any(), any(), any())).thenReturn(
            Response.success(
                listOf(
                    product(
                        id = "p1",
                        name = "Rice",
                        quantityType = "WEIGHTED",
                        pricePaise = 10000,
                        priceBasisQty = 1000,
                        unitLabel = "kg",
                        stepQty = 100,
                        minQty = 100,
                        maxQty = 2000,
                        stockQty = 300
                    )
                )
            )
        )
        viewModel.startEditing(viewModel.orders.value.single())
        advanceUntilIdle()

        // Shelf stock 300 + this order's 500 = 800 max; step 100.
        viewModel.incrementEditItem("p1")
        assertEquals(600L, viewModel.editState.value?.quantities?.get("p1"))
        viewModel.incrementEditItem("p1")
        assertEquals(700L, viewModel.editState.value?.quantities?.get("p1"))
        viewModel.incrementEditItem("p1")
        assertEquals(800L, viewModel.editState.value?.quantities?.get("p1"))
        assertFalse(viewModel.editState.value!!.canIncrement("p1"))

        viewModel.incrementEditItem("p1")
        assertEquals(800L, viewModel.editState.value?.quantities?.get("p1"))

        repeat(7) { viewModel.decrementEditItem("p1") }
        assertEquals(100L, viewModel.editState.value?.quantities?.get("p1"))
        assertFalse(viewModel.editState.value!!.canDecrement("p1"))
    }

    @Test
    fun `packed items respect the maximum order quantity`() = runTest(dispatcher) {
        val order = pendingOrder(
            items = listOf(
                OrderItemResponse(
                    name_snapshot = "Soap",
                    qty_base = 2,
                    line_total_paise = 2000,
                    product_id = "p2",
                    quantity_type_snapshot = "PACKED"
                )
            )
        )
        val viewModel = createViewModel(listOf(order))
        advanceUntilIdle()
        whenever(api.getProductRulesByIds(any(), any(), any(), any())).thenReturn(
            Response.success(
                listOf(
                    product(id = "p2", name = "Soap", minQty = 1, maxQty = 3, stockQty = 10)
                )
            )
        )
        viewModel.startEditing(viewModel.orders.value.single())
        advanceUntilIdle()

        viewModel.incrementEditItem("p2")
        assertEquals(3L, viewModel.editState.value?.quantities?.get("p2"))
        assertFalse(viewModel.editState.value!!.canIncrement("p2"))
        viewModel.decrementEditItem("p2")
        viewModel.decrementEditItem("p2")
        assertEquals(1L, viewModel.editState.value?.quantities?.get("p2"))
        assertFalse(viewModel.editState.value!!.canDecrement("p2"))
    }

    @Test
    fun `catalogue filters unavailable products and adds at the minimum quantity`() =
        runTest(dispatcher) {
            val viewModel = createViewModel()
            advanceUntilIdle()
            whenever(api.getProductRulesByIds(any(), any(), any(), any())).thenReturn(
                Response.success(listOf(product(id = "p1", name = "Rice", minQty = 1, stockQty = 10)))
            )
            whenever(api.getEditableOrderProducts(any(), any(), any(), any(), any(), any()))
                .thenReturn(
                    Response.success(
                        listOf(
                            product(id = "p4", name = "Tea", minQty = 2, stockQty = 4),
                            product(id = "p5", name = "Inactive", active = false),
                            product(id = "p6", name = "Out of stock", stockQty = 0),
                            product(id = "p7", name = "Hidden", available = false)
                        )
                    )
                )
            viewModel.startEditing(viewModel.orders.value.single())
            advanceUntilIdle()

            viewModel.loadEditCatalogue()
            advanceUntilIdle()

            val state = viewModel.editState.value!!
            assertTrue(state.hasCatalogue)
            assertEquals(listOf("p4"), state.catalogue.map { it.id })
            assertFalse(state.isCatalogueLoading)

            viewModel.addEditItem("p5")
            viewModel.addEditItem("p6")
            assertEquals(setOf("p1"), viewModel.editState.value!!.quantities.keys)
            viewModel.addEditItem("p4")
            assertEquals(mapOf("p1" to 500L, "p4" to 2L), viewModel.editState.value!!.quantities)
        }

    @Test
    fun `load catalogue failure exposes a retryable error`() = runTest(dispatcher) {
        val viewModel = createViewModel()
        advanceUntilIdle()
        whenever(api.getProductRulesByIds(any(), any(), any(), any())).thenReturn(
            Response.success(listOf(product(id = "p1", name = "Rice")))
        )
        whenever(api.getEditableOrderProducts(any(), any(), any(), any(), any(), any()))
            .thenReturn(
                Response.error(
                    500,
                    """{"message":"Catalogue unavailable"}"""
                        .toResponseBody("application/json".toMediaType())
                )
            )
        viewModel.startEditing(viewModel.orders.value.single())
        advanceUntilIdle()

        viewModel.loadEditCatalogue()
        advanceUntilIdle()

        val state = viewModel.editState.value!!
        assertFalse(state.isCatalogueLoading)
        assertFalse(state.hasCatalogue)
        assertEquals("Catalogue unavailable", state.catalogueError)
    }

    @Test
    fun `saving sends modified items without a coupon field and refreshes orders`() =
        runTest(dispatcher) {
            val viewModel = createViewModel()
            advanceUntilIdle()
            whenever(api.getProductRulesByIds(any(), any(), any(), any())).thenReturn(
                Response.success(listOf(product(id = "p1", name = "Rice", minQty = 1, stockQty = 10)))
            )
            whenever(api.getEditableOrderProducts(any(), any(), any(), any(), any(), any()))
                .thenReturn(
                    Response.success(
                        listOf(product(id = "p4", name = "Tea", minQty = 2, stockQty = 4))
                    )
                )
            val captor = argumentCaptor<ModifyOrderItemsRequest>()
            whenever(api.modifyOrderItems(any(), any(), any(), captor.capture())).thenReturn(
                Response.success(
                    ModifyOrderItemsResponse(
                        success = true,
                        order_id = "order-1",
                        coupon_code = null,
                        coupon_applied = false,
                        warning = "Coupon SAVE10 was removed because the updated order no longer qualifies."
                    )
                )
            )
            viewModel.startEditing(viewModel.orders.value.single())
            advanceUntilIdle()
            viewModel.loadEditCatalogue()
            advanceUntilIdle()
            viewModel.addEditItem("p4")

            viewModel.saveOrderEdit()
            advanceUntilIdle()

            val request = captor.firstValue
            assertEquals("order-1", request.p_order_id)
            assertEquals(
                listOf("p1" to 500L, "p4" to 2L),
                request.p_items.map { it.product_id to it.qty_base }
            )
            assertEquals("Modified by customer", request.p_reason)
            val encoded = Json.encodeToString(request)
            assertFalse(encoded.contains("p_coupon_code"))
            assertFalse(encoded.contains("p_free_item_product_id"))
            assertNull(viewModel.editState.value)
            assertTrue(viewModel.editFeedback.value!!.startsWith("Order updated."))
            assertTrue(viewModel.editFeedback.value!!.contains("Coupon SAVE10"))
            verify(api, times(2)).getOrders(any(), any(), any(), any(), any(), any())

            viewModel.consumeEditFeedback()
            assertNull(viewModel.editFeedback.value)
        }

    @Test
    fun `save failure keeps the editor open with the server message`() = runTest(dispatcher) {
        val viewModel = createViewModel()
        advanceUntilIdle()
        whenever(api.getProductRulesByIds(any(), any(), any(), any())).thenReturn(
            Response.success(listOf(product(id = "p1", name = "Rice", minQty = 1, stockQty = 10)))
        )
        whenever(api.modifyOrderItems(any(), any(), any(), any())).thenReturn(
            Response.success(
                ModifyOrderItemsResponse(
                    error = "ORDER_LOCKED",
                    message = "Order can no longer be edited."
                )
            )
        )
        viewModel.startEditing(viewModel.orders.value.single())
        advanceUntilIdle()

        viewModel.saveOrderEdit()
        advanceUntilIdle()

        val state = viewModel.editState.value
        assertNotNull(state)
        assertEquals("Order can no longer be edited.", state?.error)
        assertFalse(state!!.isSaving)
        assertNull(viewModel.editFeedback.value)
    }

    @Test
    fun `saving an empty item list is blocked locally`() = runTest(dispatcher) {
        val viewModel = createViewModel()
        advanceUntilIdle()
        whenever(api.getProductRulesByIds(any(), any(), any(), any())).thenReturn(
            Response.success(listOf(product(id = "p1", name = "Rice", minQty = 1, stockQty = 10)))
        )
        viewModel.startEditing(viewModel.orders.value.single())
        advanceUntilIdle()
        viewModel.removeEditItem("p1")

        viewModel.saveOrderEdit()
        advanceUntilIdle()

        assertEquals(
            "Keep at least one item in your order.",
            viewModel.editState.value?.error
        )
        verify(api, never()).modifyOrderItems(any(), any(), any(), any())
    }
}
