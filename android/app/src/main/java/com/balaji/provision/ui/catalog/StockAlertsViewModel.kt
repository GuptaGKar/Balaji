package com.balaji.provision.ui.catalog

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.balaji.provision.data.repository.RequestOutcome
import com.balaji.provision.data.repository.StockAlertsRepository
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import javax.inject.Inject

/**
 * The "Notify me when back in stock" button on a product page.
 *
 * Subscription state is loaded per product because the customer may have asked days
 * ago and expects the button to remember that. A failed load stays visible as an error
 * instead of quietly resetting to "not subscribed", which would invite a duplicate tap.
 */
@HiltViewModel
class StockAlertsViewModel @Inject constructor(
    private val repository: StockAlertsRepository
) : ViewModel() {

    data class UiState(
        val productId: String = "",
        val subscribed: Boolean = false,
        val loading: Boolean = false,
        val saving: Boolean = false,
        val error: String? = null
    )

    private val _state = MutableStateFlow(UiState())
    val state: StateFlow<UiState> = _state.asStateFlow()

    fun load(productId: String) {
        if (_state.value.productId == productId && !_state.value.loading) return
        _state.value = UiState(productId = productId, loading = true)
        viewModelScope.launch {
            when (val result = repository.isSubscribed(productId)) {
                is RequestOutcome.Success -> {
                    if (_state.value.productId != productId) return@launch
                    _state.value = _state.value.copy(
                        loading = false,
                        subscribed = result.value,
                        error = null
                    )
                }
                is RequestOutcome.Failure -> {
                    if (_state.value.productId != productId) return@launch
                    _state.value = _state.value.copy(
                        loading = false,
                        error = result.message
                    )
                }
            }
        }
    }

    fun toggle(productId: String) {
        val current = _state.value
        if (current.loading || current.saving) return
        val wasSubscribed = current.productId == productId && current.subscribed
        _state.value = current.copy(
            productId = productId,
            saving = true,
            error = null
        )
        viewModelScope.launch {
            val result = if (wasSubscribed) {
                repository.unsubscribe(productId)
            } else {
                repository.subscribe(productId)
            }
            if (_state.value.productId != productId) return@launch
            _state.value = when (result) {
                is RequestOutcome.Success -> _state.value.copy(
                    saving = false,
                    subscribed = !wasSubscribed,
                    error = null
                )
                is RequestOutcome.Failure -> _state.value.copy(
                    saving = false,
                    error = result.message
                )
            }
        }
    }
}
