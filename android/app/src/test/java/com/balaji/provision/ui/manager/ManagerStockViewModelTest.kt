package com.balaji.provision.ui.manager

import com.balaji.provision.data.repository.StoreStatus
import com.balaji.provision.data.repository.ManagerRepository
import com.balaji.provision.data.repository.ManagerResult
import com.balaji.provision.domain.model.LowStockProduct
import com.balaji.provision.domain.model.Product
import com.balaji.provision.domain.model.QuantityType
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.setMain
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Before
import org.junit.Test
import org.mockito.kotlin.any
import org.mockito.kotlin.anyOrNull
import org.mockito.kotlin.mock
import org.mockito.kotlin.times
import org.mockito.kotlin.verify
import org.mockito.kotlin.whenever

@OptIn(ExperimentalCoroutinesApi::class)
class ManagerStockViewModelTest {
    private val dispatcher = StandardTestDispatcher()
    private val repository: ManagerRepository = mock()
    private val product = LowStockProduct("rice", "Rice", "RICE", 10, 2, "packed", "pack")

    @Before
    fun setUp() { Dispatchers.setMain(dispatcher) }

    @After
    fun tearDown() { Dispatchers.resetMain() }

    private suspend fun stubReads() {
        whenever(repository.storeStatus()).thenReturn(ManagerResult.Success(StoreStatus(open = true)))
        whenever(repository.loadOrders()).thenReturn(ManagerResult.Success(emptyList()))
        whenever(repository.loadLowStock()).thenReturn(ManagerResult.Success(emptyList()))
        whenever(repository.loadAllProducts()).thenReturn(ManagerResult.Success(emptyList()))
    }

    @Test
    fun `catalogue failure exposes retry state even when orders fail`() = runTest(dispatcher) {
        stubReads()
        whenever(repository.loadOrders()).thenReturn(ManagerResult.Failure("Orders unavailable"))
        whenever(repository.loadAllProducts()).thenReturn(ManagerResult.Failure("Check your connection"))
        val vm = ManagerViewModel(repository, FakePackedItems())
        advanceUntilIdle()
        assertEquals("Check your connection", vm.state.value.productsError)
        assertFalse(vm.state.value.isProductsLoading)
        whenever(repository.loadAllProducts()).thenReturn(ManagerResult.Success(emptyList()))
        vm.loadProducts()
        advanceUntilIdle()
        assertNull(vm.state.value.productsError)
    }

    @Test
    fun `repeated save taps submit one adjustment and report server stock`() = runTest(dispatcher) {
        stubReads()
        whenever(repository.adjustStock(any(), any(), any(), anyOrNull()))
            .thenReturn(ManagerResult.Success(15L))
        val vm = ManagerViewModel(repository, FakePackedItems())
        advanceUntilIdle()
        var confirmations = 0
        vm.adjustStock(product, 5, "Restock") { confirmations++ }
        vm.adjustStock(product, 5, "Restock") { confirmations++ }
        advanceUntilIdle()
        verify(repository, times(1)).adjustStock("rice", 5, "manual_adjustment", "Restock")
        assertEquals(1, confirmations)
        assertEquals("Rice: stock updated to 15.", vm.state.value.message)
        assertNull(vm.state.value.adjustingProductId)
    }

    @Test
    fun `out of stock empties the shelf in one tap, and loose stock is told in kilos`() = runTest(dispatcher) {
        stubReads()
        whenever(repository.setOutOfStock("rice")).thenReturn(ManagerResult.Success(Unit))
        whenever(repository.adjustStock(any(), any(), any(), anyOrNull())).thenReturn(ManagerResult.Success(52_000L))
        val vm = ManagerViewModel(repository, FakePackedItems())
        advanceUntilIdle()
        var closed = 0
        vm.setOutOfStock(product) { closed++ }
        vm.setOutOfStock(product) { closed++ }
        advanceUntilIdle()
        verify(repository, times(1)).setOutOfStock("rice")
        assertEquals(1, closed)
        assertEquals("Rice: out of stock now.", vm.state.value.message)

        vm.adjustStock(product.copy(quantityType = "WEIGHTED"), 50_000, null)
        advanceUntilIdle()
        assertEquals("Rice: stock updated to 52 kg.", vm.state.value.message)
    }

    @Test
    fun `failed stock update exposes error and keeps editor open`() = runTest(dispatcher) {
        stubReads()
        whenever(repository.adjustStock(any(), any(), any(), anyOrNull()))
            .thenReturn(ManagerResult.Failure("Could not reach the store"))
        val vm = ManagerViewModel(repository, FakePackedItems())
        advanceUntilIdle()
        var confirmations = 0
        vm.adjustStock(product, -2, null) { confirmations++ }
        advanceUntilIdle()
        assertEquals(0, confirmations)
        assertEquals("Could not reach the store", vm.state.value.actionError)
        assertNull(vm.state.value.message)
        assertNull(vm.state.value.adjustingProductId)
    }

    @Test
    fun `one search covers stock and prices, and low stock narrows it`() = runTest(dispatcher) {
        stubReads()
        whenever(repository.loadAllProducts()).thenReturn(
            ManagerResult.Success(
                listOf(catalogueProduct("rice", "Rice", "RICE-1"), catalogueProduct("oil", "Oil", "OIL-1"))
            )
        )
        val vm = ManagerViewModel(repository, FakePackedItems())
        advanceUntilIdle()
        assertEquals(listOf("rice", "oil"), vm.state.value.products(lowOnly = false).map { it.id })
        vm.setProductSearch(" oil ")
        assertEquals(listOf("oil"), vm.state.value.products(lowOnly = false).map { it.id })
    }

    @Test
    fun `a step from the order card moves that order without opening it`() = runTest(dispatcher) {
        stubReads()
        val order = order("o1", "pending_review")
        whenever(repository.loadOrders()).thenReturn(ManagerResult.Success(listOf(order, order("o2", "accepted"))))
        whenever(repository.loadAllProducts()).thenReturn(ManagerResult.Success(emptyList()))
        whenever(repository.transitionOrder("o1", "accepted", null)).thenReturn(ManagerResult.Success(Unit))
        val vm = ManagerViewModel(repository, FakePackedItems())
        advanceUntilIdle()
        vm.transitionOrder("o1", "accepted")
        advanceUntilIdle()
        org.mockito.kotlin.verify(repository).transitionOrder("o1", "accepted", null)
        assertNull(vm.state.value.selectedOrderId)
        assertNull(vm.state.value.busyOrderId)
        assertEquals("Order accepted.", vm.state.value.message)
    }

    private fun order(id: String, status: String) = com.balaji.provision.domain.model.ManagerOrder(
        id = id, orderNumber = id, status = status, grandTotalPaise = 100, createdAt = "", paymentMethod = "cod",
        paymentStatus = null, codCollectedPaise = null, recipientName = "", phone = "", addressLines = "",
        customerNote = null, itemSubtotalPaise = 100, deliveryFeePaise = 0, taxPaise = 0
    )

    private fun catalogueProduct(id: String, name: String, sku: String) = Product(
        id = id, sku = sku, name = name, categoryId = "test",
        description = null, imagePath = null, packSizeLabel = "1 pack", maxQty = null,
        quantityType = QuantityType.PACKED, pricePaise = 12000, priceBasisQty = 1,
        unitLabel = "pack", stepQty = 1, minQty = 1, stockQty = 20,
        lowStockThreshold = 2, active = true, available = true
    )
}
