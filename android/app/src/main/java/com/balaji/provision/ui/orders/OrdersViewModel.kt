package com.balaji.provision.ui.orders

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.balaji.provision.BuildConfig
import com.balaji.provision.data.auth.AuthRepository
import com.balaji.provision.data.network.CancelOrderRequest
import com.balaji.provision.data.network.CartItemRequest
import com.balaji.provision.data.network.ModifyOrderItemsRequest
import com.balaji.provision.data.network.ProductResponse
import com.balaji.provision.data.network.SupabaseApi
import com.balaji.provision.data.repository.CatalogRepository
import com.balaji.provision.domain.model.ProductSearch
import com.balaji.provision.domain.model.formatRupees
import com.balaji.provision.domain.model.formatWeightGrams
import com.balaji.provision.domain.model.tidyMeasure
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import retrofit2.Response
import java.text.SimpleDateFormat
import java.util.Locale
import java.util.TimeZone
import javax.inject.Inject

sealed interface CancelOrderResult {
    data object Success : CancelOrderResult
    data class Failure(val message: String) : CancelOrderResult
}

@HiltViewModel
class OrdersViewModel @Inject constructor(
    private val api: SupabaseApi,
    private val authRepository: AuthRepository,
    private val catalogRepository: CatalogRepository = CatalogRepository()
) : ViewModel() {

    /** Ids the shop's search finds for [query], best first, so an order is added to by any name. */
    fun searchProductIds(query: String): List<String> = ProductSearch.search(
        catalogRepository.liveProducts,
        catalogRepository.liveCategories,
        query,
        catalogRepository.searchWords
    ).map { it.id }

    private val _orders = MutableStateFlow<List<OrderView>>(emptyList())
    val orders: StateFlow<List<OrderView>> = _orders.asStateFlow()

    private val _isLoading = MutableStateFlow(false)
    val isLoading: StateFlow<Boolean> = _isLoading.asStateFlow()

    private val _error = MutableStateFlow<String?>(null)
    val error: StateFlow<String?> = _error.asStateFlow()

    private val _refreshError = MutableStateFlow<String?>(null)
    val refreshError: StateFlow<String?> = _refreshError.asStateFlow()

    fun consumeRefreshError() {
        _refreshError.value = null
    }

    private val _isCancelling = MutableStateFlow(false)
    val isCancelling: StateFlow<Boolean> = _isCancelling.asStateFlow()

    private val _editState = MutableStateFlow<OrderEditState?>(null)
    val editState: StateFlow<OrderEditState?> = _editState.asStateFlow()

    private val _editFeedback = MutableStateFlow<String?>(null)
    val editFeedback: StateFlow<String?> = _editFeedback.asStateFlow()

    fun consumeEditFeedback() {
        _editFeedback.value = null
    }

    init {
        viewModelScope.launch {
            authRepository.session.collect { session ->
                if (session == null) {
                    _orders.value = emptyList()
                    _error.value = "Sign in to see your orders."
                } else {
                    fetchOrders()
                }
            }
        }
    }

    fun fetchOrders() {
        if (_isLoading.value) return
        _isLoading.value = true
        viewModelScope.launch {
            _error.value = null
            val session = authRepository.session.value
            if (session == null) {
                _isLoading.value = false
                _orders.value = emptyList()
                _error.value = "Sign in to see your orders."
                return@launch
            }
            val authToken = authRepository.authorizedToken()
            if (authToken == null) {
                _isLoading.value = false
                _orders.value = emptyList()
                _error.value = "Your session expired. Sign in again to see your orders."
                return@launch
            }
            try {
                val anonKey = BuildConfig.SUPABASE_ANON_KEY
                val response = api.getOrders(
                    apiKey = anonKey,
                    auth = "Bearer $authToken",
                    customerId = "eq.${session.userId}"
                )
                val body = response.body()
                if (response.isSuccessful && body != null) {
                    val saved = loadSavings(anonKey, authToken, session.userId)
                    _orders.value = body.map { order ->
                        OrderView(
                            id = order.id,
                            publicOrderNumber = order.public_order_number,
                            status = order.status,
                            itemSubtotalPaise = order.item_subtotal_paise,
                            discountPaise = order.discount_paise,
                            deliveryFeePaise = order.delivery_fee_paise,
                            taxPaise = order.tax_paise,
                            grandTotalPaise = order.grand_total_paise,
                            couponCode = order.coupon_code,
                            savedPaise = saved[order.id] ?: 0L,
                            createdAt = formatDate(order.created_at),
                            createdAtRaw = order.created_at,
                            acceptedAtRaw = order.accepted_at,
                            deliveredAtRaw = order.delivered_at,
                            items = order.order_items.orEmpty().mapIndexed { index, item ->
                                OrderItemView(
                                    id = "${item.product_id ?: item.name_snapshot}-$index-${item.qty_base}",
                                    name = item.name_snapshot,
                                    qty = item.qty_base,
                                    lineTotalPaise = item.line_total_paise,
                                    quantityType = item.quantity_type_snapshot,
                                    unitLabel = item.unit_label_snapshot,
                                    removed = !item.removed_at.isNullOrBlank(),
                                    removedReason = item.removed_reason,
                                    imagePath = item.products?.image_path,
                                    productId = item.product_id,
                                    unitPricePaise = item.unit_price_paise,
                                    isFreeItem = item.is_free_item,
                                    priceBasisQty = item.price_basis_qty_snapshot
                                )
                            }
                        )
                    }
                } else {
                    val message = response.apiErrorMessage("Could not load orders. Please try again.")
                    if (_orders.value.isEmpty()) {
                        _error.value = message
                    } else {
                        _refreshError.value = message
                    }
                }
            } catch (e: Exception) {
                val message = "Could not load orders. Check your connection and try again."
                if (_orders.value.isEmpty()) {
                    _error.value = message
                } else {
                    _refreshError.value = message
                }
            } finally {
                _isLoading.value = false
            }
        }
    }

    /** Extra information only: if it cannot be read, the orders are shown without it. */
    private suspend fun loadSavings(anonKey: String, token: String, userId: String): Map<String, Long> =
        try {
            api.getOrderSavings(anonKey, "Bearer $token", "eq.$userId")
                .body().orEmpty().associate { it.id to it.saved_paise }
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            emptyMap()
        }

    suspend fun cancelOrder(orderId: String, reason: String?): CancelOrderResult {
        val authToken = authRepository.authorizedToken()
            ?: return CancelOrderResult.Failure("Sign in again to cancel this order.")
        _isCancelling.value = true
        return try {
            val response = api.cancelMyOrder(
                apiKey = BuildConfig.SUPABASE_ANON_KEY,
                auth = "Bearer $authToken",
                body = CancelOrderRequest(
                    p_order_id = orderId,
                    p_reason = reason?.trim()?.ifBlank { null }
                )
            )
            val body = response.body()
            when {
                !response.isSuccessful -> CancelOrderResult.Failure(
                    response.apiErrorMessage("Could not cancel the order. Please try again.")
                )
                body == null -> CancelOrderResult.Failure("Could not cancel the order. Please try again.")
                body.error != null -> CancelOrderResult.Failure(body.message ?: body.error)
                body.success == true -> {
                    fetchOrders()
                    CancelOrderResult.Success
                }
                else -> CancelOrderResult.Failure(body.message ?: "Could not cancel the order.")
            }
        } catch (e: Exception) {
            CancelOrderResult.Failure("Could not reach the store. Check your connection and try again.")
        } finally {
            _isCancelling.value = false
        }
    }

    // ---- Modify order before acceptance ------------------------------------------------

    /** Load the product rules for the active items and open the item editor. */
    fun startEditing(order: OrderView) {
        if (!order.canEdit) return
        val active = order.items.filter { !it.removed && !it.isFreeItem }
        val free = order.items.filter { !it.removed && it.isFreeItem }
        val withProduct = active.filter { !it.productId.isNullOrBlank() }
        val withoutProduct = active.filter { it.productId.isNullOrBlank() }
        val original = LinkedHashMap<String, Long>()
        withProduct.forEach { item ->
            val pid = item.productId ?: return@forEach
            original[pid] = (original[pid] ?: 0L) + item.qty
        }
        _editState.value = OrderEditState(
            orderId = order.id,
            quantities = LinkedHashMap(original),
            originalQuantities = original,
            freeItems = free,
            unavailableItems = withoutProduct,
            isLoadingProducts = withProduct.isNotEmpty()
        )
        if (withProduct.isEmpty()) return

        viewModelScope.launch {
            val authToken = authRepository.authorizedToken()
            if (authToken == null) {
                _editState.update { current ->
                    if (current?.orderId != order.id) current
                    else current.copy(
                        isLoadingProducts = false,
                        productsError = "Sign in again to edit this order."
                    )
                }
                return@launch
            }
            try {
                val response = api.getProductRulesByIds(
                    apiKey = BuildConfig.SUPABASE_ANON_KEY,
                    auth = "Bearer $authToken",
                    idFilter = "in.(${original.keys.joinToString(",")})"
                )
                val body = response.body()
                if (!response.isSuccessful || body == null) {
                    _editState.update { current ->
                        if (current?.orderId != order.id) current
                        else current.copy(
                            isLoadingProducts = false,
                            productsError = response.apiErrorMessage(
                                "Could not load item details. Please try again."
                            )
                        )
                    }
                    return@launch
                }
                val products = LinkedHashMap<String, EditableProduct>()
                body.forEach { products[it.id] = it.toEditableProduct() }
                val missingIds = original.keys.filter { it !in products }
                val missingItems = withProduct.filter {
                    it.productId != null && it.productId in missingIds
                }
                val quantities = LinkedHashMap<String, Long>()
                original.forEach { (pid, qty) ->
                    if (pid in products) quantities[pid] = qty
                }
                _editState.update { current ->
                    if (current?.orderId != order.id) current
                    else current.copy(
                        quantities = quantities,
                        products = products,
                        unavailableItems = withoutProduct + missingItems,
                        isLoadingProducts = false,
                        productsError = null
                    )
                }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                _editState.update { current ->
                    if (current?.orderId != order.id) current
                    else current.copy(
                        isLoadingProducts = false,
                        productsError = "Could not reach the store. Check your connection and try again."
                    )
                }
            }
        }
    }

    fun cancelEditing() {
        _editState.value = null
    }

    fun decrementEditItem(productId: String) {
        _editState.update { state ->
            if (state == null) return@update null
            val product = state.products[productId] ?: return@update state
            val current = state.quantities[productId] ?: return@update state
            val next = current - product.step
            if (next < product.minValidQty) return@update state
            state.copy(
                quantities = LinkedHashMap(state.quantities).apply { put(productId, next) },
                error = null
            )
        }
    }

    fun incrementEditItem(productId: String) {
        _editState.update { state ->
            if (state == null) return@update null
            val product = state.products[productId] ?: return@update state
            val current = state.quantities[productId] ?: return@update state
            if (!product.canUseWithOriginal(state.originalQuantities[productId] ?: 0L)) {
                return@update state
            }
            val next = current + product.step
            val max = maxEditableQty(product, state.originalQuantities[productId] ?: 0L)
            if (next > max) return@update state
            state.copy(
                quantities = LinkedHashMap(state.quantities).apply { put(productId, next) },
                error = null
            )
        }
    }

    /**
     * Set a loose item's weight from the weight picker. Returns false, leaving the order as it
     * was, when the weight is off-step, under the minimum or more than the shelf allows; the
     * server re-checks all of this on save.
     */
    fun setEditItemQuantity(productId: String, qty: Long): Boolean {
        var applied = false
        _editState.update { state ->
            if (state == null) return@update null
            val product = state.products[productId] ?: return@update state
            if (productId !in state.quantities) return@update state
            val original = state.originalQuantities[productId] ?: 0L
            val valid = qty >= product.minValidQty &&
                qty % product.step == 0L &&
                qty <= maxEditableQty(product, original) &&
                (qty <= original || product.canUseWithOriginal(original))
            if (!valid) return@update state
            applied = true
            state.copy(
                quantities = LinkedHashMap(state.quantities).apply { put(productId, qty) },
                error = null
            )
        }
        return applied
    }

    fun removeEditItem(productId: String) {
        _editState.update { state ->
            if (state == null) return@update null
            val quantities = LinkedHashMap(state.quantities).apply { remove(productId) }
            state.copy(quantities = quantities, error = null)
        }
    }

    /** Add a product from the active catalogue at its minimum valid quantity. */
    fun addEditItem(productId: String) {
        _editState.update { state ->
            if (state == null) return@update null
            if (productId in state.quantities) return@update state
            val product = state.catalogue.firstOrNull { it.id == productId }
                ?: state.products[productId]
                ?: return@update state
            val initial = product.minValidQty
            if (!product.active || !product.available || initial > product.stockQty) {
                return@update state
            }
            val cap = product.maxQty?.takeIf { it > 0 }
            if (cap != null && initial > cap) return@update state
            val quantities = LinkedHashMap(state.quantities).apply { put(productId, initial) }
            val products = LinkedHashMap(state.products).apply { put(productId, product) }
            state.copy(
                quantities = quantities,
                products = products,
                unavailableItems = state.unavailableItems.filterNot {
                    it.productId == productId
                },
                error = null
            )
        }
    }

    fun loadEditCatalogue() {
        val state = _editState.value ?: return
        if (state.isCatalogueLoading || state.hasCatalogue) return
        _editState.update { current ->
            if (current?.orderId != state.orderId) current
            else current.copy(isCatalogueLoading = true, catalogueError = null)
        }
        viewModelScope.launch {
            val authToken = authRepository.authorizedToken()
            if (authToken == null) {
                _editState.update { current ->
                    if (current?.orderId != state.orderId) current
                    else current.copy(
                        isCatalogueLoading = false,
                        catalogueError = "Sign in again to add items."
                    )
                }
                return@launch
            }
            try {
                val response = api.getEditableOrderProducts(
                    apiKey = BuildConfig.SUPABASE_ANON_KEY,
                    auth = "Bearer $authToken"
                )
                val body = response.body()
                if (!response.isSuccessful || body == null) {
                    _editState.update { current ->
                        if (current?.orderId != state.orderId) current
                        else current.copy(
                            isCatalogueLoading = false,
                            catalogueError = response.apiErrorMessage(
                                "Could not load the catalogue. Please try again."
                            )
                        )
                    }
                    return@launch
                }
                val catalogue = body.map { it.toEditableProduct() }
                    .filter { it.active && it.available && it.stockQty > 0 }
                _editState.update { current ->
                    if (current?.orderId != state.orderId) current
                    else current.copy(
                        catalogue = catalogue,
                        isCatalogueLoading = false,
                        catalogueError = null,
                        hasCatalogue = true
                    )
                }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                _editState.update { current ->
                    if (current?.orderId != state.orderId) current
                    else current.copy(
                        isCatalogueLoading = false,
                        catalogueError = "Could not reach the store. Check your connection and try again."
                    )
                }
            }
        }
    }

    /** Send the edited item list to modify_order_items; the server re-quotes everything. */
    fun saveOrderEdit() {
        val state = _editState.value ?: return
        if (state.isSaving || state.isLoadingProducts) return
        if (state.quantities.isEmpty()) {
            _editState.update {
                it?.copy(error = "Keep at least one item in your order.")
            }
            return
        }
        for ((pid, qty) in state.quantities) {
            val product = state.products[pid] ?: continue
            val originalQty = state.originalQuantities[pid] ?: 0L
            if (!product.active || !product.available) {
                _editState.update {
                    it?.copy(error = "${product.name} is no longer available. Remove it to continue.")
                }
                return
            }
            val cap = product.maxQty?.takeIf { it > 0 }
            if (qty < product.minValidQty ||
                (cap != null && qty > cap) ||
                qty > product.stockQty + originalQty
            ) {
                _editState.update {
                    it?.copy(error = "Check the quantity for ${product.name}.")
                }
                return
            }
        }
        val items = state.quantities.map { (pid, qty) ->
            CartItemRequest(product_id = pid, qty_base = qty)
        }
        _editState.update { it?.copy(isSaving = true, error = null) }
        viewModelScope.launch {
            val authToken = authRepository.authorizedToken()
            if (authToken == null) {
                _editState.update { current ->
                    if (current?.orderId != state.orderId) current
                    else current.copy(
                        isSaving = false,
                        error = "Sign in again to edit this order."
                    )
                }
                return@launch
            }
            try {
                val response = api.modifyOrderItems(
                    apiKey = BuildConfig.SUPABASE_ANON_KEY,
                    auth = "Bearer $authToken",
                    body = ModifyOrderItemsRequest(
                        p_order_id = state.orderId,
                        p_items = items,
                        p_reason = "Modified by customer"
                    )
                )
                val body = response.body()
                val failure = when {
                    !response.isSuccessful -> response.apiErrorMessage(
                        "Could not update the order. Please try again."
                    )
                    body == null -> "Could not update the order. Please try again."
                    body.error != null -> body.message ?: body.error
                    body.success != true -> body.message ?: "Could not update the order."
                    else -> null
                }
                if (failure != null) {
                    _editState.update { current ->
                        if (current?.orderId != state.orderId) current
                        else current.copy(isSaving = false, error = failure)
                    }
                    // The usual reason is that the store accepted the order meanwhile; reload so
                    // the screen shows that instead of inviting another try.
                    fetchOrders()
                    return@launch
                }
                val warning = body?.warning?.takeIf { it.isNotBlank() }
                _editState.value = null
                _editFeedback.value = if (warning != null) {
                    "Order updated. $warning"
                } else {
                    "Order updated."
                }
                fetchOrders()
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                _editState.update { current ->
                    if (current?.orderId != state.orderId) current
                    else current.copy(
                        isSaving = false,
                        error = "Could not reach the store. Check your connection and try again."
                    )
                }
            }
        }
    }

    private fun Response<*>.apiErrorMessage(fallback: String): String {
        val raw = errorBody()?.string().orEmpty()
        val parsed = runCatching {
            Json { ignoreUnknownKeys = true }.decodeFromString<ApiErrorResponse>(raw)
        }.getOrNull()
        // PGRST codes are the API layer's own (a missing function, a bad request shape). Their
        // text names database objects and is not for customers.
        if (parsed?.code?.startsWith("PGRST") == true) return fallback
        return parsed?.message
            ?: parsed?.error
            ?: parsed?.msg
            ?: fallback
    }

    private fun formatDate(dateStr: String): String {
        return formatOrderTimestamp(dateStr, "d MMM yyyy")
            ?: if (dateStr.length >= 10) dateStr.substring(0, 10) else dateStr
    }
}

