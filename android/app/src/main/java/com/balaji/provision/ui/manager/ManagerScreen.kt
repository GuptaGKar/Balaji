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
import androidx.compose.foundation.layout.padding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Home
import androidx.compose.material.icons.filled.Inventory2
import androidx.compose.material.icons.filled.Menu
import androidx.compose.material.icons.filled.ReceiptLong
import androidx.compose.material.icons.outlined.Home
import androidx.compose.material.icons.outlined.Inventory2
import androidx.compose.material.icons.outlined.ReceiptLong
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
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
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import com.balaji.provision.domain.model.LowStockProduct
import com.balaji.provision.domain.model.ManagerOrder
import com.balaji.provision.domain.model.ManagerOrderAction
import com.balaji.provision.domain.model.ManagerOrderLine
import com.balaji.provision.domain.model.OrderGroup
import com.balaji.provision.domain.model.Product
import com.balaji.provision.ui.components.FloatingNavBar
import com.balaji.provision.ui.components.NAV_PILL_BOTTOM_MARGIN_DP
import com.balaji.provision.ui.components.NAV_PILL_RESERVE_DP
import com.balaji.provision.ui.components.NavItem
import com.balaji.provision.ui.i18n.LocalAppStrings
import com.balaji.provision.ui.i18n.LocalizedText as Text
import com.balaji.provision.ui.labels.BarcodeLabelScreen
import com.balaji.provision.ui.staff.StaffHeader
import kotlinx.coroutines.delay

private val STAFF_TABS = listOf(
    NavItem("home", "Home", Icons.Outlined.Home, Icons.Filled.Home),
    NavItem("orders", "Orders", Icons.Outlined.ReceiptLong, Icons.Filled.ReceiptLong),
    NavItem("products", "Products", Icons.Outlined.Inventory2, Icons.Filled.Inventory2),
    NavItem("more", "More", Icons.Filled.Menu)
)

private enum class StaffPage(val title: String) {
    Requests("Customer requests"),
    Announce("Send a notification")
}

/**
 * The staff app for managers and store staff, in the customer app's look: what to do now, orders,
 * products, and the rest. An order opens as a page of its own.
 */
