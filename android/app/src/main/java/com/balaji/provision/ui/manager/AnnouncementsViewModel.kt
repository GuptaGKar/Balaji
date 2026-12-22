package com.balaji.provision.ui.manager

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.balaji.provision.data.repository.ManagerRepository
import com.balaji.provision.data.repository.ManagerResult
import com.balaji.provision.domain.model.Announcement
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import javax.inject.Inject

/** The server's own limits, repeated here so staff see them while typing. */
internal const val ANNOUNCEMENT_TITLE_MAX = 65
internal const val ANNOUNCEMENT_BODY_MAX = 240

data class AnnouncementsUiState(
    val title: String = "",
    val body: String = "",
    /** Customer phones the next message would reach; null until the server has said. */
    val phones: Int? = null,
    val sent: List<Announcement> = emptyList(),
    val isLoading: Boolean = true,
    val loadError: String? = null,
    val isSending: Boolean = false,
    val sendError: String? = null,
    /** Set after a message went out, until staff start the next one. */
    val sentTo: Int? = null
) {
    val canSend: Boolean
        get() = title.isNotBlank() && body.isNotBlank() && !isSending
}

@HiltViewModel
class AnnouncementsViewModel @Inject constructor(
    private val repository: ManagerRepository
) : ViewModel() {
    private val _state = MutableStateFlow(AnnouncementsUiState())
    val state: StateFlow<AnnouncementsUiState> = _state.asStateFlow()

    fun setTitle(text: String) =
        _state.update { it.copy(title = text.take(ANNOUNCEMENT_TITLE_MAX), sendError = null, sentTo = null) }

    fun setBody(text: String) =
        _state.update { it.copy(body = text.take(ANNOUNCEMENT_BODY_MAX), sendError = null, sentTo = null) }

    fun load() {
        viewModelScope.launch {
            _state.update { it.copy(isLoading = true, loadError = null) }
            when (val result = repository.loadAnnouncements()) {
                is ManagerResult.Success -> _state.update {
                    it.copy(isLoading = false, phones = result.value.phones, sent = result.value.items)
                }
                is ManagerResult.Failure -> _state.update { it.copy(isLoading = false, loadError = result.message) }
            }
        }
    }

    fun send() {
        val message = _state.value
        if (!message.canSend) return
        // Set before the call, so a second tap cannot send it twice.
        _state.update { it.copy(isSending = true, sendError = null) }
        viewModelScope.launch {
            when (val result = repository.sendAnnouncement(message.title, message.body)) {
                is ManagerResult.Success -> {
                    _state.update { it.copy(isSending = false, title = "", body = "", sentTo = result.value) }
                    load()
                }
                is ManagerResult.Failure -> _state.update { it.copy(isSending = false, sendError = result.message) }
            }
        }
    }
}