/** Formats an ISO-8601 Supabase timestamp in the device timezone. */
fun formatOrderTimestamp(raw: String?, pattern: String = "d MMM, h:mm a"): String? {
    if (raw.isNullOrBlank() || raw.length < 19) return null
    return try {
        val input = SimpleDateFormat("yyyy-MM-dd'T'HH:mm:ss", Locale.US).apply {
            timeZone = TimeZone.getTimeZone("UTC")
            isLenient = false
        }
        val date = input.parse(raw.substring(0, 19)) ?: return null
        SimpleDateFormat(pattern, Locale.getDefault()).format(date)
    } catch (e: Exception) {
        null
    }
}

@Serializable
private data class ApiErrorResponse(
    val code: String? = null,
    val error: String? = null,
    val message: String? = null,
    val msg: String? = null
)

data class OrderView(
    val id: String,
    val publicOrderNumber: String,
    val status: String,
    val itemSubtotalPaise: Long? = null,
    val discountPaise: Long? = null,
    val deliveryFeePaise: Long? = null,
    val taxPaise: Long? = null,
    val grandTotalPaise: Long,
    val couponCode: String? = null,
    val savedPaise: Long = 0,
    val items: List<OrderItemView> = emptyList(),
    val createdAt: String,
    val createdAtRaw: String? = null,
    val acceptedAtRaw: String? = null,
    val deliveredAtRaw: String? = null
) {
    val canCancel: Boolean
        get() = orderActionFor(status) == OrderAction.MODIFY
    val canEdit: Boolean
        get() = orderActionFor(status) == OrderAction.MODIFY
    val hasRemovedItems: Boolean
        get() = items.any { it.removed }
}

