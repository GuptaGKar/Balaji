package com.balaji.provision.ui.auth

import androidx.lifecycle.SavedStateHandle
import com.balaji.provision.data.auth.AuthRepository
import com.balaji.provision.data.auth.AuthSession
import com.balaji.provision.data.auth.OtpResult
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.setMain
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.mockito.kotlin.any
import org.mockito.kotlin.mock
import org.mockito.kotlin.whenever

@OptIn(ExperimentalCoroutinesApi::class)
class SignInTest {
    private val dispatcher = StandardTestDispatcher()
    private val repository: AuthRepository = mock()

    @Before fun main() {
        Dispatchers.setMain(dispatcher)
        whenever(repository.session).thenReturn(MutableStateFlow<AuthSession?>(null))
    }

    @After fun reset() = Dispatchers.resetMain()

    @Test
    fun `a number is ten digits however it is typed or pasted`() {
        listOf("9876543210", "98765 43210", "+91 98765-43210", "919876543210", "09876543210").forEach {
            assertEquals(it, "9876543210", mobileDigits(it))
        }
        // A number that starts with 91 is not cut while it is being typed.
        assertEquals("9198765432", mobileDigits("9198765432"))
        assertEquals("987", mobileDigits("987"))
    }

    @Test
    fun `the code is found in the message`() {
        assertEquals("482913", otpIn("482913 is your OTP for Balaji Provision Store"))
        assertEquals("482913", otpIn("Your OTP is 482913. Call 9800000000 for help."))
        assertNull(otpIn("Call 9800000000"))
        assertNull(otpIn(null))
    }

    @Test
    fun `coming back from the messages app shows the code page again`() = runTest(dispatcher) {
        whenever(repository.requestOtp(any(), any())).thenReturn(OtpResult.Sent)
        val saved = SavedStateHandle()
        val first = AuthViewModel(repository, mock(), mock(), saved)
        first.sendOtp("9876543210")
        runCurrent()
        assertEquals(PhoneAuthStep.OTP, first.state.value.step)

        val again = AuthViewModel(repository, mock(), mock(), saved)
        runCurrent()
        assertEquals(PhoneAuthStep.OTP, again.state.value.step)
        assertEquals("+919876543210", again.state.value.phone)
        assertTrue("the wait for a new code goes on", again.state.value.resendSeconds in 1..60)

        again.changePhone()
        val fresh = AuthViewModel(repository, mock(), mock(), saved)
        runCurrent()
        assertEquals(PhoneAuthStep.PHONE, fresh.state.value.step)
        first.changePhone()
    }

    @Test
    fun `a full number is spaced out to read, and anything else is left alone`() {
        assertEquals("+91 90000 00002", readablePhone("+919000000002"))
        assertEquals("+91 90000 00002", readablePhone("919000000002"))
        assertEquals("12345", readablePhone("12345"))
    }
}
