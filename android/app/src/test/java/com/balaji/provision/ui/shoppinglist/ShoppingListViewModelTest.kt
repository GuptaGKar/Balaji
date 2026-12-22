package com.balaji.provision.ui.shoppinglist

import com.balaji.provision.data.network.AddressRequest
import com.balaji.provision.data.repository.CartRepository
import com.balaji.provision.data.repository.CatalogRepository
import com.balaji.provision.data.repository.OrderedProducts
import com.balaji.provision.data.repository.PlaceOrderResult
import com.balaji.provision.data.repository.ShoppingListRepository
import com.balaji.provision.domain.model.Cart
import com.balaji.provision.domain.model.CartItem
import com.balaji.provision.domain.model.Product
import com.balaji.provision.domain.model.QuantityType
import com.balaji.provision.domain.model.QuoteBreakdown
import com.balaji.provision.domain.model.SavedShoppingList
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
import org.mockito.kotlin.doReturn
import org.mockito.kotlin.mock

@OptIn(ExperimentalCoroutinesApi::class)
class ShoppingListViewModelTest {

    private val dispatcher = StandardTestDispatcher()
    private lateinit var repository: FakeShoppingListRepository
    private lateinit var catalogue: CatalogRepository
    private lateinit var cart: FakeCartRepository
    private lateinit var viewModel: ShoppingListViewModel

    @Before
    fun setup() {
        Dispatchers.setMain(dispatcher)
        repository = FakeShoppingListRepository()
        catalogue = CatalogRepository()
        cart = FakeCartRepository()
        val history = mock<OrderedProducts> { onBlocking { ids() } doReturn listOf("p2", "gone", "p3", "p1") }
        viewModel = ShoppingListViewModel(repository, catalogue, cart, history)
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

    private fun product(id: String, name: String) = Product(
        id = id, sku = id, name = name, description = null, categoryId = "c", imagePath = null,
        quantityType = QuantityType.PACKED, pricePaise = 1000, priceBasisQty = 1, unitLabel = "pack",
        packSizeLabel = null, stepQty = 1, minQty = 1, maxQty = null, stockQty = 10,
        lowStockThreshold = 1, active = true, available = true
    )

    private fun stock(vararg products: Product) {
        catalogue.liveProducts = products.toList()
    }

    private val lines get() = viewModel.state.value.lines

    @Test
    fun `a pasted list adds every item and is saved`() = runTest(dispatcher) {
        stock(product("p1", "Chini"), product("p2", "Atta"))
        viewModel.addText("chini 2, atta 1, cement")
        advanceUntilIdle()

        assertEquals(listOf("chini", "atta", "cement"), lines.map { it.item })
        assertEquals(2, viewModel.state.value.addableCount)
        assertEquals(3, repository.saved.size)
    }

    @Test
    fun `adding to the basket ticks lines off and keeps them for next month`() = runTest(dispatcher) {
        stock(product("p1", "Chini"))
        viewModel.addText("chini 2, cement")
        advanceUntilIdle()
        viewModel.addMatchedToCart()
        advanceUntilIdle()

        assertEquals(listOf(true, false), lines.map { it.done })
        assertTrue("cement does not stand in the way", viewModel.state.value.canStartAgain)
        assertEquals(listOf(CartItem("p1", 2)), cart.added)

        viewModel.addMatchedToCart()
        advanceUntilIdle()
        assertEquals("a second tap adds nothing", 1, cart.added.size)

        viewModel.startAgain()
        advanceUntilIdle()
        assertEquals(1, viewModel.state.value.addableCount)
    }

    @Test
    fun `a chosen product stays until the item is rewritten`() = runTest(dispatcher) {
        stock(product("p1", "Chini Loose"), product("p2", "Chini Madhur"))
        viewModel.addText("chini")
        advanceUntilIdle()
        val id = lines.single().id
        viewModel.chooseProduct(id, product("p2", "Chini Madhur"))
        viewModel.updateLine(id, "chini", "3")
        advanceUntilIdle()
        assertEquals("p2", viewModel.state.value.matches.single().product?.id)

        viewModel.updateLine(id, "chini l", "3")
        assertNull(lines.single().productId)
    }

    @Test
    fun `clearing the list can be undone`() = runTest(dispatcher) {
        viewModel.addText("chini, atta")
        viewModel.clearList()
        assertTrue(lines.isEmpty())
        viewModel.undoRemoval()
        assertEquals(listOf("chini", "atta"), lines.map { it.item })
    }

    @Test
    fun `a saved list comes back without repeating items`() = runTest(dispatcher) {
        viewModel.addText("chini 2, atta 1")
        viewModel.saveAs("Monthly ration")
        advanceUntilIdle()
        viewModel.removeLine(lines.first { it.item == "chini" }.id)
        viewModel.useSaved(viewModel.state.value.savedLists.single())
        assertEquals(listOf("atta", "chini"), lines.map { it.item })

        viewModel.saveAs("monthly RATION")
        advanceUntilIdle()
        assertEquals("the same name replaces it", 1, viewModel.state.value.savedLists.size)
    }

    @Test
    fun `earlier purchases are suggested until they are on the list`() = runTest(dispatcher) {
        stock(product("p1", "Chini"), product("p2", "Atta"), product("p3", "Tel").copy(stockQty = 0))
        advanceUntilIdle()
        assertEquals(listOf("p2", "p1"), viewModel.state.value.suggestions.map { it.id })

        viewModel.addSuggestion(viewModel.state.value.suggestions.first())
        advanceUntilIdle()
        assertEquals(listOf("p1"), viewModel.state.value.suggestions.map { it.id })
        assertEquals("p2", viewModel.state.value.matches.single().product?.id)
    }
}

private class FakeShoppingListRepository : ShoppingListRepository {
    private val _lines = MutableStateFlow<List<ShoppingListLine>>(emptyList())
    override val lines: StateFlow<List<ShoppingListLine>> = _lines

    val saved = mutableListOf<ShoppingListLine>()
    var saveCalls = 0

    override val savedLists = MutableStateFlow<List<SavedShoppingList>>(emptyList())
    override suspend fun saveLists(lists: List<SavedShoppingList>) {
        savedLists.value = lists
    }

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

    val added = mutableListOf<CartItem>()

    override suspend fun addItem(item: CartItem): Cart {
        added += item
        return cartFlow.value
    }

    override suspend fun updateQuantity(productId: String, qtyBase: Long): Cart = cartFlow.value

    override suspend fun removeItem(productId: String): Cart = cartFlow.value

    override suspend fun clearCart() = Unit

    override suspend fun placeOrderRemote(
        address: AddressRequest,
        customerNote: String?
    ): PlaceOrderResult = PlaceOrderResult.Failure("not configured")
}
