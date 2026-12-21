package com.balaji.provision.data.repository

import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.edit
import com.balaji.provision.BuildConfig
import com.balaji.provision.data.auth.AuthRepository
import com.balaji.provision.data.network.AddressRequest
import com.balaji.provision.data.network.CartItemRequest
import com.balaji.provision.data.network.ListAvailableCouponsRequest
import com.balaji.provision.data.network.PlaceOrderPayload
import com.balaji.provision.data.network.PlaceOrderRequest
import com.balaji.provision.data.network.PlaceOrderResponse
import com.balaji.provision.data.network.QuoteCartRequest
import com.balaji.provision.data.network.QuoteCartResponse
import com.balaji.provision.data.network.SupabaseApi
import com.balaji.provision.domain.model.AvailableCoupon
import com.balaji.provision.domain.model.AvailableCouponsResult
import com.balaji.provision.domain.model.Cart
import com.balaji.provision.domain.model.CartItem
import com.balaji.provision.domain.model.QuoteBreakdown
import dagger.Module
import dagger.Provides
import dagger.hilt.InstallIn
import dagger.hilt.components.SingletonComponent
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.serialization.Serializable
import kotlinx.serialization.builtins.ListSerializer
import kotlinx.serialization.json.Json
import retrofit2.Response
import java.util.UUID
import javax.inject.Inject
import javax.inject.Named
import javax.inject.Singleton

@Module
@InstallIn(SingletonComponent::class)
object CartModule {
    
    @Provides
    @Singleton
    fun provideCartRepository(
        api: SupabaseApi,
        authRepository: AuthRepository,
        dataStore: DataStore<Preferences>,
        @Named("cartItemsKey") cartItemsKey: Preferences.Key<String>
    ): CartRepository = CartRepositoryImpl(api, authRepository, dataStore, cartItemsKey)
}

