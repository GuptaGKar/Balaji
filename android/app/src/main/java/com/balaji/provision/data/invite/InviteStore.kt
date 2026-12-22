package com.balaji.provision.data.invite

import android.content.Context
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.emptyPreferences
import androidx.datastore.preferences.core.stringPreferencesKey
import com.android.installreferrer.api.InstallReferrerClient
import com.android.installreferrer.api.InstallReferrerStateListener
import com.balaji.provision.data.repository.cleanReferralCode
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withTimeoutOrNull
import java.net.URLDecoder
import java.net.URLEncoder
import javax.inject.Inject
import javax.inject.Singleton
import kotlin.coroutines.resume

/** The word in front of the code inside a Play Store link: `referrer=invite=BPSABC234`. */
private const val INVITE = "invite"

/** The Play Store page of [applicationId], carrying [code] to whoever installs from it. */
fun inviteLink(applicationId: String, code: String): String =
    "https://play.google.com/store/apps/details?id=$applicationId&referrer=" +
        URLEncoder.encode("$INVITE=${cleanReferralCode(code)}", "UTF-8")

/** The code in what Play hands over after an install, or null for an install without an invite. */
fun inviteCodeFrom(referrer: String?): String? {
    if (referrer.isNullOrBlank()) return null
    // Some phones hand the text over still encoded.
    val text = runCatching { URLDecoder.decode(referrer, "UTF-8") }.getOrDefault(referrer)
    return text.split('&')
        .firstOrNull { it.startsWith("$INVITE=") }
        ?.substringAfter('=')
        ?.let(::cleanReferralCode)
        ?.takeIf { it.length >= 4 }
}

/** Asks the Play Store which link this install came from. */
interface InstallSource {
    /** Null when the question could not be answered and is worth asking again. */
    suspend fun referrer(): String?
}

@Singleton
class PlayInstallSource @Inject constructor(
    @ApplicationContext private val context: Context
) : InstallSource {
    override suspend fun referrer(): String? = withTimeoutOrNull(5_000) {
        suspendCancellableCoroutine { waiting ->
            val client = InstallReferrerClient.newBuilder(context).build()
            fun answer(value: String?) {
                runCatching { client.endConnection() }
                if (waiting.isActive) waiting.resume(value)
            }
            waiting.invokeOnCancellation { runCatching { client.endConnection() } }
            runCatching {
                client.startConnection(object : InstallReferrerStateListener {
                    override fun onInstallReferrerSetupFinished(code: Int) = answer(
                        when (code) {
                            InstallReferrerClient.InstallReferrerResponse.OK ->
                                runCatching { client.installReferrer.installReferrer }.getOrNull()
                            // No Play Store here: there never will be an answer.
                            InstallReferrerClient.InstallReferrerResponse.FEATURE_NOT_SUPPORTED -> ""
                            else -> null
                        }
                    )

                    override fun onInstallReferrerServiceDisconnected() = answer(null)
                })
            }.onFailure { answer(null) }
        }
    }
}

/** A friend's code waiting for this customer to sign in. A refusal is explained only if [typed]. */
data class PendingInvite(val code: String, val typed: Boolean)

/** Keeps the friend's code on the phone until it has been used. */
@Singleton
class InviteStore @Inject constructor(
    private val dataStore: DataStore<Preferences>,
    private val source: InstallSource
) {
    private val code = stringPreferencesKey("invite_code")
    private val typed = booleanPreferencesKey("invite_typed")
    private val sourceRead = booleanPreferencesKey("invite_source_read")

    val pending: Flow<PendingInvite?> = dataStore.data.catch { emit(emptyPreferences()) }.map { stored ->
        stored[code]?.let { PendingInvite(it, stored[typed] ?: false) }
    }

    /** Reads the install link once in the life of this install. A typed code is never replaced. */
    suspend fun readInstallLink() {
        if (dataStore.data.catch { emit(emptyPreferences()) }.first()[sourceRead] == true) return
        val answer = source.referrer() ?: return
        dataStore.edit { stored ->
            stored[sourceRead] = true
            inviteCodeFrom(answer)?.let { if (stored[code] == null) stored[code] = it }
        }
    }

    suspend fun setTyped(value: String) {
        val clean = cleanReferralCode(value)
        dataStore.edit { stored ->
            if (clean.length >= 4) {
                stored[code] = clean
                stored[typed] = true
            } else {
                stored.remove(code)
                stored.remove(typed)
            }
        }
    }

    suspend fun clear() {
        dataStore.edit { stored ->
            stored.remove(code)
            stored.remove(typed)
        }
    }
}
