package com.balaji.provision.ui.onboarding

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.unit.dp
import com.balaji.provision.ui.auth.BigButton
import com.balaji.provision.ui.auth.ErrorText
import com.balaji.provision.ui.auth.FlushStart
import com.balaji.provision.ui.auth.SignInHeader
import com.balaji.provision.ui.auth.StepTitle
import com.balaji.provision.ui.auth.readablePhone
import com.balaji.provision.ui.i18n.AppLanguage
import com.balaji.provision.ui.i18n.LocalizedText as Text

/**
 * The one question a new customer answers before the shop opens: their name. The delivery address
 * is asked for in the basket, when there is something to deliver (owner, 2026-12-22).
 */
@Composable
fun CustomerDetailsScreen(
    phone: String?,
    isSaving: Boolean,
    accountError: String?,
    language: AppLanguage,
    onLanguageChange: (AppLanguage) -> Unit,
    onSaveName: (String, (Boolean, String?) -> Unit) -> Unit,
    onSignOut: () -> Unit
) {
    var name by rememberSaveable { mutableStateOf("") }
    var error by rememberSaveable { mutableStateOf<String?>(null) }
    fun save() {
        if (name.isBlank() || isSaving) return
        onSaveName(name.trim()) { saved, message -> error = if (saved) null else message }
    }
    Column(modifier = Modifier.fillMaxSize().verticalScroll(rememberScrollState())) {
        SignInHeader(
            title = "Balaji Provision Store",
            subtitle = "You are signed in",
            language = language,
            onLanguageChange = onLanguageChange
        )
        Column(
            modifier = Modifier.padding(horizontal = 20.dp, vertical = 24.dp),
            verticalArrangement = Arrangement.spacedBy(16.dp)
        ) {
            StepTitle("What is your name?", "We use it on your orders.")
            OutlinedTextField(
                value = name,
                onValueChange = {
                    name = it
                    error = null
                },
                label = { Text("Full name") },
                singleLine = true,
                enabled = !isSaving,
                isError = error != null,
                keyboardOptions = KeyboardOptions(
                    capitalization = KeyboardCapitalization.Words,
                    imeAction = ImeAction.Done
                ),
                keyboardActions = KeyboardActions(onDone = { save() }),
                modifier = Modifier.fillMaxWidth(),
                shape = RoundedCornerShape(14.dp)
            )
            (error ?: accountError)?.let { ErrorText(it) }
            BigButton("Start shopping", loading = isSaving, enabled = name.isNotBlank(), onClick = ::save)
            TextButton(onClick = onSignOut, enabled = !isSaving, contentPadding = FlushStart) {
                Text(if (phone.isNullOrBlank()) "Use a different mobile number" else "Not ${readablePhone(phone)}? Sign out")
            }
        }
    }
}