@Singleton
class CartRepositoryImpl @Inject constructor(
    private val api: SupabaseApi,
    private val authRepository: AuthRepository,
    private val dataStore: DataStore<Preferences>,
    @Named("cartItemsKey") private val cartItemsKey: Preferences.Key<String>
) : CartRepository {

    private val cartLock = Any()
    private val inMemoryCartItems = mutableListOf<CartItem>()
    private val json = Json { ignoreUnknownKeys = true }
    private val persistMutex = Mutex()
    private val cartItemsSerializer = ListSerializer(CartItem.serializer())

    private var pendingOrderKey: String? = null
    private var pendingOrderSignature: String? = null

    @Volatile private var pendingCouponCode: String? = null

    /** Delivery PIN used by the quote; null until an address is chosen. */
    @Volatile private var deliveryPin: String? = null

    /**
     * Drop point of the selected address. It lets the quote resolve the same delivery
     * area the order will, so the cart cannot show one fee and the order another. Kept
     * apart from [deliveryPin] because the PIN decides deliverability while this only
     * selects a price.
     */
    @Volatile private var deliveryPoint: Pair<Double, Double>? = null

    private val _cartFlow = MutableStateFlow<Cart>(Cart.empty())
    override val cartFlow: StateFlow<Cart> = _cartFlow.asStateFlow()

    private val _quoteFlow = MutableStateFlow<QuoteBreakdown?>(null)
    override val quoteFlow: StateFlow<QuoteBreakdown?> = _quoteFlow.asStateFlow()

    private val quoteScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private var quoteJob: Job? = null
    @Volatile private var quoteVersion = 0L

    @Volatile private var hasLocalMutations = false

    init {
        quoteScope.launch { restorePersistedCart() }
    }

    private suspend fun restorePersistedCart() {
        val restored = try {
            dataStore.data.first()[cartItemsKey]?.let { raw ->
                json.decodeFromString(cartItemsSerializer, raw)
            }.orEmpty()
        } catch (_: Exception) {
            emptyList()
        }
        val applied = synchronized(cartLock) {
            if (hasLocalMutations || inMemoryCartItems.isNotEmpty()) {
                false
            } else {
                inMemoryCartItems.addAll(
                    restored.filter { it.productId.isNotBlank() && it.qtyBase > 0 }
                )
                true
            }
        }
        if (applied && inMemoryCartItems.isNotEmpty()) {
            notifyStateChanged()
            scheduleQuoteRefresh()
        }
    }

    private suspend fun persistCart() {
        val snapshot = synchronized(cartLock) { inMemoryCartItems.toList() }
        try {
            persistMutex.withLock {
                dataStore.edit { prefs ->
                    if (snapshot.isEmpty()) {
                        prefs.remove(cartItemsKey)
                    } else {
                        prefs[cartItemsKey] = json.encodeToString(cartItemsSerializer, snapshot)
                    }
                }
            }
        } catch (_: Exception) {
            // A cache write failure must never break the in-memory cart.
        }
    }

    private fun notifyStateChanged() {
        val snapshot = synchronized(cartLock) { inMemoryCartItems.toList() }
        _cartFlow.value = Cart(items = snapshot)
    }

    private fun scheduleQuoteRefresh(debounceMillis: Long = 180L) {
        val snapshot = synchronized(cartLock) { inMemoryCartItems.toList() }
        quoteVersion += 1
        val version = quoteVersion
        quoteJob?.cancel()

        if (snapshot.isEmpty()) {
            _quoteFlow.value = QuoteBreakdown()
            return
        }

        quoteJob = quoteScope.launch {
            if (debounceMillis > 0) delay(debounceMillis)
            val quote = fetchQuote(snapshot)
            if (version == quoteVersion) {
                _quoteFlow.value = quote
            }
        }
    }

    private suspend fun fetchQuote(items: List<CartItem>): QuoteBreakdown? {
        return try {
            val coupon = pendingCouponCode?.trim()?.takeIf { it.isNotBlank() }
            val request = QuoteCartRequest(
                p_items = items.map { CartItemRequest(it.productId, it.qtyBase) },
                p_coupon_code = coupon,
                p_pin_code = deliveryPin,
                p_free_item_id = pendingFreeItemId?.takeIf { coupon != null },
                p_lat = deliveryPoint?.first,
                p_lng = deliveryPoint?.second
            )
            val anonKey = BuildConfig.SUPABASE_ANON_KEY
            // Personal reward coupons are owned by the signed-in customer, so the quote
            // must carry their access token. Signed-out browsing still works anonymously.
            val authToken = authRepository.authorizedToken() ?: anonKey
            val response = api.quoteCart(
                apiKey = anonKey,
                auth = "Bearer $authToken",
                body = request
            )
            if (response.isSuccessful) {
                val mapped = response.body()?.let { mapToQuoteBreakdown(it) }
                // A rejected coupon must never linger into place_order; clear it if the
                // customer has not already replaced it with a newer code.
                if (coupon != null && mapped != null &&
                    (!mapped.couponApplied || !mapped.couponError.isNullOrBlank()) &&
                    pendingCouponCode?.trim()?.takeIf { it.isNotBlank() } == coupon
                ) {
                    pendingCouponCode = null
                    pendingFreeItemId = null
                }
                mapped
            } else {
                val err = response.errorBody()?.string()
                android.util.Log.e("CartRepository", "Quote calculation failed HTTP ${response.code()}: $err")
                null
            }
        } catch (e: Exception) {
            android.util.Log.e("CartRepository", "Quote calculation exception", e)
            null
        }
    }

    override fun refreshQuote() {
        scheduleQuoteRefresh(debounceMillis = 0L)
    }

    override suspend fun getCart(): Cart = _cartFlow.value

    override suspend fun addItem(item: CartItem): Cart {
        synchronized(cartLock) {
            hasLocalMutations = true
            val existingIndex = inMemoryCartItems.indexOfFirst { it.productId == item.productId }
            if (existingIndex >= 0) {
                val existing = inMemoryCartItems[existingIndex]
                inMemoryCartItems[existingIndex] = existing.copy(qtyBase = existing.qtyBase + item.qtyBase)
            } else {
                inMemoryCartItems.add(item)
            }
        }
        notifyStateChanged()
        persistCart()
        scheduleQuoteRefresh()
        return _cartFlow.value
    }

    /**
     * Adds a whole shopping list in one pass: one state emission, one cache write and one
     * quote request instead of one per line, so a ten-row list cannot race itself into ten
     * conflicting server quotes.
     */
    override suspend fun addItems(items: List<CartItem>): Cart {
        val valid = items.filter { it.productId.isNotBlank() && it.qtyBase > 0 }
        if (valid.isEmpty()) return _cartFlow.value
        synchronized(cartLock) {
            hasLocalMutations = true
            valid.forEach { item ->
                val existingIndex = inMemoryCartItems.indexOfFirst { it.productId == item.productId }
                if (existingIndex >= 0) {
                    val existing = inMemoryCartItems[existingIndex]
                    inMemoryCartItems[existingIndex] =
                        existing.copy(qtyBase = existing.qtyBase + item.qtyBase)
                } else {
                    inMemoryCartItems.add(item)
                }
            }
        }
        notifyStateChanged()
        persistCart()
        scheduleQuoteRefresh()
        return _cartFlow.value
    }

    override suspend fun updateQuantity(productId: String, qtyBase: Long): Cart {
        synchronized(cartLock) {
            hasLocalMutations = true
            if (qtyBase <= 0) {
                inMemoryCartItems.removeAll { it.productId == productId }
            } else {
                val index = inMemoryCartItems.indexOfFirst { it.productId == productId }
                if (index >= 0) {
                    inMemoryCartItems[index] = CartItem(productId, qtyBase)
                } else {
                    inMemoryCartItems.add(CartItem(productId, qtyBase))
                }
            }
        }
        notifyStateChanged()
        persistCart()
        scheduleQuoteRefresh()
        return _cartFlow.value
    }

    override suspend fun removeItem(productId: String): Cart {
        synchronized(cartLock) {
            hasLocalMutations = true
            inMemoryCartItems.removeAll { it.productId == productId }
        }
        notifyStateChanged()
        persistCart()
        scheduleQuoteRefresh()
        return _cartFlow.value
    }

    override suspend fun clearCart() {
        synchronized(cartLock) {
            hasLocalMutations = true
            inMemoryCartItems.clear()
        }
        pendingOrderKey = null
        pendingOrderSignature = null
        pendingCouponCode = null
        pendingFreeItemId = null
        notifyStateChanged()
        persistCart()
        scheduleQuoteRefresh()
    }

    override suspend fun placeOrderRemote(address: AddressRequest, customerNote: String?): PlaceOrderResult {
        val items = synchronized(cartLock) {
            inMemoryCartItems.map { CartItemRequest(it.productId, it.qtyBase) }
        }
        if (items.isEmpty()) return PlaceOrderResult.Failure("Your cart is empty.")

        val authToken = authRepository.authorizedToken()
            ?: return PlaceOrderResult.Failure("Sign in to place your order.")

        val anonKey = BuildConfig.SUPABASE_ANON_KEY
        // Only send a coupon the latest quote confirmed applied. A removed, invalid or
        // still-failing code must not block the order.
        val pendingCode = pendingCouponCode?.trim()?.takeIf { it.isNotBlank() }
        val latestQuote = _quoteFlow.value
        val appliedCoupon = pendingCode?.takeIf { code ->
            latestQuote?.couponApplied == true &&
                latestQuote.couponCode?.trim()?.equals(code, ignoreCase = true) == true
        }
        val payload = PlaceOrderPayload(
            items = items,
            address = address,
            payment_method = "cod",
            customer_note = customerNote,
            coupon_code = appliedCoupon,
            free_item_product_id = pendingFreeItemId
                ?.trim()
                ?.takeIf { it.isNotBlank() && appliedCoupon != null }
        )

        // Reuse the key for retries of the exact same order so a lost response
        // cannot create a second order. A changed payload gets a fresh key.
        val signature = payload.toString()
        if (pendingOrderKey == null || pendingOrderSignature != signature) {
            pendingOrderKey = "CHK-" + UUID.randomUUID()
            pendingOrderSignature = signature
        }
        val request = PlaceOrderRequest(
            p_payload = payload,
            p_idempotency_key = pendingOrderKey.orEmpty()
        )

        return try {
            val response = api.placeOrder(apiKey = anonKey, auth = "Bearer $authToken", body = request)
            val body = response.body()
            when {
                !response.isSuccessful -> {
                    if (response.code() < 500) clearPendingOrderAttempt()
                    PlaceOrderResult.Failure(response.apiErrorMessage())
                }
                body == null ->
                    PlaceOrderResult.Failure("The store did not confirm your order. Please try again.")
                body.error != null -> {
                    clearPendingOrderAttempt()
                    PlaceOrderResult.Failure(body.message ?: body.error)
                }
                body.order_id.isNullOrBlank() || body.public_order_number.isNullOrBlank() -> {
                    clearPendingOrderAttempt()
                    PlaceOrderResult.Failure("The store did not confirm your order. Please try again.")
                }
                else -> {
                    clearPendingOrderAttempt()
                    PlaceOrderResult.Success(body)
                }
            }
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            PlaceOrderResult.Failure("Could not reach the store. Check your connection and try again.")
        }
    }

    private fun clearPendingOrderAttempt() {
        pendingOrderKey = null
        pendingOrderSignature = null
    }

    private fun Response<*>.apiErrorMessage(): String {
        val raw = errorBody()?.string().orEmpty()
        val parsed = runCatching {
            Json { ignoreUnknownKeys = true }.decodeFromString<ApiErrorResponse>(raw)
        }.getOrNull()
        return parsed?.message
            ?: parsed?.error_description
            ?: parsed?.error
            ?: "The request could not be completed. Please try again."
    }

    /** Gift picked from a free-item coupon's pool. Cleared whenever the coupon changes. */
    private var pendingFreeItemId: String? = null

    override fun applyCoupon(code: String) {
        val clean = code.trim().uppercase()
        if (clean.isBlank()) {
            removeCoupon()
            return
        }
        pendingCouponCode = clean
        // A new coupon brings a new pool, so any earlier gift choice is void.
        pendingFreeItemId = null
        scheduleQuoteRefresh(debounceMillis = 0L)
    }

    override fun removeCoupon() {
        pendingCouponCode = null
        pendingFreeItemId = null
        scheduleQuoteRefresh(debounceMillis = 0L)
    }

    override suspend fun fetchAvailableCoupons(): AvailableCouponsResult {
        val authToken = authRepository.authorizedToken()
            ?: return AvailableCouponsResult(error = "Sign in to see your coupons.")
        val items = synchronized(cartLock) {
            inMemoryCartItems.map { CartItemRequest(it.productId, it.qtyBase) }
        }
        return try {
            val response = api.listAvailableCoupons(
                apiKey = BuildConfig.SUPABASE_ANON_KEY,
                auth = "Bearer $authToken",
                body = ListAvailableCouponsRequest(
                    p_items = items,
                    p_pin_code = deliveryPin,
                    p_lat = deliveryPoint?.first,
                    p_lng = deliveryPoint?.second
                )
            )
            val body = response.body()
            when {
                !response.isSuccessful -> AvailableCouponsResult(
                    error = response.apiErrorMessage()
                )
                body == null -> AvailableCouponsResult(
                    error = "Could not load coupons. Please try again."
                )
                body.error != null -> AvailableCouponsResult(
                    error = body.message ?: body.error
                )
                else -> AvailableCouponsResult(
                    coupons = body.coupons.map { c ->
                        AvailableCoupon(
                            code = c.code,
                            description = c.description,
                            discountType = c.discount_type,
                            discountValue = c.discount_value,
                            minOrderPaise = c.min_order_paise,
                            maxDiscountPaise = c.max_discount_paise,
                            expiresAt = c.expires_at,
                            ownerOnly = c.owner_only,
                            source = c.source,
                            eligible = c.eligible,
                            discountPaise = c.discount_paise,
                            displayAmountPaise = c.display_amount_paise,
                            deliverySavingsPaise = c.delivery_savings_paise,
                            showAsRupees = c.show_as_rupees,
                            reason = c.reason,
                            freeItemOptions = c.free_item_options.map { it ->
                                QuoteBreakdown.FreeItemOption(
                                    productId = it.product_id,
                                    name = it.name,
                                    imagePath = it.image_path,
                                    displayQty = it.display_qty,
                                    regularPricePaise = it.regular_price_paise,
                                    claimable = it.claimable
                                )
                            }
                        )
                    }
                )
            }
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            android.util.Log.e("CartRepository", "Available coupons load failed", e)
            AvailableCouponsResult(
                error = "Could not reach the store. Check your connection and try again."
            )
        }
    }

    override fun selectFreeItem(productId: String?) {
        val clean = productId?.trim()?.takeIf { it.isNotBlank() }
        if (clean == pendingFreeItemId) return
        pendingFreeItemId = clean
        scheduleQuoteRefresh(debounceMillis = 0L)
    }

    override fun setDeliveryPin(code: String?) {
        val clean = code?.trim()?.takeIf { it.isNotBlank() }
        if (clean == deliveryPin) return
        deliveryPin = clean
        // The PIN decides the fee and the free-delivery threshold, and a coupon can be
        // limited to PINs, so the cart has to re-quote when the address changes.
        scheduleQuoteRefresh(debounceMillis = 0L)
    }

    override fun setDeliveryLocation(lat: Double?, lng: Double?) {
        val point = if (lat != null && lng != null) lat to lng else null
        if (point == deliveryPoint) return
        deliveryPoint = point
        // A saved address can move to a different delivery area while keeping the same
        // PIN, so the quote has to be recomputed from the new spot.
        scheduleQuoteRefresh(debounceMillis = 0L)
    }

    private fun mapToQuoteBreakdown(response: QuoteCartResponse): QuoteBreakdown {
        return QuoteBreakdown(
            lines = response.lines.map { l ->
                QuoteBreakdown.Line(
                    productId = l.product_id,
                    name = l.name,
                    qtyBase = l.qty_base,
                    displayQty = l.display_qty,
                    unitPricePaise = l.unit_price_paise,
                    lineTotalPaise = l.line_total_paise,
                    available = l.available,
                    error = l.error,
                    isFreeItem = l.is_free_item,
                    mrpSavingsPaise = l.mrp_savings_paise
                )
            },
            savedPaise = response.saved_paise,
            itemSubtotalPaise = response.item_subtotal_paise,
            discountPaise = response.discount_paise,
            deliveryFeePaise = response.delivery_fee_paise,
            feeRuleNote = response.fee_rule_note,
            taxPaise = response.tax_paise,
            grandTotalPaise = response.grand_total_paise,
            belowChargeThreshold = response.below_charge_threshold,
            amountToFreeDelivery = response.amount_to_free_delivery,
            couponCode = response.coupon_code,
            couponApplied = response.coupon_applied,
            couponError = response.coupon_error,
            freeItemOptions = response.free_item_options.map {
                QuoteBreakdown.FreeItemOption(
                    productId = it.product_id,
                    name = it.name,
                    imagePath = it.image_path,
                    displayQty = it.display_qty,
                    regularPricePaise = it.regular_price_paise,
                    claimable = it.claimable
                )
            },
            freeItemSelectedId = response.free_item_selected_id,
            freeItemSelectionRequired = response.free_item_selection_required,
            freeItemError = response.free_item_error
        )
    }
}

