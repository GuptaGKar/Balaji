package com.balaji.provision.ui.auth

import android.content.Intent
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.isImeVisible
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Call
import androidx.compose.material.icons.filled.CardGiftcard
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.ExperimentalComposeUiApi
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.core.net.toUri
import com.balaji.provision.data.auth.PhoneNumber
import com.balaji.provision.data.invite.PendingInvite
import com.balaji.provision.ui.components.StoreLogo
import com.balaji.provision.ui.components.brandHeaderBackground
import com.balaji.provision.ui.i18n.AppLanguage
import com.balaji.provision.ui.i18n.LocalizedText as Text
import com.balaji.provision.ui.i18n.tr
import com.balaji.provision.ui.profile.LegalPage
import com.balaji.provision.ui.profile.LegalScreen
import com.balaji.provision.ui.theme.BalajiDesign

/** The ten digits of an Indian mobile number out of whatever was typed or pasted. */
internal fun mobileDigits(input: String): String {
    val digits = input.filter(Char::isDigit)
    val national = when {
        digits.length > 10 && digits.startsWith("91") -> digits.drop(2)
        digits.length > 10 && digits.startsWith("0") -> digits.drop(1)
        else -> digits
    }
    return national.take(10)
}

/** +91 90000 00002 rather than one long run of digits, so a wrong number is easy to spot. */
internal fun readablePhone(phone: String): String {
    val digits = mobileDigits(phone)
    return if (digits.length == 10) "+91 ${digits.take(5)} ${digits.drop(5)}" else phone
}

/** Text buttons that stand on their own line start where the text above them starts. */
internal val FlushStart = PaddingValues(start = 0.dp, end = 12.dp, top = 8.dp, bottom = 8.dp)

/**
 * Signing in, for old and new customers alike: a mobile number, then the code sent to it. The code
 * can be filled in from the SMS, and six digits are enough to go on without another tap.
 */
@OptIn(ExperimentalComposeUiApi::class)
@Composable
fun LoginScreen(
    viewModel: AuthViewModel,
    invite: PendingInvite?,
    storePhone: String?,
    language: AppLanguage,
    onLanguageChange: (AppLanguage) -> Unit,
    onInviteCode: (String) -> Unit
) {
    val state by viewModel.state.collectAsState()
    var phone by rememberSaveable { mutableStateOf("") }
    var legalPage by remember { mutableStateOf<LegalPage?>(null) }

    legalPage?.let { page ->
        LegalScreen(page = page, onBack = { legalPage = null })
        return
    }

    Column(modifier = Modifier.fillMaxSize().verticalScroll(rememberScrollState())) {
        SignInHeader(
            title = "Balaji Provision Store",
            subtitle = "Groceries from your local store",
            language = language,
            onLanguageChange = onLanguageChange
        )
        Column(
            modifier = Modifier.padding(horizontal = 20.dp, vertical = 24.dp),
            verticalArrangement = Arrangement.spacedBy(16.dp)
        ) {
            if (state.step == PhoneAuthStep.OTP) {
                OtpStep(
                    state = state,
                    onVerify = viewModel::verifyOtp,
                    onResend = { viewModel.sendOtp(state.phone) },
                    onChangeNumber = {
                        phone = mobileDigits(state.phone)
                        viewModel.changePhone()
                    }
                )
            } else {
                PhoneStep(
                    phone = phone,
                    onPhoneChange = {
                        phone = mobileDigits(it)
                        viewModel.clearMessages()
                    },
                    loading = state.isLoading,
                    error = state.error,
                    onSend = { viewModel.sendOtp(phone) }
                )
                InviteBox(invite = invite, onCode = onInviteCode)
                Column {
                    Text(
                        "By continuing you agree to our terms and privacy policy.",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                        TextButton(onClick = { legalPage = LegalPage.TERMS }, contentPadding = FlushStart) { Text("Terms of use") }
                        TextButton(onClick = { legalPage = LegalPage.PRIVACY }, contentPadding = FlushStart) { Text("Privacy policy") }
                    }
                }
            }
            if (storePhone != null) CallStore(storePhone)
        }
    }
}

