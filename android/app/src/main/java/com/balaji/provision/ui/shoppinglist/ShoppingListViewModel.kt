package com.balaji.provision.ui.shoppinglist

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.balaji.provision.data.repository.CartRepository
import com.balaji.provision.data.repository.CatalogRepository
import com.balaji.provision.data.repository.ShoppingListRepository
import com.balaji.provision.domain.model.CartItem
import com.balaji.provision.domain.model.ShoppingListLine
import com.balaji.provision.domain.model.ShoppingListMatch
import com.balaji.provision.domain.model.ShoppingListMatcher
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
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
    val message: String? = null
) {
    val addableCount: Int
        get() = matches.count { it.canAdd }

    val unmatchedCount: Int
        get() = matches.count { it.issue != null }
}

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
    private val cartRepository: CartRepository
) : ViewModel() {

    private val _state = MutableStateFlow(ShoppingListUiState())
    val state: StateFlow<ShoppingListUiState> = _state.asStateFlow()

    @Volatile private var hasLocalEdits = false
    private var saveJob: Job? = null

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

    /**
     * Saves the list now instead of waiting for the 350 ms debounce, so the explicit
     * Save action always has something to confirm. The list is device-local; nothing
     * is sent to the store.
     */
    fun saveNow() {
        saveJob?.cancel()
        viewModelScope.launch {
            repository.save(_state.value.lines)
            _state.update { it.copy(message = "List saved.") }
        }
    }

    fun updateLine(id: String, item: String, quantity: String) {
        hasLocalEdits = true
        _state.update { current ->
            current.copy(
                lines = current.lines.map { line ->
                    if (line.id == id) line.copy(item = item, quantity = quantity) else line
                }
            )
        }
        recomputeMatches()
        scheduleSave()
    }

    fun removeLine(id: String) {
        hasLocalEdits = true
        _state.update { current ->
            current.copy(lines = current.lines.filterNot { it.id == id })
        }
        recomputeMatches()
        scheduleSave()
    }

    fun clearList() {
        hasLocalEdits = true
        _state.update { it.copy(lines = emptyList(), matches = emptyList()) }
        scheduleSave()
    }

    fun consumeMessage() {
        _state.update { it.copy(message = null) }
    }

    /**
     * Adds every line that matches a live, in-stock product. Successfully added rows are
     * removed so a second tap cannot silently double the basket; unmatched rows stay put,
     * because they are the ones the customer may still want to request.
     */
    fun addMatchedToCart() {
        val current = _state.value
        val addable = current.matches.filter { it.canAdd }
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
                        lines = state.lines.filterNot { it.id in addedIds },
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
            ShoppingListMatcher.match(lines, products, categories, words)
        }
        _state.update {
            it.copy(
                matches = matches,
                catalogueReady = products.isNotEmpty()
            )
        }
    }
}
