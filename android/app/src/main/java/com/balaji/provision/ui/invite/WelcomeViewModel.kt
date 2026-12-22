package com.balaji.provision.ui.invite

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.balaji.provision.BuildConfig
import com.balaji.provision.data.invite.InviteStore
import com.balaji.provision.data.invite.PendingInvite
import com.balaji.provision.data.network.SupabaseApi
import com.balaji.provision.data.repository.RewardsRepository
import com.balaji.provision.data.repository.RewardsResult
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import javax.inject.Inject

/** What the sign-in page needs besides signing in: a friend's invite, and the store's number. */
@HiltViewModel
class WelcomeViewModel @Inject constructor(
    private val invites: InviteStore,
    private val rewards: RewardsRepository,
    private val api: SupabaseApi
) : ViewModel() {

    val invite: StateFlow<PendingInvite?> =
        invites.pending.stateIn(viewModelScope, SharingStarted.Eagerly, null)

    private val _storePhone = MutableStateFlow<String?>(null)
    val storePhone: StateFlow<String?> = _storePhone.asStateFlow()

    /** Told to the customer once, after their friend's code has been used or refused. */
    private val _message = MutableStateFlow<String?>(null)
    val message: StateFlow<String?> = _message.asStateFlow()

    private var applying: Job? = null

    init {
        viewModelScope.launch { invites.readInstallLink() }
    }

    fun loadStorePhone() {
        if (_storePhone.value != null) return
        viewModelScope.launch {
            val key = BuildConfig.SUPABASE_ANON_KEY
            _storePhone.value = try {
                api.getStoreSettings(apiKey = key, auth = "Bearer $key").body()?.firstOrNull()?.contact_phone
                    ?.filter { it.isDigit() || it == '+' }?.takeIf { it.isNotBlank() }
            } catch (e: CancellationException) {
                throw e
            } catch (_: Exception) {
                null
            }
        }
    }

    fun setInviteCode(code: String) {
        viewModelScope.launch { invites.setTyped(code) }
    }

    /**
     * Uses the waiting code for the customer who has just signed in. Without a connection it stays
     * for the next start. When the server refuses it - an old customer, their own code - it is
     * dropped, and only someone who typed it is told why.
     */
    fun useInvite() {
        if (applying?.isActive == true) return
        applying = viewModelScope.launch {
            invites.readInstallLink()
            val waiting = invites.pending.first() ?: return@launch
            when (val result = rewards.enterReferralCode(waiting.code)) {
                is RewardsResult.Success -> {
                    invites.clear()
                    _message.value = "Your friend's invite was added. Your coupon comes after your first order is delivered."
                }
                is RewardsResult.Failure -> if (result.refused) {
                    invites.clear()
                    if (waiting.typed) _message.value = result.message
                }
            }
        }
    }

    fun messageShown() {
        _message.value = null
    }
}