/** The orange top of the sign-in pages: logo, name, and the language switch. */
@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun SignInHeader(
    title: String,
    subtitle: String,
    language: AppLanguage,
    onLanguageChange: (AppLanguage) -> Unit
) {
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .brandHeaderBackground()
            .padding(horizontal = 20.dp)
            .padding(top = 12.dp, bottom = 28.dp),
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        Row(
            modifier = Modifier.align(Alignment.End),
            horizontalArrangement = Arrangement.spacedBy(4.dp)
        ) {
            AppLanguage.entries.forEach { option ->
                val chosen = option == language
                Box(
                    contentAlignment = Alignment.Center,
                    modifier = Modifier
                        .heightIn(min = BalajiDesign.MinTouchTarget)
                        .clickable(role = Role.RadioButton) { onLanguageChange(option) }
                        .semantics { selected = chosen }
                ) {
                    Surface(
                        shape = RoundedCornerShape(BalajiDesign.RadiusPill),
                        color = if (chosen) Color.White else Color.Transparent,
                        border = BorderStroke(1.dp, Color.White)
                    ) {
                        Text(
                            option.nativeLabel,
                            localize = false,
                            style = MaterialTheme.typography.labelLarge,
                            fontWeight = FontWeight.Bold,
                            color = if (chosen) BalajiDesign.PrimaryDeep else Color.White,
                            modifier = Modifier.padding(horizontal = 14.dp, vertical = 6.dp)
                        )
                    }
                }
            }
        }
        // With the keyboard open the logo gives its room to the boxes and the button below.
        if (!WindowInsets.isImeVisible) {
            StoreLogo(size = 76.dp, modifier = Modifier.border(2.dp, Color.White, RoundedCornerShape(50)))
        }
        Text(
            title,
            style = MaterialTheme.typography.headlineSmall,
            fontWeight = FontWeight.Bold,
            color = Color.White,
            modifier = Modifier.padding(top = 10.dp).semantics { heading() }
        )
        Text(subtitle, style = MaterialTheme.typography.titleSmall, color = Color.White)
    }
}

@OptIn(ExperimentalComposeUiApi::class)
@Composable
private fun PhoneStep(
    phone: String,
    onPhoneChange: (String) -> Unit,
    loading: Boolean,
    error: String?,
    onSend: () -> Unit
) {
    val keyboard = LocalSoftwareKeyboardController.current
    val ready = PhoneNumber.normalizeIndian(phone) != null
    fun send() {
        if (!ready || loading) return
        keyboard?.hide()
        onSend()
    }
    StepTitle("Enter your mobile number", "New or returning, the same number works. We will send you a code.")
    // Ten digits that cannot be a mobile number get told so; a half-typed one does not.
    val problem = error ?: if (phone.length == 10 && !ready) "Enter a valid 10-digit Indian mobile number." else null
    OutlinedTextField(
        value = phone,
        onValueChange = onPhoneChange,
        label = { Text("Mobile number") },
        prefix = { Text("+91 ", localize = false) },
        isError = problem != null,
        supportingText = problem?.let { { ErrorText(it) } },
        modifier = Modifier.fillMaxWidth(),
        singleLine = true,
        enabled = !loading,
        textStyle = MaterialTheme.typography.titleLarge,
        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Phone, imeAction = ImeAction.Done),
        keyboardActions = KeyboardActions(onDone = { send() }),
        shape = RoundedCornerShape(14.dp)
    )
    BigButton("Get OTP", loading = loading, enabled = ready, onClick = ::send)
}

@Composable
private fun OtpStep(
    state: AuthUiState,
    onVerify: (String) -> Unit,
    onResend: () -> Unit,
    onChangeNumber: () -> Unit
) {
    var otp by remember { mutableStateOf("") }
    val focus = remember { FocusRequester() }
    fun change(input: String) {
        // The box stays open while a code is checked, or the keyboard closes and the next digits
        // typed go nowhere. Only what is typed meanwhile is ignored.
        if (state.isLoading) return
        val digits = input.filter(Char::isDigit).take(6)
        val complete = digits.length == 6 && digits != otp
        otp = digits
        if (complete) onVerify(digits)
    }
    OtpFromSms(state.otpRequests) { change(it) }
    LaunchedEffect(state.otpRequests) {
        otp = ""
        runCatching { focus.requestFocus() }
    }
    // A wrong code is cleared, so the next one can be typed straight away.
    LaunchedEffect(state.error) { if (state.error != null) otp = "" }

    Column {
        StepTitle("Enter the OTP", "Sent to ${readablePhone(state.phone)}")
        TextButton(onClick = onChangeNumber, enabled = !state.isLoading, contentPadding = FlushStart) {
            Text("Change number")
        }
        // Above the boxes: below them the keyboard would cover it.
        state.error?.let { ErrorText(it) }
    }
    val label = tr("One-time password")
    BasicTextField(
        value = otp,
        onValueChange = ::change,
        singleLine = true,
        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number, imeAction = ImeAction.Done),
        modifier = Modifier
            .fillMaxWidth()
            .focusRequester(focus)
            .semantics { contentDescription = label },
        decorationBox = {
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                repeat(6) { place ->
                    val current = place == otp.length
                    Box(
                        contentAlignment = Alignment.Center,
                        modifier = Modifier
                            .weight(1f)
                            .heightIn(min = 60.dp)
                            .border(
                                width = if (current) 2.dp else 1.dp,
                                color = when {
                                    state.error != null -> MaterialTheme.colorScheme.error
                                    current -> MaterialTheme.colorScheme.primary
                                    else -> MaterialTheme.colorScheme.outline
                                },
                                shape = RoundedCornerShape(BalajiDesign.RadiusControl)
                            )
                    ) {
                        Text(
                            otp.getOrNull(place)?.toString().orEmpty(),
                            localize = false,
                            style = MaterialTheme.typography.headlineSmall,
                            fontWeight = FontWeight.Bold,
                            color = MaterialTheme.colorScheme.onSurface
                        )
                    }
                }
            }
        }
    )
    BigButton("Continue", loading = state.isLoading, enabled = otp.length == 6) { onVerify(otp) }
    TextButton(
        onClick = onResend,
        enabled = !state.isLoading && state.resendSeconds == 0,
        modifier = Modifier.fillMaxWidth()
    ) {
        Text(if (state.resendSeconds > 0) "Resend in ${state.resendSeconds}s" else "Resend OTP")
    }
}

