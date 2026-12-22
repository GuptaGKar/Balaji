package com.balaji.provision.ui.auth

import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.balaji.provision.data.auth.AuthRepository
import com.balaji.provision.data.auth.AuthResult
import com.balaji.provision.data.auth.AuthSession
import com.balaji.provision.data.auth.OtpResult
import com.balaji.provision.data.auth.PhoneNumber
import com.balaji.provision.data.repository.CartRepository
import com.balaji.provision.data.repository.RecentSearchStore
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import javax.inject.Inject

enum class PhoneAuthStep {
    PHONE,
    OTP
}

data class AuthUiState(
    val session: AuthSession? = null,
    val isLoading: Boolean = false,
    val error: String? = null,
    val notice: String? = null,
    val step: PhoneAuthStep = PhoneAuthStep.PHONE,
    val phone: String = "",
    val resendSeconds: Int = 0,
    /** Grows with every code sent, so the page starts waiting for the new message. */
    val otpRequests: Int = 0,
    /**
     * Set once per successful sign-in. The customer app arms the on-page coach
     * marks when it sees this and then clears it, so a restored session on a
     * cold start does not replay the tour every time the app opens.
     */
    val loginEvent: Long? = null
)

@HiltViewModel
class AuthViewModel @Inject constructor(
    private val authRepository: AuthRepository,
    private val cartRepository: CartRepository,
    private val recentSearches: RecentSearchStore,
    private val saved: SavedStateHandle
) : ViewModel() {

    private val _state = MutableStateFlow(AuthUiState(session = authRepository.session.value))
    val state: StateFlow<AuthUiState> = _state.asStateFlow()
    private var resendJob: Job? = null

    init {
        // Android may close the app while the customer reads the code in their messages. Coming
        // back has to show the code box again, not the first page.
        val waitingPhone = saved.get<String>(WAITING_PHONE)
        if (waitingPhone != null && _state.value.session == null) {
            _state.value = _state.value.copy(step = PhoneAuthStep.OTP, phone = waitingPhone)
            startResendTimer()
        }
        viewModelScope.launch {
            authRepository.session.collect { session ->
                _state.value = _state.value.copy(session = session)
            }
        }
    }

    /** The same number signs in or makes a new account; nobody has to know which they need. */
    fun sendOtp(phoneInput: String) {
        if (_state.value.isLoading) return
        if (_state.value.step == PhoneAuthStep.OTP && _state.value.resendSeconds > 0) return
        val phone = PhoneNumber.normalizeIndian(phoneInput)
        if (phone == null) {
            _state.value = _state.value.copy(error = "Enter a valid 10-digit Indian mobile number.")
            return
        }
        viewModelScope.launch {
            _state.value = _state.value.copy(
                isLoading = true,
                error = null,
                notice = null,
                phone = phone
            )
            when (val result = authRepository.requestOtp(phone)) {
                OtpResult.Sent -> {
                    _state.value = _state.value.copy(
                        isLoading = false,
                        step = PhoneAuthStep.OTP,
                        otpRequests = _state.value.otpRequests + 1
                    )
                    saved[WAITING_PHONE] = phone
                    saved[RESEND_AT] = System.currentTimeMillis() + RESEND_WAIT_MILLIS
                    startResendTimer()
                }
                is OtpResult.Failure -> {
                    _state.value = _state.value.copy(
                        isLoading = false,
                        error = result.message
                    )
                }
            }
        }
    }

    fun verifyOtp(token: String) {
        if (_state.value.isLoading) return
        val phone = _state.value.phone
        if (phone.isBlank()) {
            _state.value = _state.value.copy(error = "Enter your mobile number and request a new OTP.")
            return
        }
        viewModelScope.launch {
            _state.value = _state.value.copy(isLoading = true, error = null, notice = null)
            when (val result = authRepository.verifyOtp(phone, token)) {
                is AuthResult.Success -> {
                    resendJob?.cancel()
                    saved.remove<String>(WAITING_PHONE)
                    _state.value = _state.value.copy(
                        isLoading = false,
                        session = result.session,
                        error = null,
                        notice = null,
                        resendSeconds = 0,
                        loginEvent = System.currentTimeMillis()
                    )
                }
                is AuthResult.Failure -> {
                    _state.value = _state.value.copy(
                        isLoading = false,
                        error = result.message
                    )
                }
            }
        }
    }

    fun signInWithPassword(loginId: String, password: String) {
        if (_state.value.isLoading) return
        viewModelScope.launch {
            resendJob?.cancel()
            _state.value = _state.value.copy(
                isLoading = true,
                error = null,
                notice = null,
                resendSeconds = 0
            )
            when (val result = authRepository.signInWithPassword(loginId, password)) {
                is AuthResult.Success -> {
                    _state.value = _state.value.copy(
                        isLoading = false,
                        session = result.session,
                        error = null,
                        notice = null,
                        loginEvent = System.currentTimeMillis()
                    )
                }
                is AuthResult.Failure -> {
                    _state.value = _state.value.copy(
                        isLoading = false,
                        error = result.message
                    )
                }
            }
        }
    }

    fun changePhone() {
        resendJob?.cancel()
        saved.remove<String>(WAITING_PHONE)
        _state.value = _state.value.copy(
            step = PhoneAuthStep.PHONE,
            isLoading = false,
            error = null,
            notice = null,
            resendSeconds = 0
        )
    }

    fun signOut() {
        resendJob?.cancel()
        viewModelScope.launch {
            cartRepository.clearCart()
            recentSearches.clear()
            authRepository.signOut()
            _state.value = AuthUiState()
        }
    }

    fun clearMessages() {
        _state.value = _state.value.copy(error = null, notice = null)
    }

    /** Marks the post-login walkthrough as shown so it does not replay on rotation. */
    fun consumeLoginEvent() {
        _state.value = _state.value.copy(loginEvent = null)
    }

    private fun startResendTimer() {
        resendJob?.cancel()
        resendJob = viewModelScope.launch {
            // Counted from the clock, so time spent in the messages app counts too.
            do {
                val left = (saved.get<Long>(RESEND_AT) ?: 0L) - System.currentTimeMillis()
                val seconds = ((left + 999) / 1000).coerceAtLeast(0).toInt()
                _state.value = _state.value.copy(resendSeconds = seconds)
                delay(1_000L)
            } while (seconds > 0)
        }
    }

    private companion object {
        const val WAITING_PHONE = "waiting_phone"
        const val RESEND_AT = "resend_at"
        const val RESEND_WAIT_MILLIS = 60_000L
    }
}
