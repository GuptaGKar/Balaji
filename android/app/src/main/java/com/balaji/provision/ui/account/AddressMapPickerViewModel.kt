package com.balaji.provision.ui.account

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.balaji.provision.data.location.DeliveryZone
import com.balaji.provision.data.location.GeoPoint
import com.balaji.provision.data.repository.DeliveryAreas
import com.balaji.provision.data.repository.DeliveryAreaSource
import com.balaji.provision.data.repository.DeliveryAvailability
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import javax.inject.Inject

/** Where the spot check stands. Only the server can produce [Answered]. */
sealed interface SpotCheck {
    data object Idle : SpotCheck
    data object Checking : SpotCheck
    data class Answered(val availability: DeliveryAvailability) : SpotCheck
    data class Failed(val message: String) : SpotCheck
}

data class AddressMapUiState(
    val point: GeoPoint? = null,
    /** Set when the map must move on its own; [cameraRequestId] makes each move once. */
    val cameraTarget: GeoPoint? = null,
    val cameraRequestId: Long = 0L,
    val zones: List<DeliveryZone> = emptyList(),
    val zonesLoaded: Boolean = false,
    val check: SpotCheck = SpotCheck.Idle,
    val notice: String? = null
) {
    val selectedZoneId: String?
        get() = (check as? SpotCheck.Answered)?.availability?.zoneId

    val answered: DeliveryAvailability?
        get() = (check as? SpotCheck.Answered)?.availability
}

/**
 * Holds the state for the delivery-area map.
 *
 * Owner decisions 2026-12-08 and 2026-12-10: a saved address still needs a live device fix,
 * but the customer may drag the map to refine it. [pointSelected] records that refinement and
 * re-asks the server about the new spot without moving the camera back, so the answer always
 * describes where the crosshair is now. The editor, not this class, decides what is saved.
 */
@HiltViewModel
class AddressMapPickerViewModel @Inject constructor(
    private val repository: DeliveryAreaSource
) : ViewModel() {

    private val _state = MutableStateFlow(AddressMapUiState())
    val state: StateFlow<AddressMapUiState> = _state.asStateFlow()

    private var checkJob: Job? = null
    private var checkSequence: Long = 0L
    private var cameraSequence: Long = 0L
    // Remembers the last query so a drag can re-ask without the editor having to repeat it.
    private var lastPin: String = ""
    private var lastSubtotal: Long = 0L

    fun openAt(point: GeoPoint?, pin: String, subtotalPaise: Long = 0L) {
        if (!_state.value.zonesLoaded) loadZones()
        val known = point ?: _state.value.point
        if (known == null) return
        if (point != null) {
            moveTo(point)
        } else {
            _state.update { it.copy(point = known) }
        }
        requestCheck(pin, known, subtotalPaise)
    }

    fun loadZones() {
        viewModelScope.launch {
            when (val areas = repository.loadZones()) {
                is DeliveryAreas.Loaded -> _state.update {
                    it.copy(zones = areas.zones, zonesLoaded = true)
                }
                DeliveryAreas.Unavailable -> _state.update {
                    it.copy(zonesLoaded = true, notice = ZONES_UNAVAILABLE_NOTICE)
                }
            }
        }
    }

    /** The PIN in the form changed while the map was open; ask again about the same spot. */
    fun recheck(pin: String, subtotalPaise: Long = 0L) {
        val point = _state.value.point ?: return
        requestCheck(pin, point, subtotalPaise)
    }

    /**
     * The customer dragged the map, so the crosshair now sits somewhere new.
     *
     * The camera is deliberately left alone: animating it back would undo the drag the
     * customer just made. Only the point and the answer about it are updated, so the fee and
     * the zone shown always describe where the crosshair is now.
     */
    fun pointSelected(point: GeoPoint) {
        if (_state.value.point == point) return
        _state.update { it.copy(point = point) }
        requestCheck(lastPin, point, lastSubtotal)
    }

    /** Clears the notice without disturbing the answer the customer already has. */
    fun dismissNotice() {
        _state.update { it.copy(notice = null) }
    }

    /**
     * The form is opening for a different address, so the previous spot must not be
     * mistaken for this one. Loaded zones are kept: they are the store's map, not the
     * customer's.
     */
    fun reset() {
        checkJob?.cancel()
        checkSequence += 1L
        _state.value = AddressMapUiState(
            zones = _state.value.zones,
            zonesLoaded = _state.value.zonesLoaded
        )
    }

    private fun moveTo(point: GeoPoint) {
        _state.update { current ->
            cameraSequence += 1L
            current.copy(point = point, cameraTarget = point, cameraRequestId = cameraSequence)
        }
    }

    /**
     * Debounced so retyping the PIN or pressing recenter issues one request, not one per
     * keystroke. [checkSequence] rejects a slow reply for a spot the customer has left.
     */
    private fun requestCheck(pin: String, point: GeoPoint, subtotalPaise: Long) {
        lastPin = pin
        lastSubtotal = subtotalPaise
        checkJob?.cancel()
        checkSequence += 1L
        val sequence = checkSequence

        if (pin.isBlank()) {
            _state.update {
                it.copy(check = SpotCheck.Idle, notice = BLANK_PIN_NOTICE)
            }
            return
        }

        _state.update { it.copy(check = SpotCheck.Checking, notice = null) }
        checkJob = viewModelScope.launch {
            delay(DEBOUNCE_MS)
            val result = repository.availability(pin = pin, point = point, subtotalPaise = subtotalPaise)
            if (sequence != checkSequence) return@launch
            _state.update { current ->
                result.fold(
                    onSuccess = { current.copy(check = SpotCheck.Answered(it)) },
                    onFailure = {
                        current.copy(
                            check = SpotCheck.Failed(it.message ?: CHECK_FAILED_NOTICE)
                        )
                    }
                )
            }
        }
    }

    private companion object {
        const val DEBOUNCE_MS = 500L
        const val BLANK_PIN_NOTICE = "Enter the PIN code to check delivery for this spot."
        const val CHECK_FAILED_NOTICE = "Could not check delivery for this spot."
        const val ZONES_UNAVAILABLE_NOTICE = "Delivery areas could not be loaded."
    }
}
