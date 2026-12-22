package com.balaji.provision.ui.manager

import com.balaji.provision.data.repository.ChangeItemOutcome
import com.balaji.provision.data.repository.StoreStatus
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.balaji.provision.data.repository.ManagerRepository
import com.balaji.provision.data.repository.ManagerResult
import com.balaji.provision.data.repository.PackedItemsStore
import com.balaji.provision.domain.model.LowStockProduct
import com.balaji.provision.domain.model.ManagerOrder
import com.balaji.provision.domain.model.ManagerOrderLine
import com.balaji.provision.domain.model.Product
import com.balaji.provision.domain.model.RiderOption
import com.balaji.provision.domain.model.formatPaise
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import javax.inject.Inject

data class ManagerUiState(
    val orders: List<ManagerOrder> = emptyList(),
    val lowStock: List<LowStockProduct> = emptyList(),
    val riders: List<RiderOption> = emptyList(),
    val isInitialLoading: Boolean = true,
    val isRefreshing: Boolean = false,
    val error: String? = null,
    val selectedOrderId: String? = null,
    val selectedItems: List<ManagerOrderLine> = emptyList(),
    val isDetailLoading: Boolean = false,
    val detailError: String? = null,
    val isActionInProgress: Boolean = false,
    val isRiderListLoading: Boolean = false,
    val adjustingProductId: String? = null,
    val products: List<Product> = emptyList(),
    val isProductsLoading: Boolean = false,
    val productsError: String? = null,
    val productSearch: String = "",
    val storeOpen: Boolean = true,
    /** Set when the server opens and closes the store at the web hours. */
    val storeHoursLabel: String? = null,
    val isStoreToggleInProgress: Boolean = false,
    val updatingPriceProductId: String? = null,
    val message: String? = null,
    val actionError: String? = null,
    /** The order whose next step is being saved, for the spinner on its own button. */
    val busyOrderId: String? = null,
    /** Ids of the order items already in the bag, ticked on this phone. */
    val packedItemIds: Set<String> = emptySet()
) {
    /** The items that go into the bag: everything that was not taken off the order. */
    val itemsToPack: List<ManagerOrderLine>
        get() = selectedItems.filterNot { it.removed }

    val packedCount: Int
        get() = itemsToPack.count { it.id in packedItemIds }

    /** The smallest change of an item's quantity: one pack, or the weight step the shop sells. */
    fun quantityStep(item: ManagerOrderLine): Long =
        products.firstOrNull { it.id == item.productId }?.stepQty?.takeIf { it > 0 && item.isWeighted } ?: 1L

    /** Products for the list: all of them, or only those running low, matching the search. */
    fun products(lowOnly: Boolean): List<Product> {
        val low = if (lowOnly) lowStock.map { it.id }.toSet() else null
        return products.filter {
            (low == null || it.id in low) && matchesStockSearch(it.name, it.sku, productSearch)
        }
    }

    val selectedOrder: ManagerOrder?
        get() = orders.firstOrNull { it.id == selectedOrderId }

    fun count(vararg statuses: String): Int = orders.count { it.status in statuses }
}

