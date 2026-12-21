package com.balaji.provision.ui.cart

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.balaji.provision.data.network.AddressRequest
import com.balaji.provision.data.repository.CartRepository
import com.balaji.provision.data.repository.CatalogRepository
import com.balaji.provision.data.repository.PlaceOrderResult
import com.balaji.provision.domain.model.AvailableCoupon
import com.balaji.provision.domain.model.Cart
import com.balaji.provision.domain.model.CartItem
import com.balaji.provision.domain.model.Product
import com.balaji.provision.domain.model.QuoteBreakdown
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import javax.inject.Inject

sealed interface OrderPlacementState {
    data object Idle : OrderPlacementState
    data object Placing : OrderPlacementState
    /** [orderNumber] is what the customer sees; [orderId] is the row the store created. */
    data class Placed(val orderNumber: String, val orderId: String = "") : OrderPlacementState
    data class Failed(val message: String) : OrderPlacementState
}

/** State of the "available coupons" list shown inside the basket's coupon card. */
data class AvailableCouponsUiState(
    val isLoading: Boolean = false,
    val hasLoaded: Boolean = false,
    val coupons: List<AvailableCoupon> = emptyList(),
    val error: String? = null
)

@HiltViewModel
class CartViewModel @Inject constructor(
    private val cartRepository: CartRepository,
    private val catalogRepository: CatalogRepository
) : ViewModel() {
    
    val cart: StateFlow<Cart> = cartRepository.cartFlow
    val quote: StateFlow<QuoteBreakdown?> = cartRepository.quoteFlow

    private val _orderPlacement = MutableStateFlow<OrderPlacementState>(OrderPlacementState.Idle)
    val orderPlacement: StateFlow<OrderPlacementState> = _orderPlacement.asStateFlow()
    
    private val _isLoading = MutableStateFlow(false)
    val isLoading = _isLoading.asStateFlow()
    
    private val _error = MutableStateFlow<String?>(null)
    val error = _error.asStateFlow()

    /** The raw text the user typed in the coupon field (before Apply). */
    private val _couponInput = MutableStateFlow("")
    val couponInput: StateFlow<String> = _couponInput.asStateFlow()

    private val _availableCoupons = MutableStateFlow(AvailableCouponsUiState())
    val availableCoupons: StateFlow<AvailableCouponsUiState> = _availableCoupons.asStateFlow()
    
    fun addItem(productId: String, qtyBase: Long = 1) {
        viewModelScope.launch {
            try {
                cartRepository.addItem(CartItem(productId, qtyBase))
            } catch (e: Exception) {
                _error.value = e.message
            }
        }
    }
    
    fun updateQuantity(productId: String, qtyBase: Long) {
        viewModelScope.launch {
            try {
                if (qtyBase <= 0) {
                    cartRepository.removeItem(productId)
                } else {
                    cartRepository.updateQuantity(productId, qtyBase)
                }
            } catch (e: Exception) {
                _error.value = e.message
            }
        }
    }
    
    fun removeItem(productId: String) {
        viewModelScope.launch {
            try {
                cartRepository.removeItem(productId)
            } catch (e: Exception) {
                _error.value = e.message
            }
        }
    }
    
    fun refreshQuote() {
        cartRepository.refreshQuote()
    }

    /** Update the typed coupon code without applying it yet. Clearing it drops any pending code. */
    fun onCouponInputChange(value: String) {
        val wasBlank = _couponInput.value.isBlank()
        _couponInput.value = value
        if (value.isBlank() && !wasBlank) {
            cartRepository.removeCoupon()
        }
    }

    /** Apply the current coupon input and trigger a re-quote. */
    fun applyCoupon() {
        val code = _couponInput.value.trim()
        if (code.isEmpty()) {
            removeCoupon()
        } else {
            cartRepository.applyCoupon(code)
        }
    }

    /** Apply a code picked from the available coupons list. */
    fun applyCouponCode(code: String) {
        val clean = code.trim()
        if (clean.isEmpty()) {
            removeCoupon()
            return
        }
        _couponInput.value = clean
        cartRepository.applyCoupon(clean)
    }

    private var couponsJob: Job? = null

    /**
     * Load the signed-in customer's coupons for the current basket. A newer call replaces one
     * still running, because eligibility is per basket and the older answer is already wrong.
     */
    fun loadAvailableCoupons() {
        couponsJob?.cancel()
        _availableCoupons.value = _availableCoupons.value.copy(isLoading = true, error = null)
        couponsJob = viewModelScope.launch {
            val result = try {
                cartRepository.fetchAvailableCoupons()
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                com.balaji.provision.domain.model.AvailableCouponsResult(
                    error = "Could not load coupons. Please try again."
                )
            }
            _availableCoupons.value = AvailableCouponsUiState(
                isLoading = false,
                hasLoaded = true,
                coupons = result.coupons,
                error = result.error
            )
        }
    }

    /** Remove any applied coupon and trigger a re-quote. */
    fun removeCoupon() {
        _couponInput.value = ""
        cartRepository.removeCoupon()
    }

    /** Pick (or clear) the gift offered by an applied free-item coupon. */
    fun selectFreeItem(productId: String?) {
        cartRepository.selectFreeItem(productId)
    }

    fun findProduct(productId: String): Product? = catalogRepository.findProductById(productId)

    /**
     * Places the order from the ViewModel so the request survives rotation and
     * tab changes. The cart is cleared as soon as the store confirms it, which
     * makes a second submission of the same basket impossible.
     */
    fun placeOrder(address: AddressRequest, customerNote: String?) {
        if (_orderPlacement.value is OrderPlacementState.Placing) return
        _orderPlacement.value = OrderPlacementState.Placing
        viewModelScope.launch {
            val result = try {
                cartRepository.placeOrderRemote(address, customerNote)
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                PlaceOrderResult.Failure(e.message ?: "Could not place the order. Please try again.")
            }
            when (result) {
                is PlaceOrderResult.Success -> {
                    try {
                        cartRepository.clearCart()
                    } catch (_: Exception) {
                        // The order exists; an empty local basket is best-effort.
                    }
                    _orderPlacement.value = OrderPlacementState.Placed(
                        result.response.public_order_number.orEmpty(),
                        result.response.order_id.orEmpty()
                    )
                }
                is PlaceOrderResult.Failure -> {
                    _orderPlacement.value = OrderPlacementState.Failed(result.message)
                }
            }
        }
    }

    /** Delivery PIN for the quote; the view model re-quotes when it changes. */
    fun setDeliveryPin(code: String?) {
        cartRepository.setDeliveryPin(code)
    }

    /** Drop point of the address chosen at checkout, so the quote can resolve its area. */
    fun setDeliveryLocation(lat: Double?, lng: Double?) {
        cartRepository.setDeliveryLocation(lat, lng)
    }

    fun acknowledgeOrderPlacement() {
        if (_orderPlacement.value !is OrderPlacementState.Placing) {
            _orderPlacement.value = OrderPlacementState.Idle
        }
    }
    
    fun clearError() {
        _error.value = null
    }
    
    fun clearCart() {
        viewModelScope.launch {
            cartRepository.clearCart()
        }
        removeCoupon()
    }
}