@Composable
fun ManagerScreen(
    role: String,
    look: AppLook,
    onSignOut: () -> Unit,
    viewModel: ManagerViewModel = hiltViewModel()
) {
    val state by viewModel.state.collectAsState()
    val strings = LocalAppStrings.current
    val snackbarHostState = remember { SnackbarHostState() }
    var tab by rememberSaveable { mutableStateOf("home") }
    var group by rememberSaveable { mutableStateOf(OrderGroup.New) }
    var lowOnly by rememberSaveable { mutableStateOf(false) }
    var labelsOpen by rememberSaveable { mutableStateOf(false) }
    // A page opened from More.
    var page by rememberSaveable { mutableStateOf<StaffPage?>(null) }
    var reasonAction by remember { mutableStateOf<ReasonAction?>(null) }
    var showRiderPicker by remember { mutableStateOf(false) }
    var adjustingProduct by remember { mutableStateOf<LowStockProduct?>(null) }
    var editingPriceProduct by remember { mutableStateOf<Product?>(null) }
    var changingItem by remember { mutableStateOf<ManagerOrderLine?>(null) }

    // Dispatch/delivery proof. The server rejects the transition without it; the UI
    // blocks it first so staff get an explanation instead of an error.
    val proofViewModel: com.balaji.provision.ui.proof.OrderProofViewModel = hiltViewModel()
    val proofState by proofViewModel.state.collectAsState()
    var proofStage by remember { mutableStateOf("dispatch") }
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
            title = { Text("Add a photo or video") },
            text = {
                Text(
                    if (stage == "dispatch") {
                        "Show the packed order. It is needed before the order can go out."
                    } else {
                        "Show the handover. It is needed before the order is marked delivered."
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
                    }) { Text("From gallery") }
                }
            }
        )
    }

    LaunchedEffect(state.selectedOrderId) {
        state.selectedOrderId?.let { proofViewModel.load(it) }
    }
    LaunchedEffect(proofState.message) {
        proofState.message?.let {
            snackbarHostState.showSnackbar(strings.text(it))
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
        state.message?.let { message ->
            snackbarHostState.showSnackbar(message.lines().joinToString("\n") { strings.text(it) })
            viewModel.consumeMessage()
        }
    }
    LaunchedEffect(state.actionError, adjustingProduct) {
        if (adjustingProduct == null) {
            state.actionError?.let {
                snackbarHostState.showSnackbar(strings.text(it))
                viewModel.consumeActionError()
            }
        }
    }

    if (labelsOpen) {
        BackHandler { labelsOpen = false }
        BarcodeLabelScreen(onBack = { labelsOpen = false })
        return
    }

    val order = state.selectedOrder
    val inPage = order != null || page != null
    fun back() {
        when {
            state.selectedOrderId != null -> viewModel.closeOrder()
            page != null -> page = null
            else -> tab = "home"
        }
    }
    BackHandler(enabled = inPage || tab != "home") { back() }

    fun step(of: ManagerOrder, action: ManagerOrderAction) {
        if (action.requiresReason) {
            reasonAction = ReasonAction(of.id, action.toStatus, action.label)
        } else {
            viewModel.transitionOrder(of.id, action.toStatus)
        }
    }

    Scaffold(
        // MainAppScreen owns the system-bar insets; asking Scaffold for them
        // again would double the gap above the header.
        contentWindowInsets = WindowInsets(0, 0, 0, 0),
        snackbarHost = {
            SnackbarHost(snackbarHostState, Modifier.padding(bottom = NAV_PILL_RESERVE_DP.dp))
        },
        topBar = {
            when {
                order != null -> StaffHeader("#${order.orderNumber}", null, onBack = ::back)
                page != null -> StaffHeader(page!!.title, null, onBack = ::back)
                else -> StaffHeader(
                    title = STAFF_TABS.first { it.route == tab }.let { if (it.route == "home") "Balaji Staff" else it.label },
                    subtitle = if (role == "manager") "Manager" else "Store staff",
                    refreshing = state.isRefreshing,
                    onRefresh = viewModel::refresh
                )
            }
        }
    ) { padding ->
        Box(Modifier.fillMaxSize().padding(padding)) {
            when {
                order != null -> OrderPage(
                    order = order,
                    state = state,
                    proofs = proofState.proofs,
                    uploadingStage = proofState.uploadingStage,
                    openingStage = proofState.openingStage,
                    actions = OrderPageActions(
                        step = { step(order, it) },
                        stop = { step(order, it) },
                        changeItem = { changingItem = it },
                        setPacked = viewModel::setPacked,
                        retryItems = viewModel::reloadOrderItems,
                        assignRider = {
                            viewModel.loadRiders()
                            showRiderPicker = true
                        },
                        addProof = {
                            proofStage = it
                            proofMenuStage = it
                        },
                        viewProof = { stage ->
                            proofViewModel.openProof(order.id, stage) { url -> openProofPreview(context, url) }
                        }
                    )
                )
                page == StaffPage.Requests -> StaffRequestsTab()
                page == StaffPage.Announce -> AnnouncementsPage()
                state.isInitialLoading && tab in setOf("home", "orders") ->
                    CircularProgressIndicator(Modifier.align(Alignment.Center))
                state.error != null && state.orders.isEmpty() && tab in setOf("home", "orders") ->
                    ManagerErrorState(message = state.error!!, onRetry = viewModel::refresh)
                tab == "home" -> StaffHome(
                    state = state,
                    onStoreOpen = viewModel::setStoreOpen,
                    onShowOrders = {
                        group = it
                        tab = "orders"
                    },
                    onShowLowStock = {
                        lowOnly = true
                        viewModel.setProductSearch("")
                        tab = "products"
                    },
                    onOpenOrder = viewModel::openOrder,
                    onAnnounce = { page = StaffPage.Announce },
                    onStep = ::step
                )
                tab == "orders" -> OrdersTab(
                    state = state,
                    group = group,
                    onGroup = { group = it },
                    onOpenOrder = viewModel::openOrder,
                    onStep = ::step
                )
                tab == "products" -> ProductsTab(
                    state = state,
                    lowOnly = lowOnly,
                    onLowOnly = { lowOnly = it },
                    onSearch = viewModel::setProductSearch,
                    onRetry = viewModel::loadProducts,
                    onStock = {
                        viewModel.consumeActionError()
                        adjustingProduct = it
                    },
                    onPrice = { editingPriceProduct = it }
                )
                else -> MoreTab(
                    isManager = role == "manager",
                    look = look,
                    onRequests = { page = StaffPage.Requests },
                    onAnnounce = { page = StaffPage.Announce },
                    onLabels = { labelsOpen = true },
                    onSignOut = onSignOut
                )
            }
            if (!inPage) {
                FloatingNavBar(
                    destinations = STAFF_TABS,
                    selectedIndex = STAFF_TABS.indexOfFirst { it.route == tab },
                    count = { if (it.route == "orders") state.count("pending_review") else 0 },
                    onSelect = { tab = it },
                    allLabels = true,
                    modifier = Modifier
                        .align(Alignment.BottomCenter)
                        .padding(bottom = NAV_PILL_BOTTOM_MARGIN_DP.dp)
                )
            }
        }
    }

    reasonAction?.let { action ->
        ReasonDialog(
            title = action.label,
            onDismiss = { reasonAction = null },
            onConfirm = { reason ->
                viewModel.transitionOrder(action.orderId, action.toStatus, reason)
                reasonAction = null
            }
        )
    }

    changingItem?.let { item ->
        ChangeItemDialog(
            item = item,
            step = state.quantityStep(item),
            // A coupon gift does not keep an order open on its own.
            isLastItem = !item.isFreeItem && state.itemsToPack.count { !it.isFreeItem } == 1,
            onDismiss = { changingItem = null },
            onSave = { change ->
                viewModel.changeItem(item, change)
                changingItem = null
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
            },
            onOutOfStock = { viewModel.setOutOfStock(product) { adjustingProduct = null } }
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
