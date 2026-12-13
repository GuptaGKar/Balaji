package com.balaji.provision.ui.swipe

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.balaji.provision.data.repository.CartRepository
import com.balaji.provision.data.repository.CatalogRepository
import com.balaji.provision.data.repository.CatalogueResult
import com.balaji.provision.data.repository.CatalogueSource
import com.balaji.provision.domain.model.CartItem
import com.balaji.provision.domain.model.Product
import com.balaji.provision.domain.model.ProductVariantGroup
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import javax.inject.Inject

/** What the Swipe to Shop surface is currently showing. */
enum class SwipePhase {
    /** Catalogue is being read. */
    LOADING,

    /** A card is on screen and can be swiped. */
    READY,

    /** The store returned no sellable products at all. */
    EMPTY,

    /** The read failed; [SwipeShopUiState.errorMessage] says why. */
    ERROR,

    /** Every card in this session's deck has been seen. */
    FINISHED
}

data class SwipeShopUiState(
    val phase: SwipePhase = SwipePhase.LOADING,
    val errorMessage: String? = null,
    /** The pack currently shown on the card. */
    val variant: Product? = null,
    /** Every pack in the current product family, for the pack selector. */
    val packs: List<Product> = emptyList(),
    val hasMultiplePacks: Boolean = false,
    val categoryName: String? = null,
    /** Quantity the next right swipe would add, in the product's own base unit. */
    val quantityBase: Long = 0L,
    /** How much of this exact pack is already in the basket. */
    val basketQtyBase: Long = 0L,
    /** 1-based card position, for "3 of 24". */
    val position: Int = 0,
    val total: Int = 0,
    val canUndo: Boolean = false,
    /** True while an add/undo is in flight; further gestures are ignored so one swipe is one add. */
    val committing: Boolean = false,
    /** One-shot inline message (out of stock, add failed, undone). */
    val notice: String? = null,
    /** One-shot green confirmation after a successful add. */
    val successMessage: String? = null,
    /** Basket line count, for the indicator in the header. */
    val basketLines: Int = 0,
    /** True while the precise-weight dialog is open for a weighted product. */
    val weightedPickerOpen: Boolean = false
) {
    val isReady: Boolean get() = phase == SwipePhase.READY && variant != null
    val canAdd: Boolean get() = variant?.let { swipeCanAdd(it) } == true && !committing
    val canSkip: Boolean get() = isReady && !committing
}

/** The last committed swipe, so it can be reversed. */
internal sealed interface SwipeUndoAction {
    val deckIndex: Int

    /** Right swipe: [previousQtyBase] is what the line held before, so undo restores exactly that. */
    data class Added(
        val productId: String,
        val addedQtyBase: Long,
        val previousQtyBase: Long,
        override val deckIndex: Int
    ) : SwipeUndoAction

    /** Left swipe: nothing to reverse in the basket, only the position. */
    data class Skipped(override val deckIndex: Int) : SwipeUndoAction
}

