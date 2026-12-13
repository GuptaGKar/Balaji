package com.balaji.provision.ui.swipe

import com.balaji.provision.data.network.AddressRequest
import com.balaji.provision.data.repository.CartRepository
import com.balaji.provision.data.repository.CatalogRepository
import com.balaji.provision.data.repository.CatalogueResult
import com.balaji.provision.data.repository.CatalogueSource
import com.balaji.provision.data.repository.PlaceOrderResult
import com.balaji.provision.domain.model.Cart
import com.balaji.provision.domain.model.CartItem
import com.balaji.provision.domain.model.Product
import com.balaji.provision.domain.model.QuantityType
import com.balaji.provision.domain.model.QuoteBreakdown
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
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test

/**
 * Swipe to Shop behaviour against the real cart contract.
 *
 * The fake cart merges the way [CartRepository] does (an add increments an existing line), so
 * "one swipe is one add" and "an undo restores what was there" are asserted against the same
 * arithmetic the app uses, not against a convenient re-implementation.
 */
@OptIn(ExperimentalCoroutinesApi::class)
class SwipeShopViewModelTest {

    private val dispatcher = StandardTestDispatcher()
    private lateinit var catalogue: FakeCatalogueSource
    private lateinit var cart: FakeCartRepository

    @Before
    fun setup() {
        Dispatchers.setMain(dispatcher)
        cart = FakeCartRepository()
    }

    @After
    fun tearDown() {
        Dispatchers.resetMain()
    }

    private fun viewModel(products: List<Product>) : SwipeShopViewModel {
        catalogue = FakeCatalogueSource(products)
        return SwipeShopViewModel(catalogue, cart, CatalogRepository())
    }

    // ---- requirement: a RIGHT swipe adds exactly one intended item -------------------------

    @Test
    fun `right swipe adds exactly one line with the shown quantity`() = runTest(dispatcher) {
        val model = viewModel(listOf(packed("p1", name = "Amul Milk")))
        advanceUntilIdle()

        model.onAdd()
        advanceUntilIdle()

        assertEquals(listOf(CartItem("p1", 1L)), cart.cartFlow.value.items)
        assertEquals(1, cart.addCalls)
    }

    // ---- requirement: a LEFT swipe does not modify the basket -------------------------------

    @Test
    fun `left swipe advances without touching the basket`() = runTest(dispatcher) {
        val model = viewModel(listOf(packed("p1"), packed("p2")))
        advanceUntilIdle()

        model.onSkip()
        advanceUntilIdle()

        assertTrue(cart.cartFlow.value.items.isEmpty())
        assertEquals(0, cart.addCalls)
        assertEquals(2, model.state.value.position)
    }

    // ---- requirement: quantity selection works ----------------------------------------------

    @Test
    fun `the chosen quantity is what gets added`() = runTest(dispatcher) {
        val model = viewModel(listOf(packed("p1", stockQty = 10)))
        advanceUntilIdle()

        model.increaseQuantity()
        model.increaseQuantity()
        advanceUntilIdle()
        assertEquals(3L, model.state.value.quantityBase)

        model.onAdd()
        advanceUntilIdle()

        assertEquals(listOf(CartItem("p1", 3L)), cart.cartFlow.value.items)
    }

    // ---- requirement: pack variants are preserved -------------------------------------------

    @Test
    fun `choosing a pack adds that pack and not the family default`() = runTest(dispatcher) {
        val small = packed("p-small", name = "Amul Milk", variantGroupId = "g-milk", variantLabel = "500 ml", stockQty = 5)
        val large = packed("p-large", name = "Amul Milk", variantGroupId = "g-milk", variantLabel = "1 L", stockQty = 5)
        val model = viewModel(listOf(small, large))
        advanceUntilIdle()

        model.selectPack("p-large")
        advanceUntilIdle()
        assertEquals("p-large", model.state.value.variant?.id)

        model.onAdd()
        advanceUntilIdle()

        assertEquals(listOf(CartItem("p-large", 1L)), cart.cartFlow.value.items)
        assertNull(cart.cartFlow.value.items.firstOrNull { it.productId == "p-small" })
    }

    // ---- requirement: weighted increments are respected --------------------------------------

