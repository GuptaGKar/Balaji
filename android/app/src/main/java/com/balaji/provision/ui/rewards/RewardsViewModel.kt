package com.balaji.provision.ui.rewards

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.balaji.provision.data.repository.RewardsRepository
import com.balaji.provision.data.repository.RewardsResult
import com.balaji.provision.data.repository.cleanReferralCode
import com.balaji.provision.domain.model.ReferralSummary
import com.balaji.provision.domain.model.ScratchCardsSummary
import com.balaji.provision.domain.model.ScratchReveal
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import javax.inject.Inject

data class RewardsUiState(
    val referral: ReferralSummary? = null,
    val isLoadingReferral: Boolean = false,
    val referralError: String? = null,
    val referralInput: String = "",
    val isSubmittingReferral: Boolean = false,
    val referralFeedback: String? = null,
    val referralFeedbackIsError: Boolean = false,
    val scratch: ScratchCardsSummary? = null,
    val isLoadingScratch: Boolean = false,
    val scratchError: String? = null,
    val scratchingCardId: String? = null,
    val scratchFeedback: String? = null,
    val revealed: ScratchReveal? = null,
    val hasLoaded: Boolean = false
) {
    val canEnterReferralCode: Boolean
        get() = referral?.enabled == true && referral.canEnterCode && !isSubmittingReferral
}

@HiltViewModel
class RewardsViewModel @Inject constructor(
    private val repository: RewardsRepository
) : ViewModel() {

    private val _state = MutableStateFlow(RewardsUiState())
    val state: StateFlow<RewardsUiState> = _state.asStateFlow()

    /** Load both referral and scratch-card data. Call when the profile screen opens signed in. */
    fun refresh() {
        loadReferral()
        loadScratch()
    }

    /** Clear state when the user signs out or is not signed in. */
    fun reset() {
        _state.value = RewardsUiState()
    }

    fun loadReferral() {
        if (_state.value.isLoadingReferral) return
        _state.update { it.copy(isLoadingReferral = true, referralError = null) }
        viewModelScope.launch {
            val result = try {
                repository.loadReferralSummary()
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                RewardsResult.Failure("Could not load your referral details.")
            }
            _state.update { current ->
                when (result) {
                    is RewardsResult.Success -> current.copy(
                        isLoadingReferral = false,
                        hasLoaded = true,
                        referral = result.value,
                        referralError = null
                    )
                    is RewardsResult.Failure -> current.copy(
                        isLoadingReferral = false,
                        hasLoaded = true,
                        referralError = result.message
                    )
                }
            }
        }
    }

    fun loadScratch() {
        if (_state.value.isLoadingScratch) return
        _state.update { it.copy(isLoadingScratch = true, scratchError = null) }
        viewModelScope.launch {
            val result = try {
                repository.loadScratchCards()
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                RewardsResult.Failure("Could not load your scratch cards.")
            }
            _state.update { current ->
                when (result) {
                    is RewardsResult.Success -> current.copy(
                        isLoadingScratch = false,
                        hasLoaded = true,
                        scratch = result.value,
                        scratchError = null
                    )
                    is RewardsResult.Failure -> current.copy(
                        isLoadingScratch = false,
                        hasLoaded = true,
                        scratchError = result.message
                    )
                }
            }
        }
    }

    fun onReferralInputChange(value: String) {
        _state.update {
            it.copy(
                // Kept as typed: rewriting a field while someone types drops letters.
                referralInput = value.take(40),
                referralFeedback = null,
                referralFeedbackIsError = false
            )
        }
    }

    fun submitReferralCode() {
        val current = _state.value
        if (current.isSubmittingReferral) return
        val code = cleanReferralCode(current.referralInput)
        if (code.length < 4) {
            _state.update {
                it.copy(
                    referralFeedback = "Enter a valid referral code.",
                    referralFeedbackIsError = true
                )
            }
            return
        }
        _state.update {
            it.copy(
                isSubmittingReferral = true,
                referralFeedback = null,
                referralFeedbackIsError = false
            )
        }
        viewModelScope.launch {
            val result = try {
                repository.enterReferralCode(code)
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                RewardsResult.Failure("Could not apply this referral code.")
            }
            when (result) {
                is RewardsResult.Success -> {
                    _state.update {
                        it.copy(
                            isSubmittingReferral = false,
                            referralInput = "",
                            referralFeedback = result.value,
                            referralFeedbackIsError = false
                        )
                    }
                    loadReferral()
                }
                is RewardsResult.Failure -> {
                    _state.update {
                        it.copy(
                            isSubmittingReferral = false,
                            referralFeedback = result.message,
                            referralFeedbackIsError = true
                        )
                    }
                }
            }
        }
    }

    fun clearReferralFeedback() {
        _state.update { it.copy(referralFeedback = null, referralFeedbackIsError = false) }
    }

    fun scratch(cardId: String) {
        if (_state.value.scratchingCardId != null) return
        _state.update {
            it.copy(
                scratchingCardId = cardId,
                scratchFeedback = null
            )
        }
        viewModelScope.launch {
            val result = try {
                repository.scratchCard(cardId)
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                RewardsResult.Failure("Could not scratch this card. Please try again.")
            }
            when (result) {
                is RewardsResult.Success -> {
                    _state.update {
                        it.copy(
                            scratchingCardId = null,
                            revealed = result.value,
                            scratchFeedback = null
                        )
                    }
                    loadScratch()
                }
                is RewardsResult.Failure -> {
                    _state.update {
                        it.copy(
                            scratchingCardId = null,
                            scratchFeedback = result.message
                        )
                    }
                }
            }
        }
    }

    fun dismissRevealed() {
        _state.update { it.copy(revealed = null) }
    }

    fun clearScratchFeedback() {
        _state.update { it.copy(scratchFeedback = null) }
    }
}
