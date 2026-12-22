package com.balaji.provision.ui.driver

import com.balaji.provision.ui.auth.FlushStart
import com.balaji.provision.ui.components.openDirections
import com.balaji.provision.ui.components.dial
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.Map
import androidx.compose.material.icons.filled.Phone
import androidx.compose.material.icons.filled.Warning
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import com.balaji.provision.ui.components.OutlinedButton
import com.balaji.provision.ui.components.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Surface
import com.balaji.provision.ui.components.TextButton
import androidx.compose.runtime.Composable
import java.io.File
import com.balaji.provision.ui.theme.BalajiDesign
import com.balaji.provision.ui.staff.StaffHeader
import com.balaji.provision.ui.manager.StaffCard
import com.balaji.provision.ui.manager.OrderStatusChip
import com.balaji.provision.ui.manager.LookCard
import com.balaji.provision.ui.manager.AppLook
import com.balaji.provision.ui.i18n.tr
import com.balaji.provision.ui.i18n.LocalizedText as Text
import com.balaji.provision.ui.i18n.LocalAppStrings
import androidx.core.content.FileProvider
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.material3.FilledTonalButton
import androidx.compose.foundation.layout.heightIn
import androidx.activity.compose.BackHandler
import android.widget.Toast
import android.net.Uri
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalLifecycleOwner
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import com.balaji.provision.domain.model.RiderOrder
import com.balaji.provision.domain.model.formatPaise
import com.balaji.provision.ui.proof.OrderProofViewModel
import com.balaji.provision.ui.theme.appColors

