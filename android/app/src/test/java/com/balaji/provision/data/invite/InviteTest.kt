package com.balaji.provision.data.invite

import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.emptyPreferences
import com.balaji.provision.data.network.SupabaseApi
import com.balaji.provision.data.repository.RewardsRepository
import com.balaji.provision.data.repository.RewardsResult
import com.balaji.provision.ui.invite.WelcomeViewModel
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.setMain
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Before
import org.junit.Test
import org.mockito.kotlin.any
import org.mockito.kotlin.mock
import org.mockito.kotlin.never
import org.mockito.kotlin.verify
import org.mockito.kotlin.whenever

/** A friend's code travels in the Play Store link and is used once, after sign-in. */
@OptIn(ExperimentalCoroutinesApi::class)
class InviteTest {

    private class Memory : DataStore<Preferences> {
        private val state = MutableStateFlow(emptyPreferences())
        override val data: Flow<Preferences> = state
        override suspend fun updateData(transform: suspend (t: Preferences) -> Preferences) =
            transform(state.value).also { state.value = it }
    }

    private class Source(var answer: String?) : InstallSource {
        var asked = 0
        override suspend fun referrer(): String? = answer.also { asked++ }
    }

    private val dispatcher = StandardTestDispatcher()
    private val rewards: RewardsRepository = mock()
    private val api: SupabaseApi = mock()

    @Before fun main() = Dispatchers.setMain(dispatcher)
    @After fun reset() = Dispatchers.resetMain()

    @Test
    fun `the link carries the code to the new install`() {
        val link = inviteLink("com.balaji.provision", "BPSABC234")
        assertEquals(
            "https://play.google.com/store/apps/details?id=com.balaji.provision&referrer=invite%3DBPSABC234", link
        )
        // Play hands over the decoded text; some phones hand it over still encoded.
        listOf("invite=BPSABC234", "invite%3DBPSABC234", "a=1&invite=bps-abc 234").forEach {
            assertEquals(it, "BPSABC234", inviteCodeFrom(it))
        }
        listOf(null, "", "utm_source=google-play&utm_medium=organic", "invite=", "invite=ab").forEach {
            assertNull(it, inviteCodeFrom(it))
        }
    }

    @Test
    fun `the install is asked once, and again only when it could not answer`() = runTest(dispatcher) {
        val source = Source(null)
        val store = InviteStore(Memory(), source)
        store.readInstallLink()
        assertNull(store.pending.first())
        source.answer = "invite=BPSABC234"
        store.readInstallLink()
        store.readInstallLink()
        assertEquals(PendingInvite("BPSABC234", typed = false), store.pending.first())
        assertEquals(2, source.asked)
        store.clear()
        store.readInstallLink()
        assertNull("a used code does not come back", store.pending.first())
    }

    @Test
    fun `a code typed by hand is not replaced by the link`() = runTest(dispatcher) {
        val store = InviteStore(Memory(), Source("invite=BPSLINK22"))
        store.setTyped("bps typed 9")
        store.readInstallLink()
        assertEquals(PendingInvite("BPSTYPED9", typed = true), store.pending.first())
        store.setTyped("b")
        assertNull(store.pending.first())
    }

    private suspend fun use(store: InviteStore, result: RewardsResult<String>): WelcomeViewModel {
        whenever(rewards.enterReferralCode(any())).thenReturn(result)
        return WelcomeViewModel(store, rewards, api).also { it.useInvite() }
    }

    @Test
    fun `the code is used after sign-in and then forgotten`() = runTest(dispatcher) {
        val store = InviteStore(Memory(), Source("invite=BPSABC234"))
        val vm = use(store, RewardsResult.Success("saved"))
        advanceUntilIdle()
        verify(rewards).enterReferralCode("BPSABC234")
        assertNull(store.pending.first())
        assertEquals(true, vm.message.value?.startsWith("Your friend's invite was added."))
    }

    @Test
    fun `without a connection the code waits, and a refusal drops it quietly`() = runTest(dispatcher) {
        val store = InviteStore(Memory(), Source("invite=BPSABC234"))
        use(store, RewardsResult.Failure("No connection"))
        advanceUntilIdle()
        assertEquals("BPSABC234", store.pending.first()?.code)
        val vm = use(store, RewardsResult.Failure("Only before your first order.", refused = true))
        advanceUntilIdle()
        assertNull(store.pending.first())
        assertNull("an old customer is not bothered", vm.message.value)
    }

    @Test
    fun `someone who typed a wrong code is told`() = runTest(dispatcher) {
        val store = InviteStore(Memory(), Source(""))
        store.setTyped("WRONG1")
        val vm = use(store, RewardsResult.Failure("Referral code not found.", refused = true))
        advanceUntilIdle()
        assertEquals("Referral code not found.", vm.message.value)
    }

    @Test
    fun `no invite asks nothing of the server`() = runTest(dispatcher) {
        WelcomeViewModel(InviteStore(Memory(), Source("")), rewards, api).useInvite()
        advanceUntilIdle()
        verify(rewards, never()).enterReferralCode(any())
    }
}