data class OrderItemView(
    val id: String,
    val name: String,
    val qty: Long,
    val lineTotalPaise: Long,
    val quantityType: String?,
    val unitLabel: String?,
    val removed: Boolean,
    val removedReason: String?,
    val imagePath: String? = null,
    val productId: String? = null,
    val unitPricePaise: Long? = null,
    val isFreeItem: Boolean = false,
    val priceBasisQty: Long? = null
)

/** Latest product rules used while editing a pending order's items. */
data class EditableProduct(
    val id: String,
    val name: String,
    val quantityType: String,
    val pricePaise: Long,
    val priceBasisQty: Long,
    val unitLabel: String,
    val packSizeLabel: String?,
    val stepQty: Long,
    val minQty: Long,
    val maxQty: Long?,
    val stockQty: Long,
    val active: Boolean,
    val available: Boolean
) {
    val isWeighted: Boolean
        get() = quantityType.equals("WEIGHTED", ignoreCase = true)
    val step: Long
        get() = if (isWeighted) maxOf(1L, stepQty) else 1L
    val minValidQty: Long
        get() = if (isWeighted) {
            val min = maxOf(1L, minQty)
            ((min + step - 1) / step) * step
        } else {
            maxOf(1L, minQty)
        }
    val packLabel: String
        get() = packSizeLabel?.takeIf { it.isNotBlank() }?.let(::tidyMeasure)
            ?: if (isWeighted) formatWeightGrams(maxOf(1L, priceBasisQty)) else unitLabel.ifBlank { "pack" }
    val priceLabel: String
        get() = "${formatRupees(pricePaise)} / $packLabel"

    fun displayQty(qty: Long): String = when {
        isWeighted -> formatWeightGrams(qty)
        !unitLabel.isNullOrBlank() -> "$qty × $unitLabel"
        else -> "$qty pack"
    }

    /** Existing order quantities can use stock that this order already reserved. */
    fun canUseWithOriginal(originalQty: Long): Boolean {
        if (!active || !available) return false
        return stockQty + maxOf(0L, originalQty) > 0L
    }
}

