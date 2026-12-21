package com.balaji.provision.ui.requests

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.balaji.provision.data.repository.ProductRequest
import com.balaji.provision.data.repository.RequestOutcome
import com.balaji.provision.data.repository.RequestsRepository
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import java.io.File
import javax.inject.Inject

/** A picked product-request photo, already validated by the screen. */
data class PhotoAttachment(val file: File, val mimeType: String)

@HiltViewModel
class ProductRequestsViewModel @Inject constructor(
    private val repository: RequestsRepository
) : ViewModel() {

    data class UiState(
        val loading: Boolean = false,
        val staffView: Boolean = false,
        val requests: List<ProductRequest> = emptyList(),
        val loadError: String? = null,
        val submitting: Boolean = false,
        val actionId: String? = null,
        val message: String? = null
    )

    private val _state = MutableStateFlow(UiState())
    val state: StateFlow<UiState> = _state.asStateFlow()

    fun load(staffView: Boolean = false) {
        if (_state.value.loading) return
        _state.value = _state.value.copy(loading = true, staffView = staffView, loadError = null)
        viewModelScope.launch {
            when (val result = repository.listRequests(staffView)) {
                is RequestOutcome.Success -> _state.value = _state.value.copy(
                    loading = false,
                    requests = result.value
                )
                is RequestOutcome.Failure -> _state.value = _state.value.copy(
                    loading = false,
                    loadError = result.message
                )
            }
        }
    }

    /**
     * Sends one request. [photo], when present, is uploaded first: a photo that failed to
     * upload fails the whole submission with its own message rather than silently sending the
     * request without the picture the customer attached. [url] (already format-validated by
     * the screen) is carried in the note, which is the only free-text field the schema has -
     * there is no dedicated external-url column, and inventing one for this is not worth a
     * migration while the store has no workflow for it.
     */
    fun create(
        itemName: String,
        quantityText: String?,
        note: String?,
        photo: PhotoAttachment? = null,
        url: String? = null,
        brand: String? = null,
        packSize: String? = null,
        onCreated: () -> Unit = {}
    ) {
        if (_state.value.submitting) return
        _state.value = _state.value.copy(submitting = true)
        viewModelScope.launch {
            var photoPath: String? = null
            if (photo != null) {
                when (val upload = repository.uploadRequestPhoto(photo.file, photo.mimeType)) {
                    is RequestOutcome.Success -> photoPath = upload.value
                    is RequestOutcome.Failure -> {
                        _state.value = _state.value.copy(
                            submitting = false,
                            message = upload.message
                        )
                        return@launch
                    }
                }
            }
            val result = repository.createRequest(
                itemName.trim(),
                quantityText,
                composeNote(note, url, brand, packSize),
                photoPath
            )
            _state.value = _state.value.copy(
                submitting = false,
                message = when (result) {
                    is RequestOutcome.Success -> "Request sent. The store will review it."
                    is RequestOutcome.Failure -> result.message
                }
            )
            if (result is RequestOutcome.Success) {
                onCreated()
                load(_state.value.staffView)
            }
        }
    }

    internal companion object {
        /** The note column is capped at 500 characters by a CHECK constraint. */
        const val NOTE_MAX = 500

        /**
         * Joins the customer's note and the product link into the one free-text field the
         * schema provides. The link keeps its full URL: if there is not room for both, the
         * note is trimmed rather than cutting the URL into something unclickable.
         */
        fun composeNote(
            note: String?,
            url: String?,
            brand: String? = null,
            packSize: String? = null
        ): String? {
            val cleanNote = buildString {
                // Brand and pack size first: staff skim the note from the top when triaging,
                // and these are the two details they cannot guess from the item name.
                brand?.trim()?.takeIf { it.isNotEmpty() }?.let { append("Brand: ").append(it) }
                packSize?.trim()?.takeIf { it.isNotEmpty() }?.let {
                    if (isNotEmpty()) append('\n')
                    append("Pack size: ").append(it)
                }
                note?.trim()?.takeIf { it.isNotEmpty() }?.let {
                    if (isNotEmpty()) append('\n')
                    append(it)
                }
            }.takeIf { it.isNotEmpty() }
            val link = url?.trim()?.takeIf { it.isNotEmpty() }?.let { "Product link: $it" }
            val joined = when {
                link == null -> cleanNote?.take(NOTE_MAX)
                cleanNote == null -> link.take(NOTE_MAX)
                else -> {
                    val roomForNote = NOTE_MAX - link.length - 1
                    if (roomForNote <= 0) link.take(NOTE_MAX)
                    else cleanNote.take(roomForNote) + "\n" + link
                }
            }
            return joined?.takeIf { it.isNotBlank() }
        }
    }

    fun update(requestId: String, status: String, staffReply: String?) {
        if (_state.value.actionId != null) return
        _state.value = _state.value.copy(actionId = requestId)
        viewModelScope.launch {
            val result = repository.updateRequest(requestId, status, staffReply)
            _state.value = _state.value.copy(
                actionId = null,
                message = when (result) {
                    is RequestOutcome.Success -> "Request updated."
                    is RequestOutcome.Failure -> result.message
                }
            )
            if (result is RequestOutcome.Success) {
                load(_state.value.staffView)
            }
        }
    }

    fun consumeMessage() {
        _state.value = _state.value.copy(message = null)
    }

    /** One review per delivered order; the callback runs after the server answers. */
    fun reviewOrder(
        orderId: String,
        rating: Int,
        comment: String?,
        onDone: (Boolean, String) -> Unit
    ) {
        viewModelScope.launch {
            when (val result = repository.submitReview(orderId, rating, comment)) {
                is RequestOutcome.Success -> onDone(true, "Thanks for reviewing your order.")
                is RequestOutcome.Failure -> onDone(false, result.message)
            }
        }
    }
}
