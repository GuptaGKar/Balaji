package com.balaji.provision.ui.coachmarks

import androidx.lifecycle.ViewModel
import dagger.hilt.android.lifecycle.HiltViewModel
import javax.inject.Inject
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update

data class CoachMarksUiState(
    /** Tips are only live after a real sign-in event, never on a restored cold-start session. */
    val armed: Boolean = false,
    /** Pages whose on-page tour has been dismissed this login. */
    val seenPages: Set<String> = emptySet()
)

/**
 * Session state for the on-page coach marks (arrows + messages that point at
 * real features). One instance is shared across every shell route.
 *
 * The tour belongs to a sign-in: [armForLogin] is called once per successful
 * OTP/password login and clears the seen set, so each page's tips show on its
 * first visit of that session. A cold start that restores the previous session
 * never calls it, so the tour cannot replay on every app launch.
 *
 * Profile's "How to use" row calls [rearmAll] so a customer can replay the
 * tips without signing out.
 */
@HiltViewModel
class CoachMarksViewModel @Inject constructor() : ViewModel() {

    private val _state = MutableStateFlow(CoachMarksUiState())
    val state: StateFlow<CoachMarksUiState> = _state.asStateFlow()

    fun armForLogin() {
        _state.value = CoachMarksUiState(armed = true, seenPages = emptySet())
    }

    fun markSeen(page: String) {
        _state.update { it.copy(seenPages = it.seenPages + page) }
    }

    /**
     * Profile "How to use": replay every page's tips. This is an explicit tap, so it arms the
     * tour even when the app was cold-started onto a restored session; a cold start on its own
     * still never arms.
     */
    fun rearmAll() {
        _state.value = CoachMarksUiState(armed = true, seenPages = emptySet())
    }

    fun shouldShow(page: String): Boolean {
        val current = _state.value
        return current.armed && page !in current.seenPages
    }
}
