package com.balaji.provision.ui.manager

import com.balaji.provision.data.repository.ManagerRepository
import com.balaji.provision.data.repository.ManagerResult
import com.balaji.provision.data.repository.PackedItemsStore
import com.balaji.provision.data.repository.ChangeItemOutcome
import com.balaji.provision.data.repository.StoreStatus
import com.balaji.provision.domain.model.Announcement
import com.balaji.provision.domain.model.Announcements
import com.balaji.provision.domain.model.ManagerOrder
import com.balaji.provision.domain.model.ManagerOrderLine
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.setMain
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.mockito.kotlin.any
import org.mockito.kotlin.mock
import org.mockito.kotlin.never
import org.mockito.kotlin.times
import org.mockito.kotlin.verify
import org.mockito.kotlin.whenever

/** Ticks in memory, with the order they belong to. */
internal class FakePackedItems(vararg ticked: Pair<String, String>) : PackedItemsStore {
    private val byItem = ticked.associate { (order, item) -> item to order }.toMutableMap()
    override val packed = MutableStateFlow(byItem.keys.toSet())
    override suspend fun setPacked(orderId: String, itemId: String, packed: Boolean) {
        if (packed) byItem[itemId] = orderId else byItem.remove(itemId)
        this.packed.update { byItem.keys.toSet() }
    }
    override suspend fun keepOnly(orderIds: Set<String>) {
        byItem.values.retainAll(orderIds)
        packed.update { byItem.keys.toSet() }
    }
}

@OptIn(ExperimentalCoroutinesApi::class)
class PackingViewModelTest {
    private val dispatcher = StandardTestDispatcher()
    private val repository: ManagerRepository = mock()
    private val rusk = ManagerOrderLine("rusk", "Rusk", "2 x pack", 100, 200, removed = false, removedReason = null, qtyBase = 2)
    private val gone = rusk.copy(id = "gone", removed = true)
    private val tea = rusk.copy(id = "tea", name = "Tea", qtyBase = 1)

    @Before
    fun setUp() { Dispatchers.setMain(dispatcher) }

    @After
    fun tearDown() { Dispatchers.resetMain() }

    private suspend fun open(status: String, store: PackedItemsStore = FakePackedItems()): ManagerViewModel {
        whenever(repository.storeStatus()).thenReturn(ManagerResult.Success(StoreStatus(open = true)))
        whenever(repository.loadLowStock()).thenReturn(ManagerResult.Success(emptyList()))
        whenever(repository.loadAllProducts()).thenReturn(ManagerResult.Success(emptyList()))
        whenever(repository.loadOrders()).thenReturn(
            ManagerResult.Success(listOf(order("o1", status), order("done", "delivered")))
        )
        whenever(repository.loadOrderItems("o1")).thenReturn(ManagerResult.Success(listOf(rusk, gone, tea)))
        return ManagerViewModel(repository, store)
    }

    @Test
    fun `ticks count only what goes in the bag and can be taken back`() = runTest(dispatcher) {
        val vm = open("preparing")
        advanceUntilIdle()
        vm.openOrder("o1")
        advanceUntilIdle()
        vm.setPacked(rusk, true)
        advanceUntilIdle()
        assertEquals(1, vm.state.value.packedCount)
        assertEquals(listOf("rusk", "tea"), vm.state.value.itemsToPack.map { it.id })
        vm.setPacked(rusk, false)
        advanceUntilIdle()
        assertEquals(0, vm.state.value.packedCount)
    }

    @Test
    fun `ticks outlive a restart, and are forgotten once the order is packed`() = runTest(dispatcher) {
        val store = FakePackedItems("o1" to "rusk", "done" to "old")
        val vm = open("accepted", store)
        advanceUntilIdle()
        assertEquals(setOf("rusk"), vm.state.value.packedItemIds)
    }

    @Test
    fun `ticks are kept while the orders cannot be loaded`() = runTest(dispatcher) {
        val store = FakePackedItems("o1" to "rusk")
        open("accepted", store)
        whenever(repository.loadOrders()).thenReturn(ManagerResult.Failure("No internet"))
        advanceUntilIdle()
        assertEquals(setOf("rusk"), store.packed.value)
    }

    @Test
    fun `a change is sent once, with its reason, and only when it is less than ordered`() = runTest(dispatcher) {
        val vm = open("preparing")
        advanceUntilIdle()
        vm.openOrder("o1")
        advanceUntilIdle()
        whenever(repository.reduceOrderItem(any(), any(), any(), any(), any()))
            .thenReturn(ManagerResult.Success(ChangeItemOutcome(false, false, 13000)))

        val change = ItemChange(newQtyBase = 1, reason = "Damaged", outOfStock = true)
        vm.changeItem(rusk, change)
        vm.changeItem(rusk, change)
        advanceUntilIdle()
        verify(repository, times(1)).reduceOrderItem("o1", "rusk", 1, "Damaged", true)
        assertEquals("Order updated. New total: ₹130.00\nThe item is out of stock now.", vm.state.value.message)

        vm.changeItem(rusk, change.copy(newQtyBase = 2))
        vm.changeItem(rusk, change.copy(newQtyBase = -1))
        advanceUntilIdle()
        verify(repository, times(1)).reduceOrderItem(any(), any(), any(), any(), any())
    }

    @Test
    fun `a notification goes out once, and is kept on screen when it fails`() = runTest(dispatcher) {
        whenever(repository.loadAnnouncements()).thenReturn(
            ManagerResult.Success(Announcements(7, listOf(Announcement("1", "Old", "Old", 5, "", "sent"))))
        )
        whenever(repository.sendAnnouncement(any(), any()))
            .thenReturn(ManagerResult.Failure("No internet"), ManagerResult.Success(7))
        val vm = AnnouncementsViewModel(repository)
        vm.send()
        advanceUntilIdle()
        verify(repository, never()).sendAnnouncement(any(), any())

        vm.setTitle("x".repeat(100))
        vm.setTitle("Fresh rusk")
        vm.setBody("In the shop now")
        vm.send()
        advanceUntilIdle()
        assertEquals("No internet", vm.state.value.sendError)
        assertEquals("Fresh rusk", vm.state.value.title)

        vm.send()
        vm.send()
        advanceUntilIdle()
        verify(repository, times(2)).sendAnnouncement("Fresh rusk", "In the shop now")
        assertEquals(7, vm.state.value.sentTo)
        assertEquals("", vm.state.value.title)
        assertNull(vm.state.value.sendError)
        assertTrue(vm.state.value.sent.isNotEmpty())
    }

    private fun order(id: String, status: String) = ManagerOrder(
        id = id, orderNumber = id, status = status, grandTotalPaise = 100, createdAt = "", paymentMethod = "cod",
        paymentStatus = null, codCollectedPaise = null, recipientName = "", phone = "", addressLines = "",
        customerNote = null, itemSubtotalPaise = 100, deliveryFeePaise = 0, taxPaise = 0
    )
}
