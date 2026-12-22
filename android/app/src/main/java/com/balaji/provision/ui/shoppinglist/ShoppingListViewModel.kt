package com.balaji.provision.ui.shoppinglist

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.balaji.provision.data.repository.CartRepository
import com.balaji.provision.data.repository.CatalogRepository
import com.balaji.provision.data.repository.OrderedProducts
import com.balaji.provision.data.repository.ShoppingListRepository
import com.balaji.provision.domain.model.CartItem
import com.balaji.provision.domain.model.Product
import com.balaji.provision.domain.model.ProductSearch
import com.balaji.provision.domain.model.SavedShoppingList
import com.balaji.provision.domain.model.ShoppingEntry
import com.balaji.provision.domain.model.ShoppingListLine
import com.balaji.provision.domain.model.ShoppingListMatch
import com.balaji.provision.domain.model.ShoppingListMatcher
import com.balaji.provision.domain.model.SpokenListReader
import com.balaji.provision.domain.model.parseShoppingText
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import java.util.UUID
import javax.inject.Inject

data class ShoppingListUiState(
    val lines: List<ShoppingListLine> = emptyList(),
    val matches: List<ShoppingListMatch> = emptyList(),
    /** False until the saved list has been restored from the device. */
    val loaded: Boolean = false,
    /** False while the catalogue has not loaded, so an empty match list is not read as "not found". */
    val catalogueReady: Boolean = false,
    val adding: Boolean = false,
    /**
     * Id of the row whose Item cell should take the keyboard, set when a row is added
     * so "Add another item" leaves the cursor typing in the new row instead of
     * wherever the customer last tapped.
     */
    val focusLineId: String? = null,
    val message: String? = null,
    /** The list as it was before the last removal, for the Undo beside [message]. */
    val undo: List<ShoppingListLine>? = null,
    val savedLists: List<SavedShoppingList> = emptyList(),
    /** Bought before, in stock now and not on this list yet. */
    val suggestions: List<Product> = emptyList()
) {
    val addableCount: Int
        get() = matches.count { it.canAdd && !it.line.done }

    /**
     * Nothing is left to add and something was added, so the next step is to use the list again.
     * An item the store does not sell stays open and must not stand in the way of that.
     */
    val canStartAgain: Boolean
        get() = addableCount == 0 && lines.any { it.done }
}

/** One item heard by the microphone, waiting to be added to the list. */
data class HeardItem(
    val id: String,
    val item: String,
    val quantity: String,
    /** What the store has for it, or null when nothing fits. */
    val product: Product?
)

/**
 * Drives the shopping-list notepad.
 *
 * The saved text lives on the device through [ShoppingListRepository]. Matching
 * and quantity parsing run locally against the catalogue already on screen; the
 * only thing that reaches the server is the ordinary cart quote for the ids and
 * base-unit quantities the customer chose.
 */
