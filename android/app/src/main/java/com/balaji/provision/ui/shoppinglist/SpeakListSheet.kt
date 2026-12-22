package com.balaji.provision.ui.shoppinglist

import android.Manifest
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.provider.Settings
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Mic
import androidx.compose.material.icons.filled.Pause
import androidx.compose.material3.Button
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilledIconButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalLifecycleOwner
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.core.content.ContextCompat
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import com.balaji.provision.ui.components.SpeechListener
import com.balaji.provision.ui.i18n.AppLanguage
import com.balaji.provision.ui.i18n.LocalAppStrings
import com.balaji.provision.ui.i18n.LocalizedText as Text
import com.balaji.provision.ui.i18n.tr
import com.balaji.provision.ui.theme.BalajiDesign

/**
 * Speaking a whole list. The microphone stays on through pauses, every item appears as it is
 * heard with the product found for it, and nothing goes on the list until the customer says so.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun SpeakListSheet(
    heard: List<HeardItem>,
    hints: List<String>,
    onHeard: (List<String>) -> Unit,
    onRemove: (String) -> Unit,
    onAdd: () -> Unit,
    onDismiss: () -> Unit
) {
    val context = LocalContext.current
    val hindi = LocalAppStrings.current.language == AppLanguage.HINDI
    val hear by rememberUpdatedState(onHeard)
    val listener = remember(hindi) {
        // Indian English writes "chini" and "atta" as they are said.
        SpeechListener(context.applicationContext, if (hindi) "hi-IN" else "en-IN", hints) { hear(it) }
    }
    var refused by remember { mutableStateOf(false) }
    val askPermission = rememberLauncherForActivityResult(
        ActivityResultContracts.RequestPermission()
    ) { allowed ->
        refused = !allowed
        if (allowed) listener.start()
    }
    fun start() {
        val allowed = ContextCompat.checkSelfPermission(context, Manifest.permission.RECORD_AUDIO) ==
            PackageManager.PERMISSION_GRANTED
        refused = false
        if (allowed) listener.start() else askPermission.launch(Manifest.permission.RECORD_AUDIO)
    }

    LaunchedEffect(listener) { start() }
    val lifecycleOwner = LocalLifecycleOwner.current
    DisposableEffect(listener, lifecycleOwner) {
        // Never listens while the app is not on screen.
        val observer = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_PAUSE) listener.stop()
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose {
            lifecycleOwner.lifecycle.removeObserver(observer)
            listener.release()
        }
    }

    val listState = rememberLazyListState()
    LaunchedEffect(heard.size) {
        if (heard.isNotEmpty()) listState.animateScrollToItem(heard.lastIndex)
    }

    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true),
        containerColor = MaterialTheme.colorScheme.background
    ) {
        // The microphone and the button stay put; only the items between them scroll.
        Column(
            modifier = Modifier
                .navigationBarsPadding()
                .padding(start = 16.dp, end = 16.dp, bottom = 16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Column(
                modifier = Modifier.fillMaxWidth(),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                MicButton(listener) { if (listener.listening) listener.stop() else start() }
                Text(
                    text = when {
                        refused || listener.problem == SpeechListener.Problem.NoPermission ->
                            "Allow the microphone to speak your list."
                        listener.problem == SpeechListener.Problem.NoConnection ->
                            "No internet connection. Check it and tap the microphone."
                        listener.problem == SpeechListener.Problem.Unavailable ->
                            "The microphone could not start. Try again, or type your list."
                        listener.listening -> "Listening. Say all your items."
                        else -> "Tap the microphone to speak"
                    },
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.SemiBold,
                    textAlign = TextAlign.Center,
                    modifier = Modifier.semantics { liveRegion = LiveRegionMode.Polite }
                )
                if (refused) {
                    TextButton(
                        onClick = {
                            context.startActivity(
                                Intent(
                                    Settings.ACTION_APPLICATION_DETAILS_SETTINGS,
                                    Uri.fromParts("package", context.packageName, null)
                                )
                            )
                        }
                    ) { Text("Open settings") }
                }
                // Always two lines high, so the list below does not jump with every word.
                Text(
                    text = listener.partial.ifEmpty { tr("Like: chini 2 kilo, rusk, bread, doodh 2 packet") },
                    localize = false,
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    textAlign = TextAlign.Center,
                    minLines = 2,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis
                )
            }

            if (heard.isNotEmpty()) {
                LazyColumn(
                    state = listState,
                    modifier = Modifier.weight(1f, fill = false),
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    items(heard, key = { it.id }) { item -> HeardRow(item) { onRemove(item.id) } }
                }
            }

            Button(
                onClick = {
                    // Takes in the words still being spoken before the list is added.
                    listener.stop()
                    onAdd()
                },
                enabled = heard.isNotEmpty() || listener.partial.isNotBlank(),
                modifier = Modifier.fillMaxWidth().heightIn(min = BalajiDesign.MinTouchTarget)
            ) {
                Text(
                    when (heard.size) {
                        0 -> "Add to list"
                        1 -> "Add 1 item to list"
                        else -> "Add ${heard.size} items to list"
                    }
                )
            }
        }
    }
}

@Composable
private fun MicButton(listener: SpeechListener, onClick: () -> Unit) {
    val ring by animateFloatAsState(if (listener.listening) 1f + listener.level * 0.35f else 1f, label = "mic")
    Box(contentAlignment = Alignment.Center, modifier = Modifier.size(112.dp)) {
        if (listener.listening) {
            Box(
                modifier = Modifier
                    .size(80.dp)
                    .graphicsLayer {
                        scaleX = ring
                        scaleY = ring
                    }
                    .background(MaterialTheme.colorScheme.primary.copy(alpha = 0.25f), CircleShape)
            )
        }
        FilledIconButton(onClick = onClick, modifier = Modifier.size(72.dp)) {
            Icon(
                if (listener.listening) Icons.Filled.Pause else Icons.Filled.Mic,
                contentDescription = tr(if (listener.listening) "Stop listening" else "Start listening"),
                modifier = Modifier.size(32.dp)
            )
        }
    }
}

@Composable
private fun HeardRow(item: HeardItem, onRemove: () -> Unit) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .background(MaterialTheme.colorScheme.surface, RoundedCornerShape(BalajiDesign.RadiusControl))
            .padding(start = 14.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Column(modifier = Modifier.weight(1f).padding(vertical = 8.dp)) {
            Text(
                text = listOf(item.item, item.quantity).filter { it.isNotBlank() }.joinToString(" · "),
                localize = false,
                style = MaterialTheme.typography.titleSmall
            )
            Text(
                text = item.product?.name ?: tr("Not found in the store"),
                localize = false,
                style = MaterialTheme.typography.bodySmall,
                color = if (item.product == null) MaterialTheme.colorScheme.error
                else MaterialTheme.colorScheme.onSurfaceVariant
            )
        }
        IconButton(onClick = onRemove) {
            Icon(Icons.Filled.Close, contentDescription = tr("Remove ${item.item}"))
        }
    }
}