@Composable
fun DriverScreen(
    look: AppLook,
    onSignOut: () -> Unit,
    viewModel: DriverViewModel = hiltViewModel()
) {
    val state by viewModel.state.collectAsState()
    val snackbarHostState = remember { SnackbarHostState() }
    val context = LocalContext.current
    val lifecycleOwner = LocalLifecycleOwner.current

    var deliveredOrder by remember { mutableStateOf<RiderOrder?>(null) }
    var failedOrder by remember { mutableStateOf<RiderOrder?>(null) }

    // Delivery proof: a photo or video is mandatory before the order can be marked delivered.
    val proofViewModel: OrderProofViewModel = hiltViewModel()
    val proofState by proofViewModel.state.collectAsState()
    var proofTarget by remember { mutableStateOf<RiderOrder?>(null) }
    var settingsOpen by rememberSaveable { mutableStateOf(false) }
    val strings = LocalAppStrings.current
    BackHandler(enabled = settingsOpen) { settingsOpen = false }

    // The phone's own camera takes the photo, so the app needs no camera permission.
    var captureUri by remember { mutableStateOf<Uri?>(null) }
    val camera = rememberLauncherForActivityResult(ActivityResultContracts.TakePicture()) { taken ->
        val order = proofTarget
        val uri = captureUri
        if (taken && uri != null && order != null) proofViewModel.upload(order.id, "delivery", uri)
    }
    fun takePhoto(order: RiderOrder) {
        proofTarget = order
        val folder = File(context.cacheDir, "proofs").apply { mkdirs() }
        val uri = FileProvider.getUriForFile(
            context, "${context.packageName}.fileprovider", File(folder, "proof-${System.currentTimeMillis()}.jpg")
        )
        captureUri = uri
        runCatching { camera.launch(uri) }.onFailure {
            Toast.makeText(context, strings.text("No camera app found"), Toast.LENGTH_SHORT).show()
        }
    }
    val proofPicker = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenDocument()
    ) { uri ->
        val order = proofTarget
        if (uri != null && order != null) {
            proofViewModel.upload(order.id, "delivery", uri)
        }
    }

    DisposableEffect(lifecycleOwner) {
        viewModel.startPolling()
        val observer = LifecycleEventObserver { _, event ->
            when (event) {
                Lifecycle.Event.ON_START -> viewModel.startPolling()
                Lifecycle.Event.ON_STOP -> viewModel.stopPolling()
                else -> Unit
            }
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose {
            lifecycleOwner.lifecycle.removeObserver(observer)
            viewModel.stopPolling()
        }
    }

    LaunchedEffect(state.message) {
        state.message?.let {
            snackbarHostState.showSnackbar(strings.text(it))
            viewModel.consumeMessage()
        }
    }
    LaunchedEffect(state.actionError) {
        state.actionError?.let {
            snackbarHostState.showSnackbar(strings.text(it))
            viewModel.consumeActionError()
        }
    }

    Scaffold(
        // MainAppScreen owns the system-bar insets; asking Scaffold for them
        // again would double the gap above the header.
        contentWindowInsets = WindowInsets(0, 0, 0, 0),
        snackbarHost = { SnackbarHost(snackbarHostState) },
        topBar = {
            if (settingsOpen) {
                StaffHeader("Settings", null, onBack = { settingsOpen = false })
            } else {
                val active = state.orders.count { it.isActive }
                StaffHeader(
                    title = "My deliveries",
                    subtitle = if (active == 1) "1 active delivery" else "$active active deliveries",
                    refreshing = state.isRefreshing,
                    onRefresh = viewModel::refresh,
                    onSettings = { settingsOpen = true }
                )
            }
        }
    ) { padding ->
        Box(
            modifier = Modifier
                .fillMaxSize()
                .padding(padding)
        ) {
            when {
                settingsOpen -> Column(
                    modifier = Modifier.padding(16.dp),
                    verticalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    LookCard(look)
                    OutlinedButton(
                        onClick = onSignOut,
                        modifier = Modifier.fillMaxWidth().heightIn(min = BalajiDesign.MinTouchTarget)
                    ) { Text("Sign out") }
                }
                state.isInitialLoading -> CircularProgressIndicator(
                    modifier = Modifier.align(Alignment.Center)
                )
                state.orders.isEmpty() && state.error != null -> ErrorState(
                    message = state.error!!,
                    onRetry = viewModel::refresh
                )
                state.orders.isEmpty() -> EmptyState()
                else -> LazyColumn(
                    modifier = Modifier.fillMaxSize(),
                    contentPadding = androidx.compose.foundation.layout.PaddingValues(16.dp),
                    verticalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    state.error?.let { message ->
                        item {
                            ErrorBanner(
                                message = message,
                                onRetry = viewModel::refresh,
                                onDismiss = viewModel::dismissError
                            )
                        }
                    }
                    items(state.orders, key = { it.id }) { order ->
                        RiderOrderCard(
                            order = order,
                            updating = state.updatingOrderId == order.id,
                            anyUpdating = state.updatingOrderId != null,
                            onStartDelivery = {
                                viewModel.updateStatus(order, "out_for_delivery")
                            },
                            onDelivered = { deliveredOrder = order },
                            onFailed = { failedOrder = order },
                            onCall = { dial(context, order.address?.phone) },
                            onNavigate = { openDirections(context, order.address?.lat, order.address?.lng, order.orderNumber) }
                        )
                    }
                }
            }
        }
    }

    LaunchedEffect(deliveredOrder?.id) {
        deliveredOrder?.let { proofViewModel.load(it.id) }
    }

    LaunchedEffect(proofState.message) {
        proofState.message?.let {
            snackbarHostState.showSnackbar(strings.text(it))
            proofViewModel.consumeMessage()
        }
    }

    deliveredOrder?.let { order ->
        val hasProof = proofState.proofs.containsKey("delivery")
        val uploading = proofState.uploadingStage != null
        AlertDialog(
            onDismissRequest = { if (!uploading) deliveredOrder = null },
            title = { Text("Confirm delivery") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Text(
                        if (order.isCod) {
                            "Mark order ${order.orderNumber} as delivered and record " +
                                "${formatPaise(order.grandTotalPaise)} cash collected?"
                        } else {
                            "Mark order ${order.orderNumber} as delivered?"
                        }
                    )
                    Text(
                        text = if (hasProof) {
                            "Photo added."
                        } else {
                            "Take a photo of the delivered items first."
                        },
                        style = MaterialTheme.typography.bodySmall,
                        color = if (hasProof) MaterialTheme.appColors.accentText
                        else MaterialTheme.colorScheme.error
                    )
                    Button(
                        onClick = { takePhoto(order) },
                        enabled = !uploading,
                        modifier = Modifier.fillMaxWidth().heightIn(min = BalajiDesign.MinTouchTarget)
                    ) { Text(if (hasProof) "Take another photo" else "Take photo") }
                    TextButton(
                        onClick = {
                            proofTarget = order
                            proofPicker.launch(arrayOf("image/*", "video/*"))
                        },
                        enabled = !uploading
                    ) { Text("From gallery") }
                    if (uploading) {
                        Row(
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            CircularProgressIndicator(
                                modifier = Modifier.size(16.dp),
                                strokeWidth = 2.dp
                            )
                            Text("Uploading proof…", style = MaterialTheme.typography.bodySmall)
                        }
                    }
                }
            },
            confirmButton = {
                TextButton(
                    onClick = {
                        viewModel.updateStatus(order, "delivered")
                        deliveredOrder = null
                    },
                    enabled = hasProof && !uploading
                ) { Text("Yes, delivered") }
            },
            dismissButton = {
                TextButton(onClick = { deliveredOrder = null }, enabled = !uploading) {
                    Text("Cancel")
                }
            }
        )
    }

    failedOrder?.let { order ->
        FailedDeliveryDialog(
            order = order,
            onDismiss = { failedOrder = null },
            onConfirm = { reason ->
                viewModel.updateStatus(order, "delivery_failed", reason)
                failedOrder = null
            }
        )
    }
}