@HiltViewModel
class ShoppingListViewModel @Inject constructor(
    private val repository: ShoppingListRepository,
    private val catalogRepository: CatalogRepository,
    private val cartRepository: CartRepository,
    private val orderedProducts: OrderedProducts
) : ViewModel() {

    private val _state = MutableStateFlow(ShoppingListUiState())
    val state: StateFlow<ShoppingListUiState> = _state.asStateFlow()

    @Volatile private var hasLocalEdits = false
    private var saveJob: Job? = null
    private var boughtBefore: List<String> = emptyList()

    /** One search per line is slow on a long list, so a line is matched again only if it changed. */
    private val matched = HashMap<Triple<String, String, String?>, ShoppingListMatch>()

    init {
        viewModelScope.launch {
            repository.lines.collect { restored ->
                if (!hasLocalEdits) {
                    _state.update { it.copy(lines = restored, loaded = true) }
                    recomputeMatches()
                }
            }
        }
        // Re-resolve when the catalogue arrives or is refreshed while this screen is open.
        viewModelScope.launch {
            catalogRepository.catalogueVersion.collect {
                matched.clear()
                recomputeMatches()
            }
        }
        // Ensure the restore emission is not the only chance to mark the screen ready.
        viewModelScope.launch {
            delay(600)
            _state.update { it.copy(loaded = true) }
            recomputeMatches()
        }
    }

    init {
        viewModelScope.launch {
            repository.savedLists.collect { lists -> _state.update { it.copy(savedLists = lists) } }
        }
        viewModelScope.launch {
            boughtBefore = orderedProducts.ids().orEmpty()
            recomputeMatches()
        }
    }

    /** Re-resolves the list after the catalogue finishes loading or the screen reopens. */
    fun refreshMatches() {
        recomputeMatches()
    }

    fun addLine() {
        hasLocalEdits = true
        val newId = UUID.randomUUID().toString()
        _state.update { current ->
            current.copy(
                lines = current.lines + ShoppingListLine(id = newId),
                focusLineId = newId
            )
        }
        recomputeMatches()
        scheduleSave()
    }

    /** The screen has moved the cursor into [lineId]'s Item cell; nothing left to ask for. */
    fun consumeFocusRequest(lineId: String) {
        _state.update { current ->
            if (current.focusLineId == lineId) current.copy(focusLineId = null) else current
        }
    }

    private val _heard = MutableStateFlow<List<HeardItem>>(emptyList())

    /** What was said so far. It outlives the sheet, so closing it by accident loses nothing. */
    val heard: StateFlow<List<HeardItem>> = _heard.asStateFlow()

    /** Keeps stretches of speech in order: they are read off the main thread. */
    private val hearing = Mutex()
    private var speechReader: Pair<Int, SpokenListReader>? = null

    /** The words the microphone should expect: those in the store's product names, commonest first. */
    fun speechHints(): List<String> = catalogRepository.liveProducts.asSequence()
        .flatMap { product -> ProductSearch.tokens(product.name).filter { it.length >= 3 && it.all(Char::isLetter) } }
        .groupingBy { it }.eachCount().entries
        .sortedByDescending { it.value }.take(MAX_HINTS).map { it.key }

    /** Reads the recogniser's [guesses] for one stretch of speech into items. */
    fun hear(guesses: List<String>) {
        viewModelScope.launch {
            hearing.withLock {
                val products = catalogRepository.liveProducts
                val categories = catalogRepository.liveCategories
                val words = catalogRepository.searchWords
                val version = catalogRepository.catalogueVersion.value
                val before = _heard.value
                val items = withContext(Dispatchers.Default) {
                    val reader = speechReader?.takeIf { it.first == version }?.second
                        ?: SpokenListReader(ProductSearch.nameTest(products, words))
                            .also { speechReader = version to it }
                    fun heard(id: String, item: String, quantity: String) = HeardItem(
                        id, item, quantity,
                        ShoppingListMatcher.match(
                            listOf(ShoppingListLine(id, item, quantity)), products, categories, words
                        ).single().product.takeIf { products.isNotEmpty() }
                    )
                    reader.read(guesses).fold(before) { items, entry ->
                        val last = items.lastOrNull()
                        when {
                            entry.item.isNotBlank() ->
                                items + heard(UUID.randomUUID().toString(), entry.item, entry.quantity)
                            // "rusk" ... "2 packet"
                            last != null && last.quantity.isBlank() ->
                                items.dropLast(1) + heard(last.id, last.item, entry.quantity)
                            else -> items
                        }
                    }
                }
                // An item removed while this was being read stays removed.
                _heard.update { now ->
                    val kept = now.map { it.id }.toSet()
                    val known = before.map { it.id }.toSet()
                    items.filter { it.id in kept || it.id !in known }
                }
            }
        }
    }

    fun removeHeard(id: String) = _heard.update { items -> items.filterNot { it.id == id } }

    /** Puts everything heard on the list, once the last words have been read. */
    fun addHeard() {
        viewModelScope.launch {
            hearing.withLock {
                val items = _heard.value
                _heard.value = emptyList()
                addEntries(items.map { ShoppingEntry(it.item, it.quantity) })
            }
        }
    }

    /** Adds everything in a typed or pasted [text]. */
    fun addText(text: String) {
        val entries = parseShoppingText(text)
        if (entries.isEmpty()) {
            _state.update { it.copy(message = "No items found. Try: chini 2 kg, atta 5 kg") }
            return
        }
        addEntries(entries)
    }

    private fun addEntries(entries: List<ShoppingEntry>) {
        if (entries.isEmpty()) return
        change { lines -> lines + entries.map { newLine(it.item, it.quantity) } }
        _state.update {
            it.copy(message = if (entries.size == 1) "1 item added to the list." else "${entries.size} items added to the list.")
        }
    }

    fun addSuggestion(product: Product) =
        change { lines -> lines + newLine(product.name, "").copy(productId = product.id) }

    /** The customer's own choice for a line, kept until they rewrite the item. */
    fun chooseProduct(lineId: String, product: Product) =
        changeLine(lineId) { it.copy(productId = product.id) }

    fun optionsFor(line: ShoppingListLine): List<Product> = ShoppingListMatcher.options(
        line, catalogRepository.liveProducts, catalogRepository.liveCategories, catalogRepository.searchWords
    )

    fun setDone(lineId: String, done: Boolean) = changeLine(lineId) { it.copy(done = done) }

    /** Unticks everything: the same list for another month. */
    fun startAgain() = change { lines -> lines.map { it.copy(done = false) } }

    /** Keeps the current list under [name]; the same name replaces the earlier one. */
    fun saveAs(name: String) {
        val clean = name.trim().take(40)
        val lines = _state.value.lines.filterNot { it.isBlank }.map { it.copy(done = false) }
        if (clean.isEmpty() || lines.isEmpty()) return
        val list = SavedShoppingList(UUID.randomUUID().toString(), clean, lines)
        storeLists(listOf(list) + _state.value.savedLists.filterNot { it.name.equals(clean, ignoreCase = true) })
        _state.update { it.copy(message = "List saved.") }
    }

    /** Puts a saved list's items on the current one, without repeating what is already there. */
    fun useSaved(list: SavedShoppingList) = change { lines ->
        val present = lines.map { it.item.trim().lowercase() }.toSet()
        lines + list.lines
            .filterNot { it.item.trim().lowercase() in present }
            .map { it.copy(id = UUID.randomUUID().toString(), done = false) }
    }

    fun deleteSaved(list: SavedShoppingList) =
        storeLists(_state.value.savedLists.filterNot { it.id == list.id })

    private fun storeLists(lists: List<SavedShoppingList>) {
        viewModelScope.launch { repository.saveLists(lists) }
    }

    private fun newLine(item: String, quantity: String) =
        ShoppingListLine(id = UUID.randomUUID().toString(), item = item, quantity = quantity)

    private fun change(edit: (List<ShoppingListLine>) -> List<ShoppingListLine>) {
        hasLocalEdits = true
        _state.update { it.copy(lines = edit(it.lines)) }
        recomputeMatches()
        scheduleSave()
    }

    private fun changeLine(id: String, edit: (ShoppingListLine) -> ShoppingListLine) =
        change { lines -> lines.map { if (it.id == id) edit(it) else it } }

    fun updateLine(id: String, item: String, quantity: String) = changeLine(id) { line ->
        line.copy(
            item = item,
            quantity = quantity,
            // A different item needs a fresh match.
            productId = line.productId.takeIf { item.trim() == line.item.trim() }
        )
    }

    fun removeLine(id: String) = removeWithUndo("Item removed.") { lines -> lines.filterNot { it.id == id } }

    fun clearList() = removeWithUndo("List cleared.") { emptyList() }

    private fun removeWithUndo(message: String, edit: (List<ShoppingListLine>) -> List<ShoppingListLine>) {
        val before = _state.value.lines
        change(edit)
        _state.update { it.copy(message = message, undo = before) }
    }

    fun undoRemoval() {
        val before = _state.value.undo ?: return
        change { before }
    }

    fun consumeMessage() {
        _state.update { it.copy(message = null, undo = null) }
    }

    /**
     * Adds every line that matches a live, in-stock product. Added rows are ticked off, so a
     * second tap cannot double the basket and the list is still there next month. Unmatched rows
     * stay open, because the customer may still want to request them.
     */
    fun addMatchedToCart() {
        val current = _state.value
        val addable = current.matches.filter { it.canAdd && !it.line.done }
        if (addable.isEmpty()) {
            _state.update {
                it.copy(
                    message = if (current.lines.isEmpty()) {
                        "Your list is empty."
                    } else {
                        "Nothing can be added yet. Fix the highlighted rows."
                    }
                )
            }
            return
        }
        if (current.adding) return

        _state.update { it.copy(adding = true) }
        viewModelScope.launch {
            try {
                cartRepository.addItems(
                    addable.map { match ->
                        CartItem(
                            productId = match.product!!.id,
                            qtyBase = match.qtyBase!!
                        )
                    }
                )
                val addedIds = addable.map { it.line.id }.toSet()
                hasLocalEdits = true
                _state.update { state ->
                    state.copy(
                        lines = state.lines.map { if (it.id in addedIds) it.copy(done = true) else it },
                        adding = false,
                        message = if (addedIds.size == 1) {
                            "1 item added to basket."
                        } else {
                            "${addedIds.size} items added to basket."
                        }
                    )
                }
                recomputeMatches()
                scheduleSave()
            } catch (e: Exception) {
                _state.update {
                    it.copy(
                        adding = false,
                        message = e.message ?: "Could not add the list to the basket."
                    )
                }
            }
        }
    }

    private fun scheduleSave() {
        saveJob?.cancel()
        saveJob = viewModelScope.launch {
            delay(350)
            repository.save(_state.value.lines)
        }
    }

    private fun recomputeMatches() {
        val products = catalogRepository.liveProducts
        val categories = catalogRepository.liveCategories
        val words = catalogRepository.searchWords
        val lines = _state.value.lines
        val matches = if (products.isEmpty()) {
            emptyList()
        } else {
            lines.map { line ->
                matched.getOrPut(Triple(line.item, line.quantity, line.productId)) {
                    ShoppingListMatcher.match(listOf(line), products, categories, words).single()
                }.copy(line = line)
            }
        }
        val listed = matches.mapNotNull { it.product?.id }.toSet()
        val byId = products.associateBy { it.id }
        _state.update {
            it.copy(
                matches = matches,
                catalogueReady = products.isNotEmpty(),
                suggestions = boughtBefore.asSequence()
                    .filterNot { id -> id in listed }
                    .mapNotNull(byId::get)
                    .filter { product -> product.isInStock }
                    .take(MAX_SUGGESTIONS)
                    .toList()
            )
        }
    }

    private companion object {
        const val MAX_SUGGESTIONS = 10
        const val MAX_HINTS = 200
    }
}
