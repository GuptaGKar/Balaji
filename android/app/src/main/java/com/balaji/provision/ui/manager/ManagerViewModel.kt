package com.balaji.provision.ui.manager

import com.balaji.provision.data.repository.RemoveItemOutcome
import com.balaji.provision.data.repository.StoreStatus
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.balaji.provision.data.repository.ManagerRepository
import com.balaji.provision.data.repository.ManagerResult
import com.balaji.provision.domain.model.LowStockProduct
import com.balaji.provision.domain.model.ManagerOrder
import com.balaji.provision.domain.model.ManagerOrderLine
import com.balaji.provision.domain.model.Product
import com.balaji.provision.domain.model.RiderOption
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
    val stockSearchQuery: String = "",
    val priceSearchQuery: String = "",
    val storeOpen: Boolean = true,
    /** Set when the server opens and closes the store at the web hours. */
    val storeHoursLabel: String? = null,
    val isStoreToggleInProgress: Boolean = false,
    val updatingPriceProductId: String? = null,
    val message: String? = null,
    val actionError: String? = null,
    val itemsPageOrderId: String? = null,
    val itemsPageItems: List<ManagerOrderLine> = emptyList(),
    val isItemsPageLoading: Boolean = false,
    val itemsPageError: String? = null
) {
    val filteredStockProducts: List<Product>
        get() = products.filter { matchesStockSearch(it.name, it.sku, stockSearchQuery) }

    val filteredLowStock: List<LowStockProduct>
        get() = lowStock.filter { matchesStockSearch(it.name, it.sku, stockSearchQuery) }

    val filteredPriceProducts: List<Product>
        get() = products.filter { matchesStockSearch(it.name, it.sku, priceSearchQuery) }

    val selectedOrder: ManagerOrder?
        get() = orders.firstOrNull { it.id == selectedOrderId }

    val itemsPageOrder: ManagerOrder?
        get() = orders.firstOrNull { it.id == itemsPageOrderId }

    val activeOrderCount: Int
        get() = orders.count { it.status !in setOf("delivered", "cancelled", "rejected", "delivery_failed") }

    val pendingReviewCount: Int
        get() = orders.count { it.status == "pending_review" }

    val readyForDispatchCount: Int
        get() = orders.count { it.status == "ready_for_dispatch" }
}

@HiltViewModel
class ManagerViewModel @Inject constructor(
    private val repository: ManagerRepository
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
        refresh()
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

    fun setStockSearch(query: String) {
        _state.update { it.copy(stockSearchQuery = query) }
    }

    fun setPriceSearch(query: String) {
        _state.update { it.copy(priceSearchQuery = query) }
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
                selectedItems = emptyList(),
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

    /** Opens the full-screen "See items" page for an order and loads its lines. */
    fun openItemsPage(orderId: String) {
        _state.update {
            it.copy(
                itemsPageOrderId = orderId,
                itemsPageItems = emptyList(),
                isItemsPageLoading = true,
                itemsPageError = null
            )
        }
        viewModelScope.launch {
            when (val result = repository.loadOrderItems(orderId)) {
                is ManagerResult.Success -> _state.update {
                    if (it.itemsPageOrderId != orderId) it else it.copy(
                        itemsPageItems = result.value,
                        isItemsPageLoading = false
                    )
                }
                is ManagerResult.Failure -> _state.update {
                    if (it.itemsPageOrderId != orderId) it else it.copy(
                        isItemsPageLoading = false,
                        itemsPageError = result.message
                    )
                }
            }
        }
    }

    fun closeItemsPage() {
        _state.update {
            it.copy(
                itemsPageOrderId = null,
                itemsPageItems = emptyList(),
                isItemsPageLoading = false,
                itemsPageError = null
            )
        }
    }

    fun removeOrderItem(item: ManagerOrderLine, reason: String) {
        val order = _state.value.selectedOrder ?: return
        if (_state.value.isActionInProgress) return
        if (reason.isBlank()) {
            _state.update { it.copy(actionError = "A reason is required to remove an item.") }
            return
        }
        viewModelScope.launch {
            _state.update { it.copy(isActionInProgress = true, actionError = null) }
            when (val result = repository.removeOrderItem(order.id, item.id, reason)) {
                is ManagerResult.Success -> {
                    _state.update {
                        it.copy(
                            isActionInProgress = false,
                            message = removedItemMessage(item.name, result.value)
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

    fun transitionOrder(toStatus: String, reason: String? = null) {
        val order = _state.value.selectedOrder ?: return
        if (_state.value.isActionInProgress) return
        viewModelScope.launch {
            _state.update { it.copy(isActionInProgress = true, actionError = null) }
            when (val result = repository.transitionOrder(order.id, toStatus, reason)) {
                is ManagerResult.Success -> {
                    _state.update {
                        it.copy(
                            isActionInProgress = false,
                            message = statusMessage(toStatus)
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
        if (deltaQty == 0L || _state.value.adjustingProductId != null) return
        _state.update { it.copy(adjustingProductId = product.id, actionError = null, message = null) }
        viewModelScope.launch {
            when (val result = repository.adjustStock(
                productId = product.id,
                deltaQty = deltaQty,
                reason = "manual_adjustment",
                note = note
            )) {
                is ManagerResult.Success -> {
                    _state.update {
                        it.copy(
                            adjustingProductId = null,
                            products = it.products.map { row ->
                                if (row.id == product.id) row.copy(stockQty = result.value) else row
                            },
                            lowStock = it.lowStock.map { row ->
                                if (row.id == product.id) row.copy(stockQty = result.value) else row
                            }.filter { row -> row.stockQty <= row.threshold },
                            message = "${product.name}: stock updated to ${result.value}."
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

/** What staff are told after removing a line. The server decides both outcomes. */
internal fun removedItemMessage(itemName: String, outcome: RemoveItemOutcome): String = when {
    outcome.orderCancelled -> "Item removed. No items remain, so the order was cancelled."
    outcome.couponRemoved ->
        "$itemName removed. The order no longer qualifies for its coupon, so the coupon was " +
            "taken off and returned to the customer. Tell them the new total."
    else -> "$itemName removed and the order total was recalculated."
}

/** "Opens 08:00 AM · closes 08:00 PM automatically", or null when hours are not automatic. */
internal fun storeHoursLabel(status: StoreStatus): String? {
    if (!status.autoHours) return null
    val opens = status.opensAt?.trim().orEmpty()
    val closes = status.closesAt?.trim().orEmpty()
    if (opens.isEmpty() || closes.isEmpty()) return null
    return "Opens $opens · closes $closes automatically"
}