    @Test
    fun `a weighted product is added in grams at its configured step`() = runTest(dispatcher) {
        val loose = weighted("w1", minQty = 250, stepQty = 250, stockQty = 5000)
        val model = viewModel(listOf(loose))
        advanceUntilIdle()

        assertEquals(250L, model.state.value.quantityBase)
        model.increaseQuantity()
        advanceUntilIdle()
        assertEquals(500L, model.state.value.quantityBase)

        model.onAdd()
        advanceUntilIdle()

        assertEquals(listOf(CartItem("w1", 500L)), cart.cartFlow.value.items)
    }

    @Test
    fun `an exact weight from the dialog is honoured within the product's limits`() = runTest(dispatcher) {
        val loose = weighted("w1", minQty = 250, stepQty = 250, stockQty = 5000)
        val model = viewModel(listOf(loose))
        advanceUntilIdle()

        model.confirmWeightedGrams(1500L)
        advanceUntilIdle()
        assertEquals(1500L, model.state.value.quantityBase)

        // Below the minimum is raised to the minimum, above stock is capped at stock.
        model.confirmWeightedGrams(100L)
        assertEquals(250L, model.state.value.quantityBase)
        model.confirmWeightedGrams(999_999L)
        assertEquals(5000L, model.state.value.quantityBase)
    }

    // ---- requirement: existing basket quantities are incremented ----------------------------

    @Test
    fun `adding a product already in the basket increases its quantity`() = runTest(dispatcher) {
        cart.cartFlow.value = Cart(listOf(CartItem("p1", 2L)))
        val model = viewModel(listOf(packed("p1")))
        advanceUntilIdle()

        assertEquals(2L, model.state.value.basketQtyBase)

        model.onAdd()
        advanceUntilIdle()

        assertEquals(listOf(CartItem("p1", 3L)), cart.cartFlow.value.items)
    }

    // ---- requirement: undo does not remove unrelated changes ---------------------------------

    @Test
    fun `undo removes the added line and leaves other lines alone`() = runTest(dispatcher) {
        cart.cartFlow.value = Cart(listOf(CartItem("unrelated", 5L)))
        val model = viewModel(listOf(packed("p1")))
        advanceUntilIdle()

        model.onAdd()
        advanceUntilIdle()
        assertEquals(2, cart.cartFlow.value.items.size)

        model.undo()
        advanceUntilIdle()

        assertEquals(listOf(CartItem("unrelated", 5L)), cart.cartFlow.value.items)
        assertEquals(1, model.state.value.position)
    }

    @Test
    fun `undo of an add restores the quantity the line held before`() = runTest(dispatcher) {
        cart.cartFlow.value = Cart(listOf(CartItem("p1", 4L)))
        val model = viewModel(listOf(packed("p1")))
        advanceUntilIdle()

        model.onAdd()
        advanceUntilIdle()
        assertEquals(5L, cart.cartFlow.value.items.first().qtyBase)

        model.undo()
        advanceUntilIdle()

        assertEquals(listOf(CartItem("p1", 4L)), cart.cartFlow.value.items)
    }

    @Test
    fun `undo of a skip only goes back a card`() = runTest(dispatcher) {
        val model = viewModel(listOf(packed("p1"), packed("p2")))
        advanceUntilIdle()

        model.onSkip()
        advanceUntilIdle()
        assertEquals(2, model.state.value.position)

        model.undo()
        advanceUntilIdle()

        assertEquals(1, model.state.value.position)
        assertEquals("p1", model.state.value.variant?.id)
        assertTrue(cart.cartFlow.value.items.isEmpty())
    }

    // ---- requirement: out-of-stock products cannot be added ----------------------------------

    @Test
    fun `a family whose default pack is switched off opens on a pack that can be bought`() = runTest(dispatcher) {
        // toVariantGroups() picks its default by stock alone, so an unavailable pack can be the
        // default. The card must not open on something that cannot be added.
        val switchedOff = packed(
            "p-off", name = "Amul Milk", variantGroupId = "g-milk", variantLabel = "500 ml", stockQty = 5
        ).copy(available = false)
        val buyable = packed(
            "p-on", name = "Amul Milk", variantGroupId = "g-milk", variantLabel = "1 L", stockQty = 5
        )
        val model = viewModel(listOf(switchedOff, buyable))
        advanceUntilIdle()

        assertEquals("p-on", model.state.value.variant?.id)
        assertEquals(true, model.state.value.canAdd)
    }

