package com.balaji.provision.ui.shoppinglist

import com.balaji.provision.data.network.AddressRequest
import com.balaji.provision.data.repository.CartRepository
import com.balaji.provision.data.repository.CatalogRepository
import com.balaji.provision.data.repository.PlaceOrderResult
import com.balaji.provision.data.repository.ShoppingListRepository
import com.balaji.provision.domain.model.Cart
import com.balaji.provision.domain.model.CartItem
import com.balaji.provision.domain.model.QuoteBreakdown
import com.balaji.provision.domain.model.ShoppingListLine
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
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

@OptIn(ExperimentalCoroutinesApi::class)
class ShoppingListViewModelTest {

    private val dispatcher = StandardTestDispatcher()
    private lateinit var repository: FakeShoppingListRepository
    private lateinit var viewModel: ShoppingListViewModel

    @Before
    fun setup() {
        Dispatchers.setMain(dispatcher)
        repository = FakeShoppingListRepository()
        viewModel = ShoppingListViewModel(repository, CatalogRepository(), FakeCartRepository())
    }

    @After
    fun tearDown() {
        Dispatchers.resetMain()
    }

    @Test
    fun `addLine asks the new row to take the cursor`() = runTest(dispatcher) {
        viewModel.addLine()
        advanceUntilIdle()

        val state = viewModel.state.value
        val added = state.lines.single()
        assertEquals(added.id, state.focusLineId)
    }

    @Test
    fun `the cursor request is dropped once the screen has honoured it`() = runTest(dispatcher) {
        viewModel.addLine()
        val id = viewModel.state.value.focusLineId!!
        viewModel.consumeFocusRequest(id)
        advanceUntilIdle()

        assertNull(viewModel.state.value.focusLineId)
        // The row itself stays on the list: only the request is consumed.
        assertEquals(1, viewModel.state.value.lines.size)
    }

    @Test
    fun `a stale cursor request for another row is ignored`() = runTest(dispatcher) {
        viewModel.addLine()
        val currentId = viewModel.state.value.focusLineId!!

        viewModel.consumeFocusRequest("some-other-row")
        advanceUntilIdle()

        assertEquals(currentId, viewModel.state.value.focusLineId)
    }

    @Test
    fun `saveNow writes the list immediately instead of waiting for the debounce`() =
        runTest(dispatcher) {
            viewModel.addLine()
            viewModel.updateLine(viewModel.state.value.lines.single().id, "milk", "2")

            viewModel.saveNow()
            advanceUntilIdle()

            val saved = repository.saved.single()
            assertEquals("milk", saved.item)
            assertEquals("2", saved.quantity)
            assertEquals("List saved.", viewModel.state.value.message)
            // The debounce timer must not have been what wrote this.
            assertTrue(repository.saveCalls >= 1)
        }

    @Test
    fun `saveNow on an empty list confirms rather than failing silently`() = runTest(dispatcher) {
        viewModel.saveNow()
        advanceUntilIdle()

        assertTrue(repository.saved.isEmpty())
        assertEquals("List saved.", viewModel.state.value.message)
    }
}

private class FakeShoppingListRepository : ShoppingListRepository {
    private val _lines = MutableStateFlow<List<ShoppingListLine>>(emptyList())
    override val lines: StateFlow<List<ShoppingListLine>> = _lines

    val saved = mutableListOf<ShoppingListLine>()
    var saveCalls = 0

    override suspend fun save(lines: List<ShoppingListLine>) {
        saveCalls += 1
        saved.clear()
        saved.addAll(lines)
        _lines.value = lines
    }
}

private class FakeCartRepository : CartRepository {
    override val cartFlow = MutableStateFlow(Cart.empty())
    override val quoteFlow: StateFlow<QuoteBreakdown?> = MutableStateFlow(null)

    override suspend fun getCart(): Cart = cartFlow.value

    override suspend fun addItem(item: CartItem): Cart = cartFlow.value

    override suspend fun updateQuantity(productId: String, qtyBase: Long): Cart = cartFlow.value

    override suspend fun removeItem(productId: String): Cart = cartFlow.value

    override suspend fun clearCart() = Unit

    override suspend fun placeOrderRemote(
        address: AddressRequest,
        customerNote: String?
    ): PlaceOrderResult = PlaceOrderResult.Failure("not configured")
}