fun maxEditableQty(product: EditableProduct, originalQty: Long): Long {
    val shelf = maxOf(0L, product.stockQty) + maxOf(0L, originalQty)
    val cap = product.maxQty?.takeIf { it > 0 }
    return if (cap != null) minOf(cap, shelf) else shelf
}

/** State of the customer's in-progress order item edit. */
data class OrderEditState(
    val orderId: String,
    val quantities: Map<String, Long> = emptyMap(),
    val products: Map<String, EditableProduct> = emptyMap(),
    val originalQuantities: Map<String, Long> = emptyMap(),
    val freeItems: List<OrderItemView> = emptyList(),
    val unavailableItems: List<OrderItemView> = emptyList(),
    val isLoadingProducts: Boolean = false,
    val productsError: String? = null,
    val isSaving: Boolean = false,
    val error: String? = null,
    val catalogue: List<EditableProduct> = emptyList(),
    val isCatalogueLoading: Boolean = false,
    val catalogueError: String? = null,
    val hasCatalogue: Boolean = false
) {
    val canSave: Boolean
        get() = !isLoadingProducts && productsError == null && !isSaving &&
            quantities.isNotEmpty()

    /** Whether saving would change anything; dropping an unavailable item counts. */
    val hasChanges: Boolean
        get() = quantities != originalQuantities || unavailableItems.isNotEmpty()

    fun canDecrement(productId: String): Boolean {
        val product = products[productId] ?: return false
        val qty = quantities[productId] ?: return false
        if (product.minValidQty <= 0) return false
        return qty - product.step >= product.minValidQty
    }

    fun canIncrement(productId: String): Boolean {
        val product = products[productId] ?: return false
        val qty = quantities[productId] ?: return false
        val originalQty = originalQuantities[productId] ?: 0L
        if (!product.canUseWithOriginal(originalQty)) return false
        return qty + product.step <= maxEditableQty(product, originalQty)
    }
}

private fun ProductResponse.toEditableProduct(): EditableProduct = EditableProduct(
    id = id,
    name = name,
    quantityType = quantity_type,
    pricePaise = price_paise,
    priceBasisQty = price_basis_qty,
    unitLabel = unit_label,
    packSizeLabel = pack_size_label,
    stepQty = step_qty,
    minQty = min_qty,
    maxQty = max_qty,
    stockQty = stock_qty,
    active = active,
    available = available
)