    @Test
    fun `an out of stock pack is refused and nothing reaches the basket`() = runTest(dispatcher) {        val buyable = packed("p1", variantGroupId = "g1", variantLabel = "500 ml", stockQty = 5)
        val soldOut = packed("p2", variantGroupId = "g1", variantLabel = "1 L", stockQty = 0)
        val model = viewModel(listOf(buyable, soldOut))
        advanceUntilIdle()

        model.selectPack("p2")
        advanceUntilIdle()
        assertEquals(false, model.state.value.canAdd)

        model.onAdd()
        advanceUntilIdle()

        assertTrue(cart.cartFlow.value.items.isEmpty())
        assertEquals(0, cart.addCalls)
        assertNotNull(model.state.value.notice)
    }

    // ---- requirement: rapid gestures do not cause duplicate additions ------------------------

    @Test
    fun `two gestures in the same frame still produce one add`() = runTest(dispatcher) {
        val model = viewModel(listOf(packed("p1"), packed("p2")))
        advanceUntilIdle()

        // No advanceUntilIdle between them: this is a double-tap or a duplicated gesture callback.
        model.onAdd()
        model.onAdd()
        advanceUntilIdle()

        assertEquals(listOf(CartItem("p1", 1L)), cart.cartFlow.value.items)
        assertEquals(1, cart.addCalls)
    }

    @Test
    fun `a swipe arriving while the first is committing is ignored`() = runTest(dispatcher) {
        val model = viewModel(listOf(packed("p1"), packed("p2")))
        advanceUntilIdle()

        model.onAdd()
        // The write is still in flight here; a skip must not advance the deck past the add.
        model.onSkip()
        advanceUntilIdle()

        assertEquals(1, cart.addCalls)
        assertEquals(2, model.state.value.position)
        assertEquals("p2", model.state.value.variant?.id)
    }

    // ---- requirement: a network failure does not create wrong basket state -------------------

    @Test
    fun `a failed add is rolled back and the card stays put`() = runTest(dispatcher) {
        cart.cartFlow.value = Cart(listOf(CartItem("p1", 2L)))
        cart.failNextAdd = true
        val model = viewModel(listOf(packed("p1"), packed("p2")))
        advanceUntilIdle()

        model.onAdd()
        advanceUntilIdle()

        // The line is exactly what it was: no silent extra unit, no bookkeeping claiming success.
        assertEquals(listOf(CartItem("p1", 2L)), cart.cartFlow.value.items)
        assertEquals(1, model.state.value.position)
        assertEquals("p1", model.state.value.variant?.id)
        assertNotNull(model.state.value.notice)
        assertTrue(model.state.value.successMessage == null)
    }

    @Test
    fun `a failed add leaves nothing in a previously empty basket`() = runTest(dispatcher) {
        cart.failNextAdd = true
        val model = viewModel(listOf(packed("p1")))
        advanceUntilIdle()

        model.onAdd()
        advanceUntilIdle()

        assertTrue(cart.cartFlow.value.items.isEmpty())
        assertEquals(false, model.state.value.committing)
    }

    // ---- states ------------------------------------------------------------------------------

    @Test
    fun `a catalogue that cannot be read shows the error phase and can be retried`() = runTest(dispatcher) {
        catalogue = FakeCatalogueSource(listOf(packed("p1")))
        catalogue.failure = "Could not load products."
        val model = SwipeShopViewModel(catalogue, cart, CatalogRepository())
        advanceUntilIdle()
        assertEquals(SwipePhase.ERROR, model.state.value.phase)

        catalogue.failure = null
        model.load()
        advanceUntilIdle()

        assertEquals(SwipePhase.READY, model.state.value.phase)
        assertEquals("p1", model.state.value.variant?.id)
    }

    @Test
    fun `an empty catalogue is reported as empty, not as a finished deck`() = runTest(dispatcher) {
        val model = viewModel(emptyList())
        advanceUntilIdle()

        assertEquals(SwipePhase.EMPTY, model.state.value.phase)
    }

    @Test
    fun `swiping past the last card finishes the session`() = runTest(dispatcher) {
        val model = viewModel(listOf(packed("p1")))
        advanceUntilIdle()

        model.onSkip()
        advanceUntilIdle()

        assertEquals(SwipePhase.FINISHED, model.state.value.phase)
    }