/** A friend's invite that came with the install, or a small way in for a code said out loud. */
@Composable
private fun InviteBox(invite: PendingInvite?, onCode: (String) -> Unit) {
    var open by rememberSaveable { mutableStateOf(false) }
    var typed by rememberSaveable { mutableStateOf(invite?.takeIf { it.typed }?.code.orEmpty()) }
    if (invite != null && !invite.typed) {
        Surface(
            shape = RoundedCornerShape(BalajiDesign.RadiusCard),
            color = MaterialTheme.colorScheme.primaryContainer,
            modifier = Modifier.fillMaxWidth()
        ) {
            Row(
                modifier = Modifier.padding(14.dp),
                horizontalArrangement = Arrangement.spacedBy(12.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Icon(
                    Icons.Default.CardGiftcard,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.onPrimaryContainer
                )
                Column {
                    Text(
                        "Invited by a friend",
                        style = MaterialTheme.typography.titleSmall,
                        fontWeight = FontWeight.Bold,
                        color = MaterialTheme.colorScheme.onPrimaryContainer
                    )
                    Text(
                        "We will add their code when you sign in.",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onPrimaryContainer
                    )
                }
            }
        }
    } else if (open || typed.isNotEmpty()) {
        OutlinedTextField(
            value = typed,
            onValueChange = {
                typed = it.take(40)
                onCode(typed)
            },
            label = { Text("Referral code (optional)") },
            singleLine = true,
            keyboardOptions = KeyboardOptions(
                capitalization = KeyboardCapitalization.Characters,
                imeAction = ImeAction.Done
            ),
            modifier = Modifier.fillMaxWidth(),
            shape = RoundedCornerShape(14.dp)
        )
    } else {
        TextButton(onClick = { open = true }, contentPadding = FlushStart) { Text("Have a referral code?") }
    }
}

@Composable
private fun CallStore(phone: String) {
    val context = LocalContext.current
    TextButton(
        onClick = {
            runCatching { context.startActivity(Intent(Intent.ACTION_DIAL, "tel:$phone".toUri())) }
        },
        modifier = Modifier.fillMaxWidth()
    ) {
        Icon(Icons.Default.Call, contentDescription = null, modifier = Modifier.size(18.dp))
        Text("Need help? Call the store", modifier = Modifier.padding(start = 8.dp))
    }
}

@Composable
internal fun StepTitle(title: String, detail: String) {
    Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
        Text(
            title,
            style = MaterialTheme.typography.headlineSmall,
            fontWeight = FontWeight.Bold,
            color = MaterialTheme.colorScheme.onSurface,
            modifier = Modifier.semantics { heading() }
        )
        Text(
            detail,
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )
    }
}

@Composable
internal fun ErrorText(message: String) {
    Text(
        message,
        style = MaterialTheme.typography.bodyMedium,
        color = MaterialTheme.colorScheme.error,
        modifier = Modifier.semantics { liveRegion = LiveRegionMode.Polite }
    )
}

@Composable
internal fun BigButton(label: String, loading: Boolean, enabled: Boolean, onClick: () -> Unit) {
    Button(
        onClick = onClick,
        enabled = enabled && !loading,
        modifier = Modifier.fillMaxWidth().heightIn(min = BalajiDesign.PrimaryCtaHeight),
        shape = RoundedCornerShape(14.dp)
    ) {
        if (loading) {
            CircularProgressIndicator(
                modifier = Modifier.size(22.dp),
                color = MaterialTheme.colorScheme.primary,
                strokeWidth = 2.dp
            )
        } else {
            Text(label, style = MaterialTheme.typography.titleMedium)
        }
    }
}