/** One delivery: where, how much cash, and one main button. */
@Composable
private fun RiderOrderCard(
    order: RiderOrder,
    updating: Boolean,
    anyUpdating: Boolean,
    onStartDelivery: () -> Unit,
    onDelivered: () -> Unit,
    onFailed: () -> Unit,
    onCall: () -> Unit,
    onNavigate: () -> Unit
) {
    val address = order.address
    val scheme = MaterialTheme.colorScheme
    var itemsOpen by rememberSaveable(order.id) { mutableStateOf(false) }
    StaffCard {
        Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(
                    "#${order.orderNumber}",
                    localize = false,
                    style = MaterialTheme.typography.titleSmall,
                    color = scheme.onSurfaceVariant,
                    modifier = Modifier.weight(1f)
                )
                OrderStatusChip(order.status)
            }
            if (address != null) {
                Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                    Text(
                        address.recipientName.ifBlank { tr("Customer") },
                        localize = false,
                        style = MaterialTheme.typography.titleLarge,
                        fontWeight = FontWeight.Bold
                    )
                    Text(address.displayAddress, localize = false, style = MaterialTheme.typography.bodyLarge)
                }
            }
            order.customerNote?.takeIf { it.isNotBlank() }?.let { note ->
                Surface(
                    color = scheme.tertiaryContainer,
                    shape = RoundedCornerShape(BalajiDesign.RadiusControl),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Text(
                        "${tr("Note")}: $note",
                        localize = false,
                        modifier = Modifier.padding(10.dp),
                        fontWeight = FontWeight.SemiBold,
                        color = scheme.onTertiaryContainer
                    )
                }
            }
            Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                BigContact("Call", Icons.Default.Phone, !address?.phone.isNullOrBlank(), onCall, Modifier.weight(1f))
                BigContact("Map", Icons.Default.Map, address?.hasCoordinates == true, onNavigate, Modifier.weight(1f))
            }
            if (address != null && !address.hasCoordinates) {
                Text(
                    "No pinned map location. Use the address text.",
                    style = MaterialTheme.typography.bodySmall,
                    color = scheme.onSurfaceVariant
                )
            }
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(
                    when {
                        !order.isCod -> "Already paid"
                        order.status == "delivered" -> "Cash collected"
                        else -> "Collect cash"
                    },
                    style = MaterialTheme.typography.titleMedium,
                    modifier = Modifier.weight(1f)
                )
                if (order.isCod) {
                    Text(
                        formatPaise(order.codCollectedPaise?.takeIf { order.status == "delivered" } ?: order.grandTotalPaise),
                        localize = false,
                        style = MaterialTheme.typography.headlineSmall,
                        fontWeight = FontWeight.Bold,
                        color = MaterialTheme.appColors.accentText
                    )
                }
            }
            if (itemsOpen) {
                order.items.forEach { item ->
                    Text("${item.displayQty}  ${item.name}", localize = false, style = MaterialTheme.typography.bodyLarge)
                }
            }
            TextButton(onClick = { itemsOpen = !itemsOpen }, contentPadding = FlushStart) {
                Text(if (itemsOpen) "Hide items" else "${tr("Items")} (${order.items.size})", localize = itemsOpen)
            }
            val main = order.actions.firstOrNull { it.toStatus != "delivery_failed" }
            if (main != null) {
                Button(
                    onClick = if (main.toStatus == "delivered") onDelivered else onStartDelivery,
                    enabled = !anyUpdating,
                    shape = RoundedCornerShape(BalajiDesign.RadiusCard),
                    modifier = Modifier.fillMaxWidth().heightIn(min = BalajiDesign.PrimaryCtaHeight)
                ) {
                    Text(
                        when {
                            updating -> "Updating…"
                            main.toStatus == "delivered" -> "Delivered"
                            else -> "Start delivery"
                        },
                        style = MaterialTheme.typography.titleMedium
                    )
                }
            }
            if (order.actions.any { it.toStatus == "delivery_failed" }) {
                TextButton(onClick = onFailed, enabled = !anyUpdating, modifier = Modifier.fillMaxWidth()) {
                    Text("Could not deliver", color = scheme.error)
                }
            }
        }
    }
}