    @Test
    fun `start over offers the whole catalogue again`() = runTest(dispatcher) {
        val model = viewModel(listOf(packed("p1"), packed("p2")))
        advanceUntilIdle()
        model.onSkip()
        model.onSkip()
        advanceUntilIdle()
        assertEquals(SwipePhase.FINISHED, model.state.value.phase)

        model.load(startOver = true)
        advanceUntilIdle()

        assertEquals(SwipePhase.READY, model.state.value.phase)
        assertEquals(1, model.state.value.position)
        assertEquals(2, model.state.value.total)
    }

    // ---- fixtures ----------------------------------------------------------------------------

    private fun packed(
        id: String,
        name: String = "Product $id",
        variantGroupId: String? = null,
        variantLabel: String? = null,
        stockQty: Long = 10,
        minQty: Long = 1,
        stepQty: Long = 1
    ) = Product(
        id = id,
        sku = "SKU-$id",
        name = name,
        description = null,
        categoryId = "cat-1",
        imagePath = null,
        quantityType = QuantityType.PACKED,
        pricePaise = 2500,
        mrpPaise = 3000,
        priceBasisQty = 1,
        unitLabel = "pack",
        packSizeLabel = variantLabel,
        stepQty = stepQty,
        minQty = minQty,
        maxQty = null,
        stockQty = stockQty,
        lowStockThreshold = 3,
        active = true,
        available = true,
        variantGroupId = variantGroupId,
        variantLabel = variantLabel
    )

    private fun weighted(
        id: String,
        stockQty: Long = 5000,
        minQty: Long = 250,
        stepQty: Long = 250
    ) = Product(
        id = id,
        sku = "SKU-$id",
        name = "Loose $id",
        description = null,
        categoryId = "cat-1",
        imagePath = null,
        quantityType = QuantityType.WEIGHTED,
        pricePaise = 6000,
        mrpPaise = null,
        priceBasisQty = 1000,
        unitLabel = "kg",
        packSizeLabel = null,
        stepQty = stepQty,
        minQty = minQty,
        maxQty = null,
        stockQty = stockQty,
        lowStockThreshold = 500,
        active = true,
        available = true,
        variantGroupId = null,
        variantLabel = null
    )

    private class FakeCatalogueSource(private val products: List<Product>) : CatalogueSource {
        var failure: String? = null
        var loadCount = 0

        override suspend fun load(): CatalogueResult {
            loadCount++
            failure?.let { return CatalogueResult.Failed(it) }
            return CatalogueResult.Loaded(products)
        }
    }

    /**
     * A cart that behaves like [com.balaji.provision.data.repository.CartRepositoryImpl] where it
     * matters here: an add MERGES into an existing line by adding the quantity. [failNextAdd]
     * models the local-first write that then fails on the server round trip - the line is already
     * in the cart when the exception is thrown, which is exactly the case the rollback must undo.
     */
    private class FakeCartRepository : CartRepository {
        override val cartFlow = MutableStateFlow(Cart.empty())
        override val quoteFlow: StateFlow<QuoteBreakdown?> = MutableStateFlow(null)

        var addCalls = 0
        var failNextAdd = false

        override suspend fun getCart(): Cart = cartFlow.value

        override suspend fun addItem(item: CartItem): Cart {
            val items = cartFlow.value.items.toMutableList()
            val index = items.indexOfFirst { it.productId == item.productId }
            if (index >= 0) {
                items[index] = items[index].copy(qtyBase = items[index].qtyBase + item.qtyBase)
            } else {
                items.add(item)
            }
            cartFlow.value = Cart(items)
            addCalls++
            if (failNextAdd) {
                failNextAdd = false
                throw IllegalStateException("server refused the write")
            }
            return cartFlow.value
        }

        override suspend fun updateQuantity(productId: String, qtyBase: Long): Cart {
            val items = if (qtyBase <= 0L) {
                cartFlow.value.items.filterNot { it.productId == productId }
            } else {
                cartFlow.value.items.map {
                    if (it.productId == productId) CartItem(productId, qtyBase) else it
                }
            }
            cartFlow.value = Cart(items)
            return cartFlow.value
        }

        override suspend fun removeItem(productId: String): Cart {
            cartFlow.value = Cart(cartFlow.value.items.filterNot { it.productId == productId })
            return cartFlow.value
        }

        override suspend fun clearCart() {
            cartFlow.value = Cart.empty()
        }

        override suspend fun placeOrderRemote(
            address: AddressRequest,
            customerNote: String?
        ): PlaceOrderResult = PlaceOrderResult.Failure("not configured in this test")
    }
}
