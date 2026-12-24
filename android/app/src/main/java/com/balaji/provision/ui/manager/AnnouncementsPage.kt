package com.balaji.provision.ui.manager

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import com.balaji.provision.domain.model.Announcement
import com.balaji.provision.ui.components.OutlinedTextField
import com.balaji.provision.ui.components.TextButton
import com.balaji.provision.ui.i18n.LocalizedText as Text
import com.balaji.provision.ui.i18n.tr
import com.balaji.provision.ui.theme.BalajiDesign
import com.balaji.provision.ui.theme.appColors

/** Type a message, check it, send it to every customer. The server allows managers and store staff. */
@Composable
internal fun AnnouncementsPage(viewModel: AnnouncementsViewModel = hiltViewModel()) {
    val state by viewModel.state.collectAsState()
    LaunchedEffect(Unit) { viewModel.load() }
    AnnouncementsContent(state, viewModel::setTitle, viewModel::setBody, viewModel::send, viewModel::load)
}

@Composable
internal fun AnnouncementsContent(
    state: AnnouncementsUiState,
    onTitle: (String) -> Unit,
    onBody: (String) -> Unit,
    onSend: () -> Unit,
    onRetry: () -> Unit
) {
    var confirming by remember { mutableStateOf(false) }
    val focus = LocalFocusManager.current
    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        item(key = "write") {
            Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                MessageBox(state.title, onTitle, "Title", ANNOUNCEMENT_TITLE_MAX, lines = 1, enabled = !state.isSending)
                MessageBox(state.body, onBody, "Message", ANNOUNCEMENT_BODY_MAX, lines = 3, enabled = !state.isSending)
                state.sendError?.let {
                    Text(
                        it,
                        color = MaterialTheme.colorScheme.error,
                        modifier = Modifier.semantics { liveRegion = LiveRegionMode.Polite }
                    )
                }
                state.sentTo?.let {
                    Text(
                        if (it == 1) "Sent. It arrives on 1 phone within a minute." else "Sent. It arrives on $it phones within a minute.",
                        color = MaterialTheme.appColors.success,
                        fontWeight = FontWeight.SemiBold,
                        modifier = Modifier.semantics { liveRegion = LiveRegionMode.Polite }
                    )
                }
                Button(
                    onClick = {
                        focus.clearFocus()
                        confirming = true
                    },
                    enabled = state.canSend,
                    shape = RoundedCornerShape(BalajiDesign.RadiusCard),
                    modifier = Modifier.fillMaxWidth().heightIn(min = BalajiDesign.PrimaryCtaHeight)
                ) {
                    if (state.isSending) {
                        CircularProgressIndicator(Modifier.size(22.dp), strokeWidth = 2.dp)
                    } else {
                        Text("Send to customers", style = MaterialTheme.typography.titleMedium)
                    }
                }
            }
        }
        item(key = "sent_title") {
            Text(
                "Sent before",
                style = MaterialTheme.typography.titleLarge,
                fontWeight = FontWeight.Bold,
                modifier = Modifier.padding(top = 8.dp).semantics { heading() }
            )
        }
        when {
            state.loadError != null -> item(key = "error") {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(state.loadError, color = MaterialTheme.colorScheme.error, modifier = Modifier.weight(1f))
                    TextButton(onClick = onRetry) { Text("Retry") }
                }
            }
            state.isLoading && state.sent.isEmpty() -> item(key = "loading") { CircularProgressIndicator() }
            state.sent.isEmpty() -> item(key = "none") {
                Text("Nothing sent yet.", color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
            else -> items(state.sent, key = { it.id }) { SentCard(it) }
        }
    }

    if (confirming) {
        AlertDialog(
            onDismissRequest = { confirming = false },
            title = { Text("Send this to all customers?") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                    StaffCard {
                        Column(Modifier.padding(12.dp)) {
                            Text(state.title.trim(), localize = false, fontWeight = FontWeight.Bold, color = MaterialTheme.colorScheme.onSurface)
                            Text(state.body.trim(), localize = false, color = MaterialTheme.colorScheme.onSurface)
                        }
                    }
                    state.phones?.let {
                        Text(if (it == 1) "It goes to 1 phone." else "It goes to $it phones.", fontWeight = FontWeight.SemiBold)
                    }
                    Text("It cannot be taken back.", color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
            },
            confirmButton = {
                TextButton(onClick = {
                    confirming = false
                    onSend()
                }) { Text("Send") }
            },
            dismissButton = { TextButton(onClick = { confirming = false }) { Text("Go back") } }
        )
    }
}

@Composable
private fun MessageBox(value: String, onChange: (String) -> Unit, label: String, max: Int, lines: Int, enabled: Boolean) {
    OutlinedTextField(
        value = value,
        onValueChange = onChange,
        label = { Text(label) },
        supportingText = { Text("${value.length} / $max", localize = false) },
        enabled = enabled,
        singleLine = lines == 1,
        minLines = lines,
        keyboardOptions = KeyboardOptions(capitalization = KeyboardCapitalization.Sentences),
        modifier = Modifier.fillMaxWidth()
    )
}

@Composable
private fun SentCard(message: Announcement) {
    StaffCard {
        Column(Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
            Text(message.title, localize = false, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
            Text(message.body, localize = false, style = MaterialTheme.typography.bodyMedium)
            Text(
                "${formatWhen(message.createdAt)} · ${tr(announcementStatus(message.status))}",
                localize = false,
                style = MaterialTheme.typography.bodySmall,
                color = if (message.status == "failed") MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.onSurfaceVariant
            )
        }
    }
}

internal fun announcementStatus(status: String): String = when (status) {
    "sent" -> "Sent"
    "sending" -> "Being sent"
    "not_sent" -> "No phone reached"
    else -> "Not sent"
}