sealed interface PlaceOrderResult {
    data class Success(val response: PlaceOrderResponse) : PlaceOrderResult
    data class Failure(val message: String) : PlaceOrderResult
}

@Serializable
private data class ApiErrorResponse(
    val error: String? = null,
    val message: String? = null,
    val error_description: String? = null
)

interface CartRepository {
    val cartFlow: StateFlow<Cart>
    val quoteFlow: StateFlow<QuoteBreakdown?>
    fun refreshQuote() {}
    fun applyCoupon(code: String) {}
    fun removeCoupon() {}
    /** Coupons the signed-in customer can use on the current basket. */
    suspend fun fetchAvailableCoupons(): AvailableCouponsResult = AvailableCouponsResult()
    /** Pick (or clear, with null) the gift offered by a free-item coupon. */
    fun selectFreeItem(productId: String?) {}
    /** Selected delivery PIN; the quote uses its per-PIN fee when the store has one. */
    fun setDeliveryPin(code: String?) {}

    /**
     * Drop point of the selected address. Only selects which published delivery area
     * prices the order; it never decides whether the order is accepted.
     */
    fun setDeliveryLocation(lat: Double?, lng: Double?) {}
    suspend fun getCart(): Cart
    suspend fun addItem(item: CartItem): Cart
    /** Adds several lines at once, merging duplicates into one quantity and quoting once. */
    suspend fun addItems(items: List<CartItem>): Cart = items.fold(getCart()) { cart, item -> addItem(item) }
    suspend fun updateQuantity(productId: String, qtyBase: Long): Cart
    suspend fun removeItem(productId: String): Cart
    suspend fun clearCart()
    suspend fun placeOrderRemote(address: AddressRequest, customerNote: String?): PlaceOrderResult
}
