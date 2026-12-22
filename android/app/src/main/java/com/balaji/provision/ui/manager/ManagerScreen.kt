package com.balaji.provision.ui.manager

import android.net.Uri
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Logout
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Store
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.ScrollableTabRow
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Tab
import androidx.compose.material3.Text
import com.balaji.provision.ui.components.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import com.balaji.provision.domain.model.LowStockProduct
import com.balaji.provision.domain.model.ManagerOrderLine
import com.balaji.provision.ui.labels.BarcodeLabelScreen
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import com.balaji.provision.ui.theme.appColors

@Composable
fun ManagerScreen(
    role: String,
    onSignOut: () -> Unit,
    viewModel: ManagerViewModel = hiltViewModel()
) {
    val state by viewModel.state.collectAsState()
    val snackbarHostState = remember { SnackbarHostState() }
    var selectedTab by rememberSaveable { mutableStateOf(0) }
    var reasonAction by remember { mutableStateOf<ReasonAction?>(null) }
    var showRiderPicker by remember { mutableStateOf(false) }
    var adjustingProduct by remember { mutableStateOf<LowStockProduct?>(null) }
    var editingPriceProduct by remember { mutableStateOf<com.balaji.provision.domain.model.Product?>(null) }
    var removingItem by remember { mutableStateOf<ManagerOrderLine?>(null) }
    // Inventory → Barcode Labels opens a self-contained full-screen module; the
    // tab row and store switch underneath are not part of the label workflow.
    var labelsOpen by rememberSaveable { mutableStateOf(false) }

    // Dispatch/delivery proof. The server rejects the transition without it; the UI
    // blocks it first so staff get an explanation instead of an error.
    val proofViewModel: com.balaji.provision.ui.proof.OrderProofViewModel = hiltViewModel()
    val proofState by proofViewModel.state.collectAsState()
    var proofStage by remember { mutableStateOf("dispatch") }
    val managerScope = rememberCoroutineScope()
    val proofPicker = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenDocument()
    ) { uri ->
        val orderId = state.selectedOrderId
        if (uri != null && orderId != null) {
            proofViewModel.upload(orderId, proofStage, uri)
        }
    }

    val context = LocalContext.current
    var proofMenuStage by remember { mutableStateOf<String?>(null) }
    var captureUri by remember { mutableStateOf<Uri?>(null) }

    // Camera and video come from the system apps through FileProvider, so the staff
    // build needs no CAMERA permission and no new manifest entry.
    fun newCaptureUri(extension: String): Uri {
        val dir = java.io.File(context.cacheDir, "proofs").apply { mkdirs() }
        val file = java.io.File(dir, "proof-${System.currentTimeMillis()}.$extension")
        return androidx.core.content.FileProvider.getUriForFile(
            context,
            "${context.packageName}.fileprovider",
            file
        )
    }

    val capturePhoto = rememberLauncherForActivityResult(ActivityResultContracts.TakePicture()) { ok ->
        val uri = captureUri
        val orderId = state.selectedOrderId
        if (ok && uri != null && orderId != null) {
            proofViewModel.upload(orderId, proofStage, uri)
        }
    }
    val captureVideo = rememberLauncherForActivityResult(ActivityResultContracts.CaptureVideo()) { ok ->
        val uri = captureUri
        val orderId = state.selectedOrderId
        if (ok && uri != null && orderId != null) {
            proofViewModel.upload(orderId, proofStage, uri)
        }
    }

    proofMenuStage?.let { stage ->
        AlertDialog(
            onDismissRequest = { proofMenuStage = null },
            title = { Text("Verification proof") },
            text = {
                Text(
                    if (stage == "dispatch") {
                        "Capture a photo or record a video of the packed order. A proof is required before Out for delivery."
                    } else {
                        "Capture a photo or record a video at handover. A proof is required before Delivered."
                    }
                )
            },
            confirmButton = {
                TextButton(onClick = {
                    val uri = newCaptureUri("jpg")
                    captureUri = uri
                    proofMenuStage = null
                    capturePhoto.launch(uri)
                }) { Text("Take photo") }
            },
            dismissButton = {
                Row {
                    TextButton(onClick = {
                        val uri = newCaptureUri("mp4")
                        captureUri = uri
                        proofMenuStage = null
                        captureVideo.launch(uri)
                    }) { Text("Record video") }
                    TextButton(onClick = {
                        proofMenuStage = null
                        proofPicker.launch(arrayOf("image/*", "video/*"))
                    }) { Text("Upload file") }
                }
            }
        )
    }

    LaunchedEffect(state.selectedOrderId) {
        state.selectedOrderId?.let { proofViewModel.load(it) }
    }
    LaunchedEffect(proofState.message) {
        proofState.message?.let {
            snackbarHostState.showSnackbar(it)
            proofViewModel.consumeMessage()
        }
    }

    // The server opens and closes the store at the web hours; follow it without a manual refresh.
    LaunchedEffect(Unit) {
        while (true) {
            delay(60_000)
            viewModel.refreshStoreStatus()
        }
    }

    LaunchedEffect(state.message) {
        state.message?.let {
            snackbarHostState.showSnackbar(it)
            viewModel.consumeMessage()
        }
    }
    LaunchedEffect(state.actionError, adjustingProduct) {
        if (adjustingProduct == null) {
            state.actionError?.let {
                snackbarHostState.showSnackbar(it)
                viewModel.consumeActionError()
            }
        }
    }

    if (labelsOpen) {
        BackHandler { labelsOpen = false }
        BarcodeLabelScreen(onBack = { labelsOpen = false })
        return
    }

    Scaffold(
        // MainAppScreen owns the system-bar insets; asking Scaffold for them
        // again would double the gap above the header.
        contentWindowInsets = WindowInsets(0, 0, 0, 0),
        snackbarHost = { SnackbarHost(snackbarHostState) },
        topBar = {
            ManagerHeader(
                role = role,
                refreshing = state.isRefreshing,
                onRefresh = viewModel::refresh,
                onSignOut = onSignOut
            )
        }
    ) { padding ->
        if (state.itemsPageOrderId != null) {
            // Full-screen "See items" page replaces the tab content.
            OrderItemsPage(
                state = state,
                onBack = viewModel::closeItemsPage,
                onRetry = { state.itemsPageOrderId?.let(viewModel::openItemsPage) },
                modifier = Modifier
                    .fillMaxSize()
                    .padding(padding)
            )
        } else {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(padding)
        ) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 16.dp, vertical = 8.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = if (state.storeOpen) "Store is open" else "Store is closed",
                        style = MaterialTheme.typography.bodyMedium,
                        fontWeight = FontWeight.SemiBold
                    )
                    Text(
                        text = if (state.storeOpen) {
                            "Customers can browse and place orders."
                        } else {
                            "Customers see the store as closed. Orders already placed still go through."
                        },
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    state.storeHoursLabel?.let { hours ->
                        Text(
                            text = hours,
                            style = MaterialTheme.typography.labelMedium,
                            fontWeight = FontWeight.SemiBold,
                            color = MaterialTheme.appColors.accentText
                        )
                    }
                }
                Switch(
                    checked = state.storeOpen,
                    enabled = !state.isStoreToggleInProgress,
                    onCheckedChange = { viewModel.setStoreOpen(it) }
                )
            }

            // Scrollable rather than fixed: four equal-width tabs at a 1.1x font scale broke
            // "Overview" and "Requests" mid-word ("Overvie w", "Request s").
            ScrollableTabRow(
                selectedTabIndex = selectedTab,
                edgePadding = 8.dp
            ) {
                listOf("Overview", "Orders", "Stock", "Prices", "Requests").forEachIndexed { index, label ->
                    Tab(
                        selected = selectedTab == index,
                        onClick = { selectedTab = index },
                        text = {
                            Text(
                                text = label,
                                fontWeight = FontWeight.SemiBold,
                                maxLines = 1,
                                softWrap = false
                            )
                        }
                    )
                }
            }

            when {
                state.isInitialLoading && selectedTab != 2 && selectedTab != 3 -> Box(Modifier.fillMaxSize()) {
                    CircularProgressIndicator(Modifier.align(Alignment.Center))
                }
                state.error != null && state.orders.isEmpty() && selectedTab != 2 && selectedTab != 3 -> ManagerErrorState(
                    message = state.error!!,
                    onRetry = viewModel::refresh
                )
                selectedTab == 0 -> OverviewTab(
                    state = state,
                    isManager = role == "manager",
                    onOpenOrders = { selectedTab = 1 },
                    onSeeItems = viewModel::openItemsPage,
                    onOpenOrder = { order ->
                        selectedTab = 1
                        viewModel.openOrder(order.id)
                    }
                )
                selectedTab == 1 -> OrdersTab(
                    state = state,
                    onOpenOrder = viewModel::openOrder,
                    onSeeItems = viewModel::openItemsPage
                )
                selectedTab == 2 -> StockTab(
                    state = state,
                    onSearchChange = viewModel::setStockSearch,
                    onRetryProducts = viewModel::loadProducts,
                    onAdjust = {
                        viewModel.consumeActionError()
                        adjustingProduct = it
                    },
                    onOpenLabels = { labelsOpen = true }
                )
                selectedTab == 3 -> PricesTab(
                    state = state,
                    onSearchChange = viewModel::setPriceSearch,
                    onRetryProducts = viewModel::loadProducts,
                    onEditPrice = { editingPriceProduct = it }
                )
                else -> StaffRequestsTab()
            }
        }
        }
    }

    if (state.selectedOrderId != null) {
        ManagerOrderSheet(
            state = state,
            onDismiss = viewModel::closeOrder,
            onRetryItems = viewModel::reloadOrderItems,
            onRemoveItem = { removingItem = it },
            onAction = { action ->
                when {
                    action.toStatus == "out_for_delivery" && !proofState.proofs.containsKey("dispatch") -> {
                        managerScope.launch {
                            snackbarHostState.showSnackbar(
                                "Upload the dispatch photo or video first."
                            )
                        }
                    }
                    action.toStatus == "delivered" && !proofState.proofs.containsKey("delivery") -> {
                        managerScope.launch {
                            snackbarHostState.showSnackbar(
                                "Upload the delivery photo or video first."
                            )
                        }
                    }
                    action.requiresReason -> reasonAction = ReasonAction(action.toStatus, action.label)
                    else -> viewModel.transitionOrder(action.toStatus)
                }
            },
            proofs = proofState.proofs,
            uploadingStage = proofState.uploadingStage,
            openingProofStage = proofState.openingStage,
            onViewProof = { stage ->
                state.selectedOrderId?.let { orderId ->
                    proofViewModel.openProof(orderId, stage) { url -> openProofPreview(context, url) }
                }
            },
            onUploadProof = { stage ->
                proofStage = stage
                proofMenuStage = stage
            },
            onAssignRider = {
                viewModel.loadRiders()
                showRiderPicker = true
            }
        )
    }

    reasonAction?.let { action ->
        ReasonDialog(
            title = action.label,
            onDismiss = { reasonAction = null },
            onConfirm = { reason ->
                viewModel.transitionOrder(action.toStatus, reason)
                reasonAction = null
            }
        )
    }

    removingItem?.let { item ->
        ReasonDialog(
            title = "Remove ${item.name}",
            onDismiss = { removingItem = null },
            onConfirm = { reason ->
                viewModel.removeOrderItem(item, reason)
                removingItem = null
            }
        )
    }

    if (showRiderPicker) {
        RiderPickerDialog(
            riders = state.riders,
            loading = state.isRiderListLoading,
            busy = state.isActionInProgress,
            onDismiss = { showRiderPicker = false },
            onSelect = { riderId ->
                viewModel.assignRider(riderId)
                showRiderPicker = false
            }
        )
    }

    adjustingProduct?.let { product ->
        AdjustStockDialog(
            product = product,
            stockBusy = state.adjustingProductId == product.id,
            error = state.actionError,
            onDismiss = {
                viewModel.consumeActionError()
                adjustingProduct = null
            },
            onConfirmStock = { delta, note ->
                viewModel.adjustStock(product, delta, note) { adjustingProduct = null }
            }
        )
    }

    editingPriceProduct?.let { product ->
        EditPriceDialog(
            product = product,
            busy = state.updatingPriceProductId == product.id,
            onDismiss = { editingPriceProduct = null },
            onConfirm = { selling, mrp ->
                viewModel.updateProductPrice(product, selling, mrp)
                editingPriceProduct = null
            }
        )
    }
}

@Composable
private fun ManagerHeader(
    role: String,
    refreshing: Boolean,
    onRefresh: () -> Unit,
    onSignOut: () -> Unit
) {
    Surface(tonalElevation = 2.dp) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 12.dp, vertical = 8.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    "Store management",
                    style = MaterialTheme.typography.titleLarge,
                    fontWeight = FontWeight.SemiBold
                )
                Text(
                    "${role.replaceFirstChar { it.uppercase() }} account",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
            IconButton(onClick = onRefresh, enabled = !refreshing) {
                if (refreshing) {
                    CircularProgressIndicator(modifier = Modifier.size(20.dp), strokeWidth = 2.dp)
                } else {
                    Icon(Icons.Default.Refresh, contentDescription = "Refresh")
                }
            }
            IconButton(onClick = onSignOut) {
                Icon(Icons.Default.Logout, contentDescription = "Sign out")
            }
        }
    }
}
