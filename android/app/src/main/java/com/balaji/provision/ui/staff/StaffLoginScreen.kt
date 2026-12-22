package com.balaji.provision.ui.staff

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Visibility
import androidx.compose.material.icons.filled.VisibilityOff
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.ExperimentalComposeUiApi
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.unit.dp
import com.balaji.provision.ui.auth.FlushStart
import com.balaji.provision.ui.auth.AuthViewModel
import com.balaji.provision.ui.auth.BigButton
import com.balaji.provision.ui.auth.ErrorText
import com.balaji.provision.ui.auth.SignInHeader
import com.balaji.provision.ui.auth.StepTitle
import com.balaji.provision.ui.i18n.LocalizedText as Text
import com.balaji.provision.ui.i18n.tr
import com.balaji.provision.ui.manager.AppLook
import com.balaji.provision.ui.profile.LegalPage
import com.balaji.provision.ui.profile.LegalScreen

/** Sign-in for managers, staff and riders, with the customer app's orange top. */
@OptIn(ExperimentalComposeUiApi::class)
@Composable
fun StaffLoginScreen(viewModel: AuthViewModel, look: AppLook) {
    val state by viewModel.state.collectAsState()
    var loginId by rememberSaveable { mutableStateOf("") }
    // Never saved: a password must not end up in the phone's stored screen state.
    var password by remember { mutableStateOf("") }
    var showPassword by remember { mutableStateOf(false) }
    var legalPage by remember { mutableStateOf<LegalPage?>(null) }
    val keyboard = LocalSoftwareKeyboardController.current

    legalPage?.let { page ->
        LegalScreen(page = page, onBack = { legalPage = null })
        return
    }
    fun signIn() {
        if (loginId.isBlank() || password.isBlank() || state.isLoading) return
        keyboard?.hide()
        viewModel.signInWithPassword(loginId, password)
    }

    Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState())) {
        SignInHeader(
            title = "Balaji Staff",
            subtitle = "For managers, staff and riders",
            language = look.language,
            onLanguageChange = look.onLanguage
        )
        Column(
            modifier = Modifier.padding(horizontal = 20.dp, vertical = 24.dp),
            verticalArrangement = Arrangement.spacedBy(16.dp)
        ) {
            StepTitle("Staff sign in", "Use the login ID and password from the store.")
            OutlinedTextField(
                value = loginId,
                onValueChange = {
                    loginId = it
                    viewModel.clearMessages()
                },
                label = { Text("Staff login ID") },
                singleLine = true,
                enabled = !state.isLoading,
                keyboardOptions = KeyboardOptions(imeAction = ImeAction.Next),
                modifier = Modifier.fillMaxWidth(),
                shape = RoundedCornerShape(14.dp)
            )
            OutlinedTextField(
                value = password,
                onValueChange = {
                    password = it
                    viewModel.clearMessages()
                },
                label = { Text("Password") },
                singleLine = true,
                enabled = !state.isLoading,
                isError = state.error != null,
                visualTransformation = if (showPassword) VisualTransformation.None else PasswordVisualTransformation(),
                trailingIcon = {
                    IconButton(onClick = { showPassword = !showPassword }) {
                        Icon(
                            if (showPassword) Icons.Default.VisibilityOff else Icons.Default.Visibility,
                            contentDescription = tr(if (showPassword) "Hide password" else "Show password")
                        )
                    }
                },
                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Password, imeAction = ImeAction.Done),
                keyboardActions = KeyboardActions(onDone = { signIn() }),
                modifier = Modifier.fillMaxWidth(),
                shape = RoundedCornerShape(14.dp)
            )
            state.error?.let { ErrorText(it) }
            BigButton(
                "Sign in",
                loading = state.isLoading,
                enabled = loginId.isNotBlank() && password.isNotBlank(),
                onClick = ::signIn
            )
            Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                TextButton(onClick = { legalPage = LegalPage.TERMS }, contentPadding = FlushStart) { Text("Terms of use") }
                TextButton(onClick = { legalPage = LegalPage.PRIVACY }, contentPadding = FlushStart) { Text("Privacy policy") }
            }
        }
    }
}