@HiltViewModel
class ManagerViewModel @Inject constructor(
    private val repository: ManagerRepository,
    private val packedItems: PackedItemsStore
) : ViewModel() {

    private val _state = MutableStateFlow(ManagerUiState())

    fun setStoreOpen(open: Boolean) {
        if (_state.value.isStoreToggleInProgress) return
        _state.update { it.copy(isStoreToggleInProgress = true, actionError = null, message = null) }
        viewModelScope.launch {
            when (val result = repository.setStoreOpen(open)) {
                is ManagerResult.Success -> _state.update {
                    it.copy(
                        storeOpen = result.value,
                        isStoreToggleInProgress = false,
                        message = if (result.value) "Store opened" else "Store closed"
                    )
                }
                is ManagerResult.Failure -> _state.update {
                    it.copy(isStoreToggleInProgress = false, actionError = result.message)
                }
            }
        }
    }
    val state: StateFlow<ManagerUiState> = _state.asStateFlow()

    private var loadJob: Job? = null
    private var productsJob: Job? = null

    init {
        viewModelScope.launch {
            packedItems.packed.collect { ids -> _state.update { it.copy(packedItemIds = ids) } }
        }
        refresh()
    }

    fun setPacked(item: ManagerOrderLine, packed: Boolean) {
        val order = _state.value.selectedOrder ?: return
        viewModelScope.launch { packedItems.setPacked(order.id, item.id, packed) }
    }

    /** Re-read open/closed; the screen calls this once a minute while it is showing. */
    fun refreshStoreStatus() {
        viewModelScope.launch { loadStoreStatus() }
    }

    private suspend fun loadStoreStatus() {
        when (val status = repository.storeStatus()) {
            is ManagerResult.Success -> _state.update {
                it.copy(
                    storeOpen = status.value.open,
                    storeHoursLabel = storeHoursLabel(status.value)
                )
            }
            is ManagerResult.Failure -> Unit
        }
    }

    fun refresh() {
        loadProducts()
        // Keep the header switch honest even when another device changed the status.
        viewModelScope.launch { loadStoreStatus() }
        loadJob?.cancel()
        loadJob = viewModelScope.launch {
            val hasData = _state.value.orders.isNotEmpty() || _state.value.lowStock.isNotEmpty()
            _state.update {
                it.copy(
                    isInitialLoading = !hasData,
                    isRefreshing = hasData,
                    error = null
                )
            }
            when (val result = repository.loadOrders()) {
                is ManagerResult.Success -> {
                    _state.update {
                        it.copy(
                            orders = result.value,
                            isInitialLoading = false,
                            isRefreshing = false,
                            error = null
                        )
                    }
                    packedItems.keepOnly(result.value.filter { it.isPacking }.map { it.id }.toSet())
                }
                is ManagerResult.Failure -> {
                    _state.update {
                        it.copy(
                            isInitialLoading = false,
                            isRefreshing = false,
                            error = result.message
                        )
                    }
                    return@launch
                }
            }
            when (val result = repository.loadLowStock()) {
                is ManagerResult.Success -> _state.update {
                    it.copy(lowStock = result.value, error = null)
                }
                is ManagerResult.Failure -> _state.update {
                    it.copy(error = it.error ?: result.message)
                }
            }
        }
    }

    fun setProductSearch(query: String) {
        _state.update { it.copy(productSearch = query) }
    }

    fun loadProducts() {
        productsJob?.cancel()
        _state.update { it.copy(isProductsLoading = true, productsError = null) }
        productsJob = viewModelScope.launch {
            when (val result = repository.loadAllProducts()) {
                is ManagerResult.Success -> _state.update {
                    it.copy(products = result.value, isProductsLoading = false, productsError = null)
                }
                is ManagerResult.Failure -> _state.update {
                    it.copy(isProductsLoading = false, productsError = result.message)
                }
            }
        }
    }

    fun openOrder(orderId: String) {
        _state.update {
            it.copy(
                selectedOrderId = orderId,
                // Reloading the open order keeps its rows on screen, so nothing jumps while packing.
                selectedItems = if (it.selectedOrderId == orderId) it.selectedItems else emptyList(),
                isDetailLoading = true,
                detailError = null
            )
        }
        viewModelScope.launch {
            when (val result = repository.loadOrderItems(orderId)) {
                is ManagerResult.Success -> _state.update {
                    if (it.selectedOrderId != orderId) it else it.copy(
                        selectedItems = result.value,
                        isDetailLoading = false
                    )
                }
                is ManagerResult.Failure -> _state.update {
                    if (it.selectedOrderId != orderId) it else it.copy(
                        selectedItems = emptyList(),
                        isDetailLoading = false,
                        detailError = result.message
                    )
                }
            }
        }
    }

    fun closeOrder() {
        _state.update {
            it.copy(
                selectedOrderId = null,
                selectedItems = emptyList(),
                detailError = null,
                isDetailLoading = false
            )
        }
    }

    fun reloadOrderItems() {
        _state.value.selectedOrderId?.let(::openOrder)
    }

    /** Sends less of [item] than was ordered; a quantity of 0 takes it off the order. */
    fun changeItem(item: ManagerOrderLine, change: ItemChange) {
        val order = _state.value.selectedOrder ?: return
        if (_state.value.isActionInProgress || change.newQtyBase !in 0 until item.qtyBase) return
        // Set before the call, so a double tap cannot send the change twice.
        _state.update { it.copy(isActionInProgress = true, actionError = null) }
        viewModelScope.launch {
            when (
                val result = repository.reduceOrderItem(
                    order.id, item.id, change.newQtyBase, change.reason, change.outOfStock
                )
            ) {
                is ManagerResult.Success -> {
                    _state.update {
                        it.copy(
                            isActionInProgress = false,
                            message = changedItemMessage(result.value, change.outOfStock)
                        )
                    }
                    refresh()
                    openOrder(order.id)
                }
                is ManagerResult.Failure -> _state.update {
                    it.copy(isActionInProgress = false, actionError = result.message)
                }
            }
        }
    }

    /** Moves [orderId] on. The order cards do this without opening the order first. */
    fun transitionOrder(orderId: String, toStatus: String, reason: String? = null) {
        val order = _state.value.orders.firstOrNull { it.id == orderId } ?: return
        if (_state.value.isActionInProgress) return
        viewModelScope.launch {
            _state.update { it.copy(isActionInProgress = true, busyOrderId = orderId, actionError = null) }
            when (val result = repository.transitionOrder(order.id, toStatus, reason)) {
                is ManagerResult.Success -> {
                    _state.update {
                        it.copy(
                            isActionInProgress = false,
                            busyOrderId = null,
                            // Shown as moved straight away; the reload below confirms it.
                            orders = it.orders.map { row ->
                                if (row.id == orderId) row.copy(status = toStatus) else row
                            },
                            message = statusMessage(toStatus)
                        )
                    }
                    refresh()
                    if (_state.value.selectedOrderId == orderId) openOrder(orderId)
                }
                is ManagerResult.Failure -> _state.update {
                    it.copy(isActionInProgress = false, busyOrderId = null, actionError = result.message)
                }
            }
        }
    }

    fun loadRiders() {
        if (_state.value.isRiderListLoading || _state.value.riders.isNotEmpty()) return
        viewModelScope.launch {
            _state.update { it.copy(isRiderListLoading = true, actionError = null) }
            when (val result = repository.loadRiders()) {
                is ManagerResult.Success -> _state.update {
                    it.copy(riders = result.value, isRiderListLoading = false)
                }
                is ManagerResult.Failure -> _state.update {
                    it.copy(isRiderListLoading = false, actionError = result.message)
                }
            }
        }
    }

    fun assignRider(riderId: String) {
        val order = _state.value.selectedOrder ?: return
        if (_state.value.isActionInProgress) return
        viewModelScope.launch {
            _state.update { it.copy(isActionInProgress = true, actionError = null) }
            when (val result = repository.assignOrder(order.id, riderId)) {
                is ManagerResult.Success -> _state.update {
                    it.copy(isActionInProgress = false, message = "Rider assigned to ${order.orderNumber}.")
                }
                is ManagerResult.Failure -> _state.update {
                    it.copy(isActionInProgress = false, actionError = result.message)
                }
            }
        }
    }

    fun adjustStock(
        product: LowStockProduct,
        deltaQty: Long,
        note: String?,
        onSuccess: () -> Unit = {}
    ) {
        if (deltaQty == 0L) return
        saveStock(product, onSuccess) {
            repository.adjustStock(
                productId = product.id,
                deltaQty = deltaQty,
                reason = "manual_adjustment",
                note = note
            )
        }
    }

    /** Customers cannot order [product] again until stock is added. */
    fun setOutOfStock(product: LowStockProduct, onSuccess: () -> Unit = {}) =
        saveStock(product, onSuccess) {
            when (val result = repository.setOutOfStock(product.id)) {
                is ManagerResult.Success -> ManagerResult.Success(0L)
                is ManagerResult.Failure -> result
            }
        }

    private fun saveStock(
        product: LowStockProduct,
        onSuccess: () -> Unit,
        save: suspend () -> ManagerResult<Long>
    ) {
        if (_state.value.adjustingProductId != null) return
        _state.update { it.copy(adjustingProductId = product.id, actionError = null, message = null) }
        viewModelScope.launch {
            when (val result = save()) {
                is ManagerResult.Success -> {
                    val stock = result.value
                    _state.update {
                        it.copy(
                            adjustingProductId = null,
                            products = it.products.map { row ->
                                if (row.id == product.id) row.copy(stockQty = stock) else row
                            },
                            lowStock = it.lowStock.map { row ->
                                if (row.id == product.id) row.copy(stockQty = stock) else row
                            }.filter { row -> row.stockQty <= row.threshold },
                            message = if (stock == 0L) {
                                "${product.name}: out of stock now."
                            } else {
                                "${product.name}: stock updated to ${product.copy(stockQty = stock).plainStock}."
                            }
                        )
                    }
                    onSuccess()
                    refresh()
                }
                is ManagerResult.Failure -> _state.update {
                    it.copy(adjustingProductId = null, actionError = result.message)
                }
            }
        }
    }

    fun updateProductPrice(product: Product, sellingPricePaise: Long, mrpPaise: Long?) {
        updateProductPriceById(product.id, product.name, sellingPricePaise, mrpPaise)
    }

    fun updateProductPriceById(productId: String, productName: String, sellingPricePaise: Long, mrpPaise: Long?) {
        if (_state.value.updatingPriceProductId != null) return
        viewModelScope.launch {
            _state.update { it.copy(updatingPriceProductId = productId, actionError = null) }
            when (val result = repository.updateProductPrice(
                productId = productId,
                pricePaise = sellingPricePaise,
                mrpPaise = mrpPaise
            )) {
                is ManagerResult.Success -> {
                    _state.update {
                        it.copy(
                            updatingPriceProductId = null,
                            message = "$productName: price updated successfully."
                        )
                    }
                    refresh()
                }
                is ManagerResult.Failure -> _state.update {
                    it.copy(updatingPriceProductId = null, actionError = result.message)
                }
            }
        }
    }

    fun consumeMessage() {
        _state.update { it.copy(message = null) }
    }

    fun consumeActionError() {
        _state.update { it.copy(actionError = null) }
    }

    fun dismissError() {
        _state.update { it.copy(error = null) }
    }

    private fun statusMessage(toStatus: String): String = when (toStatus) {
        "accepted" -> "Order accepted."
        "rejected" -> "Order rejected and stock restored."
        "preparing" -> "Order preparing."
        "ready_for_dispatch" -> "Order is ready for dispatch."
        "out_for_delivery" -> "Order dispatched."
        "delivered" -> "Order marked delivered."
        "delivery_failed" -> "Delivery marked failed."
        "cancelled" -> "Order cancelled and stock restored."
        else -> "Order updated."
    }
}

/** What staff decided about one item. The customer sees [reason] next to what was left out. */
data class ItemChange(val newQtyBase: Long, val reason: String, val outOfStock: Boolean)

/** What staff are told after changing an item, a line each. The server decides the total. */
internal fun changedItemMessage(outcome: ChangeItemOutcome, outOfStock: Boolean): String {
    val total = outcome.newTotalPaise?.let(::formatPaise)
    val order = when {
        outcome.orderCancelled -> "No items are left, so the order was cancelled."
        total == null -> "Order updated."
        outcome.couponRemoved -> "The coupon no longer fits and was taken off. New total: $total"
        else -> "Order updated. New total: $total"
    }
    return if (outOfStock) "$order\nThe item is out of stock now." else order
}

/** "Opens 08:00 AM · closes 08:00 PM automatically", or null when hours are not automatic. */
internal fun storeHoursLabel(status: StoreStatus): String? {
    if (!status.autoHours) return null
    val opens = status.opensAt?.trim().orEmpty()
    val closes = status.closesAt?.trim().orEmpty()
    if (opens.isEmpty() || closes.isEmpty()) return null
    return "Opens $opens · closes $closes automatically"
}