@HiltViewModel
class SwipeShopViewModel @Inject constructor(
    private val catalogueSource: CatalogueSource,
    private val cartRepository: CartRepository,
    private val catalogRepository: CatalogRepository
) : ViewModel() {

    private val _state = MutableStateFlow(SwipeShopUiState())
    val state: StateFlow<SwipeShopUiState> = _state.asStateFlow()

    private var deck: List<ProductVariantGroup> = emptyList()
    private var loadedProducts: List<Product> = emptyList()
    private var position = 0
    private val seenGroupIds = mutableSetOf<String>()
    private val undoStack = ArrayDeque<SwipeUndoAction>()

    /** The pack the customer picked for a family, remembered across undo/forward within the session. */
    private val selectedPackByGroup = mutableMapOf<String, String>()

    /** The quantity the customer set for a product, remembered the same way. */
    private val quantityByProduct = mutableMapOf<String, Long>()

    private var loadJob: Job? = null

    init {
        // The basket indicator and the "already in basket" figure both come from the one existing
        // cart, so this screen can never hold a second opinion about what is in it.
        viewModelScope.launch {
            cartRepository.cartFlow.collect { cart ->
                val currentId = _state.value.variant?.id
                _state.update {
                    it.copy(
                        basketLines = cart.items.size,
                        basketQtyBase = if (currentId == null) 0L
                        else cart.items.firstOrNull { item -> item.productId == currentId }?.qtyBase ?: 0L
                    )
                }
            }
        }
        load()
    }

    /**
     * Reads the catalogue and starts a session. [startOver] throws away this session's memory
     * (seen groups, undo history, chosen packs) - it never touches the basket.
     */
    fun load(startOver: Boolean = false) {
        if (loadJob?.isActive == true) return
        _state.update {
            it.copy(
                phase = SwipePhase.LOADING,
                errorMessage = null,
                notice = null,
                successMessage = null,
                committing = false
            )
        }
        loadJob = viewModelScope.launch {
            when (val result = catalogueSource.load()) {
                is CatalogueResult.Failed -> _state.update {
                    it.copy(phase = SwipePhase.ERROR, errorMessage = result.message, committing = false)
                }

                is CatalogueResult.Loaded -> {
                    loadedProducts = result.products
                    if (startOver) {
                        seenGroupIds.clear()
                        undoStack.clear()
                        selectedPackByGroup.clear()
                        quantityByProduct.clear()
                    }
                    deck = swipeDeck(result.products, seenGroupIds)
                    position = 0
                    if (deck.isEmpty()) {
                        _state.update {
                            it.copy(
                                phase = if (result.products.isEmpty()) SwipePhase.EMPTY else SwipePhase.FINISHED,
                                total = 0,
                                position = 0,
                                variant = null,
                                packs = emptyList(),
                                hasMultiplePacks = false,
                                categoryName = null,
                                quantityBase = 0L,
                                canUndo = undoStack.isNotEmpty(),
                                committing = false,
                                errorMessage = null
                            )
                        }
                    } else {
                        render()
                    }
                }
            }
        }
    }

    /** Right swipe, or the visible Add button. Adds exactly one line change. */
    fun onAdd() {
        val state = _state.value
        // One swipe is one add: a second gesture arriving while the first is still being written
        // must not queue a duplicate.
        if (state.committing) return
        val group = deck.getOrNull(position) ?: return
        val variant = state.variant ?: return
        if (!swipeCanAdd(variant)) {
            _state.update { it.copy(notice = OUT_OF_STOCK) }
            return
        }

        val quantity = state.quantityBase.coerceAtLeast(swipeDefaultQuantity(variant))
        val previousQty = basketQtyOf(variant.id)
        _state.update { it.copy(committing = true, notice = null, successMessage = null) }

        viewModelScope.launch {
            try {
                cartRepository.addItem(CartItem(variant.id, quantity))
                undoStack.addLast(SwipeUndoAction.Added(variant.id, quantity, previousQty, position))
                seenGroupIds.add(group.groupId)
                position += 1
                render(successMessage = addedMessage(variant, quantity))
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                // The basket may already hold the line: the write is local-first and the quote
                // refresh behind it can fail. Put the line back exactly as it was rather than
                // leaving a quantity the customer never confirmed, and keep the card on screen.
                runCatching { restoreLine(variant.id, previousQty) }
                _state.update { it.copy(committing = false, notice = ADD_FAILED) }
            }
        }
    }

    /** Left swipe, or the visible Skip button. Never touches the basket. */
    fun onSkip() {
        if (_state.value.committing) return
        val group = deck.getOrNull(position) ?: return
        undoStack.addLast(SwipeUndoAction.Skipped(position))
        seenGroupIds.add(group.groupId)
        position += 1
        render()
    }

    /** Reverses the last swipe: restores the basket line and returns to that card. */
    fun undo() {
        if (_state.value.committing) return
        val action = undoStack.removeLastOrNull() ?: return

        when (action) {
            is SwipeUndoAction.Skipped -> {
                position = action.deckIndex
                deck.getOrNull(position)?.let { seenGroupIds.remove(it.groupId) }
                render(notice = UNDO_SKIPPED)
            }

            is SwipeUndoAction.Added -> {
                _state.update { it.copy(committing = true, notice = null, successMessage = null) }
                viewModelScope.launch {
                    try {
                        restoreLine(action.productId, action.previousQtyBase)
                    } catch (e: CancellationException) {
                        throw e
                    } catch (e: Exception) {
                        undoStack.addLast(action)
                        _state.update { it.copy(committing = false, notice = UNDO_FAILED) }
                        return@launch
                    }
                    restoreSelection(action.productId)
                    position = action.deckIndex
                    deck.getOrNull(position)?.let { seenGroupIds.remove(it.groupId) }
                    render(notice = UNDO_ADDED)
                }
            }
        }
    }

    /** Pack selector. Packs are separate catalogue rows, so switching one switches the real product. */
    fun selectPack(productId: String) {
        val group = deck.getOrNull(position) ?: return
        if (group.variants.none { it.id == productId }) return
        selectedPackByGroup[group.groupId] = productId
        render()
    }

    fun increaseQuantity() {
        val variant = _state.value.variant ?: return
        val next = swipeQuantity(variant, _state.value.quantityBase, 1L)
        quantityByProduct[variant.id] = next
        _state.update { it.copy(quantityBase = next, notice = null) }
    }

    fun decreaseQuantity() {
        val variant = _state.value.variant ?: return
        val next = swipeQuantity(variant, _state.value.quantityBase, -1L)
        quantityByProduct[variant.id] = next
        _state.update { it.copy(quantityBase = next, notice = null) }
    }

    fun openWeightedPicker() {
        val variant = _state.value.variant ?: return
        if (variant.quantityType != com.balaji.provision.domain.model.QuantityType.WEIGHTED) return
        _state.update { it.copy(weightedPickerOpen = true) }
    }

    fun closeWeightedPicker() = _state.update { it.copy(weightedPickerOpen = false) }

    /** Precise weight in grams, as the existing [com.balaji.provision.ui.components.WeightedQuantityDialog] reports it. */
    fun confirmWeightedGrams(grams: Long) {
        val variant = _state.value.variant ?: return
        val floor = swipeDefaultQuantity(variant)
        val ceiling = swipeQuantityCeiling(variant).coerceAtLeast(floor)
        val clamped = grams.coerceIn(floor, ceiling)
        quantityByProduct[variant.id] = clamped
        _state.update { it.copy(quantityBase = clamped, weightedPickerOpen = false, notice = null) }
    }

    fun consumeNotice() = _state.update { it.copy(notice = null) }

    fun consumeSuccess() = _state.update { it.copy(successMessage = null) }

    // ---- internals -------------------------------------------------------------------------

    /** Rebuilds the visible state from [deck] and [position]. The single place that decides what is on screen. */
    private fun render(notice: String? = null, successMessage: String? = null) {
        val group = deck.getOrNull(position)
        if (group == null) {
            _state.update {
                it.copy(
                    phase = if (deck.isEmpty()) SwipePhase.EMPTY else SwipePhase.FINISHED,
                    position = 0,
                    variant = null,
                    packs = emptyList(),
                    hasMultiplePacks = false,
                    categoryName = null,
                    quantityBase = 0L,
                    basketQtyBase = 0L,
                    canUndo = undoStack.isNotEmpty(),
                    committing = false,
                    notice = notice,
                    successMessage = successMessage
                )
            }
            return
        }

        val chosenId = selectedPackByGroup[group.groupId]
        // An explicit pack choice is always honoured - if the customer picked a sold-out pack,
        // the card must show that pack and refuse the add rather than silently switch it. With no
        // choice made, prefer a pack that can actually be bought, because toVariantGroups() picks
        // its default by stock alone and would otherwise land on a pack the manager has switched
        // off.
        val variant = when (chosenId) {
            null -> group.variants.firstOrNull { swipeCanAdd(it) } ?: group.defaultVariant
            else -> group.variants.firstOrNull { it.id == chosenId } ?: group.defaultVariant
        }
        val quantity = quantityByProduct[variant.id] ?: swipeDefaultQuantity(variant)
        quantityByProduct[variant.id] = quantity

        _state.update {
            it.copy(
                phase = SwipePhase.READY,
                errorMessage = null,
                variant = variant,
                packs = group.variants,
                hasMultiplePacks = group.variants.size > 1,
                categoryName = categoryNameFor(group.categoryId),
                quantityBase = quantity,
                basketQtyBase = basketQtyOf(variant.id),
                position = position + 1,
                total = deck.size,
                canUndo = undoStack.isNotEmpty(),
                committing = false,
                notice = notice,
                successMessage = successMessage,
                weightedPickerOpen = false
            )
        }
    }

    private fun currentVariant(): Product? = _state.value.variant

    private fun basketQtyOf(productId: String): Long =
        cartRepository.cartFlow.value.items.firstOrNull { it.productId == productId }?.qtyBase ?: 0L

    /**
     * Restores one line. Passing 0 removes it, which is what "undo an add that created the line"
     * means. Nothing else in the basket is touched, so unrelated changes survive an undo.
     */
    private suspend fun restoreLine(productId: String, qtyBase: Long) {
        if (qtyBase <= 0L) cartRepository.removeItem(productId)
        else cartRepository.updateQuantity(productId, qtyBase)
    }

    private fun restoreSelection(productId: String) {
        val group = deck.firstOrNull { it.variants.any { variant -> variant.id == productId } } ?: return
        selectedPackByGroup[group.groupId] = productId
    }

    private fun categoryNameFor(categoryId: String): String? =
        catalogRepository.liveCategories.firstOrNull { it.id == categoryId }?.name

    private fun addedMessage(product: Product, quantityBase: Long): String =
        "Added ${swipeQuantityLabel(product, quantityBase)} · ${product.name}"

    private companion object {
        const val OUT_OF_STOCK = "That pack is out of stock. Pick another pack."
        const val ADD_FAILED = "Could not add to the basket. Check your connection and try again."
        const val UNDO_FAILED = "Could not undo that. Try again."
        const val UNDO_ADDED = "Removed from the basket"
        const val UNDO_SKIPPED = "Back to the last product"
    }
}