@Composable
private fun BigContact(label: String, icon: ImageVector, enabled: Boolean, onClick: () -> Unit, modifier: Modifier) {
    FilledTonalButton(
        onClick = onClick,
        enabled = enabled,
        shape = RoundedCornerShape(BalajiDesign.RadiusControl),
        modifier = modifier.heightIn(min = BalajiDesign.PrimaryCtaHeight)
    ) {
        Icon(icon, contentDescription = null)
        Text(label, style = MaterialTheme.typography.titleMedium, modifier = Modifier.padding(start = 8.dp))
    }
}

@Composable
private fun FailedDeliveryDialog(
    order: RiderOrder,
    onDismiss: () -> Unit,
    onConfirm: (String) -> Unit
) {
    var reason by remember(order.id) { mutableStateOf("") }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Could not deliver") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text("The order goes back to the store.")
                OutlinedTextField(
                    value = reason,
                    onValueChange = { reason = it },
                    label = { Text("Reason") },
                    placeholder = { Text("Customer unavailable, wrong address…") },
                    modifier = Modifier.fillMaxWidth(),
                    singleLine = true,
                    keyboardOptions = KeyboardOptions(
                        capitalization = KeyboardCapitalization.Sentences,
                        imeAction = ImeAction.Done
                    )
                )
            }
        },
        confirmButton = {
            TextButton(
                onClick = { onConfirm(reason.trim()) },
                enabled = reason.isNotBlank()
            ) { Text("Mark failed") }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) { Text("Cancel") }
        }
    )
}

@Composable
private fun EmptyState() {
    Column(
        modifier = Modifier
            .fillMaxSize()
            .padding(32.dp),
        verticalArrangement = Arrangement.Center,
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        Icon(
            Icons.Default.CheckCircle,
            contentDescription = null,
            modifier = Modifier.size(56.dp),
            tint = MaterialTheme.colorScheme.primary
        )
        Spacer(Modifier.height(12.dp))
        Text(
            "No assigned deliveries",
            style = MaterialTheme.typography.titleMedium
        )
        Text(
            "Orders assigned to you by the store will appear here.",
            textAlign = TextAlign.Center,
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )
    }
}

@Composable
private fun ErrorState(message: String, onRetry: () -> Unit) {
    Column(
        modifier = Modifier
            .fillMaxSize()
            .padding(32.dp),
        verticalArrangement = Arrangement.Center,
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        Icon(
            Icons.Default.Warning,
            contentDescription = null,
            modifier = Modifier.size(48.dp),
            tint = MaterialTheme.colorScheme.error
        )
        Spacer(Modifier.height(12.dp))
        Text(message, style = MaterialTheme.typography.bodyMedium)
        Spacer(Modifier.height(12.dp))
        Button(onClick = onRetry) { Text("Retry") }
    }
}

@Composable
private fun ErrorBanner(message: String, onRetry: () -> Unit, onDismiss: () -> Unit) {
    Surface(
        color = MaterialTheme.colorScheme.errorContainer,
        shape = RoundedCornerShape(12.dp),
        modifier = Modifier.fillMaxWidth()
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text(
                message,
                modifier = Modifier.weight(1f),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onErrorContainer
            )
            TextButton(onClick = onRetry) { Text("Retry") }
            TextButton(onClick = onDismiss) { Text("Dismiss") }
        }
    }
}
