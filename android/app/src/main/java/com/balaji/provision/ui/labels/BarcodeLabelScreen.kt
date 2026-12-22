package com.balaji.provision.ui.labels

import android.Manifest
import android.content.Intent
import android.content.pm.PackageManager
import android.provider.Settings
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.ArrowBack
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.History
import androidx.compose.material.icons.filled.Remove
import androidx.compose.material.icons.outlined.Print
import androidx.compose.material.icons.outlined.Refresh
import androidx.compose.material.icons.outlined.Search
import androidx.compose.material.icons.outlined.Settings
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.Checkbox
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Divider
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import com.balaji.provision.ui.components.OutlinedButton
import com.balaji.provision.ui.components.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import com.balaji.provision.ui.components.TextButton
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
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.core.content.ContextCompat
import androidx.hilt.navigation.compose.hiltViewModel
import com.balaji.provision.BuildConfig
import com.balaji.provision.data.printer.BluetoothPermissions
import com.balaji.provision.data.printer.toAndroidBitmap
import com.balaji.provision.domain.label.BarcodeRules
import com.balaji.provision.domain.label.LabelContent
import com.balaji.provision.domain.model.LabelPrintJob
import com.balaji.provision.domain.model.Product
import com.balaji.provision.domain.model.PrinterConnectionState
import com.balaji.provision.domain.model.PrinterDevice
import com.balaji.provision.domain.model.PrinterProtocol
import com.balaji.provision.domain.model.PrinterSettings
import com.balaji.provision.domain.model.formatPaise
import com.balaji.provision.ui.theme.BrandGreenDeep
import com.balaji.provision.ui.theme.appColors
import java.util.Locale

@Composable
fun BarcodeLabelScreen(
    onBack: () -> Unit,
    viewModel: BarcodeLabelViewModel = hiltViewModel()
) {
    val state by viewModel.state.collectAsState()
    val snackbarHostState = remember { SnackbarHostState() }
    val context = LocalContext.current

    LaunchedEffect(state.message) {
        state.message?.let {
            snackbarHostState.showSnackbar(it)
            viewModel.consumeMessage()
        }
    }

    val requiredPermissions = remember { BluetoothPermissions.required() }
    var pendingAction by remember { mutableStateOf<(() -> Unit)?>(null) }
    var showPrinterDialog by rememberSaveable { mutableStateOf(false) }
    var showHistory by rememberSaveable { mutableStateOf(false) }
    val permissionLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.RequestMultiplePermissions()
    ) { grants ->
        val granted = requiredPermissions.all { grants[it] == true }
        if (granted) pendingAction?.invoke() else viewModel.onBluetoothPermissionDenied()
        pendingAction = null
    }

    fun withBluetoothPermission(action: () -> Unit) {
        val granted = requiredPermissions.isEmpty() || requiredPermissions.all {
            ContextCompat.checkSelfPermission(context, it) == PackageManager.PERMISSION_GRANTED
        }
        if (granted) {
            action()
        } else {
            pendingAction = action
            permissionLauncher.launch(requiredPermissions)
        }
    }

    Scaffold(
        snackbarHost = { SnackbarHost(snackbarHostState) }
    ) { padding ->
        Box(
            modifier = Modifier
                .fillMaxSize()
                .padding(padding)
        ) {
            when (state.mode) {
                LabelMode.Selection -> SelectionContent(
                    state = state,
                    onBack = onBack,
                    onQueryChange = viewModel::setQuery,
                    onCategoryChange = viewModel::setCategory,
                    onToggle = viewModel::toggleProduct,
                    onIncrement = viewModel::incrementCopies,
                    onDecrement = viewModel::decrementCopies,
                    onOpenPrint = viewModel::openPrint,
                    onOpenHistory = {
                        showHistory = true
                        viewModel.openHistory()
                    },
                    onRetryLoad = viewModel::loadCatalogue
                )
                LabelMode.Print -> PrintContent(
                    state = state,
                    onBack = viewModel::backToSelection,
                    onPreviewIndex = viewModel::selectPreview,
                    onNext = viewModel::nextPreview,
                    onPrevious = viewModel::previousPreview,
                    onOpenPrinter = { showPrinterDialog = true },
                    onOpenHistory = {
                        showHistory = true
                        viewModel.openHistory()
                    },
                    onToggleStore = {
                        viewModel.updateSettings { settings ->
                            settings.copy(showStoreName = !settings.showStoreName)
                        }
                    },
                    onTogglePrice = {
                        viewModel.updateSettings { settings ->
                            settings.copy(showPrice = !settings.showPrice)
                        }
                    },
                    onToggleMrp = {
                        viewModel.updateSettings { settings ->
                            settings.copy(showMrp = !settings.showMrp)
                        }
                    },
                    onProtocol = { protocol ->
                        viewModel.updateSettings { it.copy(protocol = protocol) }
                    },
                    onDensity = { density ->
                        viewModel.updateSettings {
                            it.copy(density = PrinterSettings.clampDensity(density))
                        }
                    },
                    onOffset = { dx, dy ->
                        viewModel.updateSettings {
                            it.copy(
                                offsetXMm = PrinterSettings.clampOffsetMm(dx),
                                offsetYMm = PrinterSettings.clampOffsetMm(dy)
                            )
                        }
                    },
                    onLabelSize = { width, height ->
                        viewModel.updateSettings {
                            it.copy(
                                labelWidthMm = PrinterSettings.clampWidthMm(width),
                                labelHeightMm = PrinterSettings.clampHeightMm(height)
                            )
                        }
                    },
                    onGap = { gap ->
                        viewModel.updateSettings { it.copy(gapMm = PrinterSettings.clampGapMm(gap)) }
                    },
                    onTestPrint = {
                        withBluetoothPermission { viewModel.testPrint() }
                    },
                    onPrint = {
                        withBluetoothPermission { viewModel.startPrint() }
                    },
                    onRetry = viewModel::retryFailedBatch,
                    onConnect = {
                        showPrinterDialog = true
                        viewModel.refreshDevices()
                    },
                    onRender = viewModel::renderLabel
                )
            }
        }
    }

    if (showPrinterDialog) {
        PrinterDialog(
            state = state,
            onDismiss = {
                viewModel.stopScan()
                showPrinterDialog = false
            },
            onScan = {
                withBluetoothPermission {
                    viewModel.refreshDevices()
                    viewModel.startScan()
                }
            },
            onStopScan = viewModel::stopScan,
            onConnect = { device ->
                withBluetoothPermission {
                    viewModel.connect(device)
                    showPrinterDialog = false
                }
            },
            onDisconnect = {
                viewModel.disconnect()
                showPrinterDialog = false
            },
            onPairNew = {
                context.startActivity(Intent(Settings.ACTION_BLUETOOTH_SETTINGS))
            },
            onDemo = {
                viewModel.connectDemo()
                showPrinterDialog = false
            },
            onDemoFail = {
                viewModel.failNextDemoWrite()
                showPrinterDialog = false
            }
        )
    }

    if (showHistory) {
        HistoryDialog(
            state = state,
            onDismiss = {
                showHistory = false
                viewModel.closeHistory()
            },
            onRetry = viewModel::refreshHistory,
            onReprint = { job ->
                viewModel.reprintJob(job)
                showHistory = false
            }
        )
    }
}

// ---------------------------------------------------------------------------------
// Selection
// ---------------------------------------------------------------------------------

@Composable
private fun SelectionContent(
    state: BarcodeLabelUiState,
    onBack: () -> Unit,
    onQueryChange: (String) -> Unit,
    onCategoryChange: (String?) -> Unit,
    onToggle: (String) -> Unit,
    onIncrement: (String) -> Unit,
    onDecrement: (String) -> Unit,
    onOpenPrint: () -> Unit,
    onOpenHistory: () -> Unit,
    onRetryLoad: () -> Unit
) {
    Column(Modifier.fillMaxSize()) {
        ModuleHeader(
            title = "Barcode labels",
            subtitle = "Inventory · ${state.products.size} products",
            onBack = onBack,
            onHistory = onOpenHistory
        )

        OutlinedTextField(
            value = state.query,
            onValueChange = onQueryChange,
            label = { Text("Search name, SKU or barcode") },
            leadingIcon = { Icon(Icons.Outlined.Search, contentDescription = null) },
            trailingIcon = {
                if (state.query.isNotEmpty()) {
                    IconButton(onClick = { onQueryChange("") }) {
                        Icon(Icons.Default.Close, contentDescription = "Clear search")
                    }
                }
            },
            singleLine = true,
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 16.dp, vertical = 8.dp)
        )

        if (state.categories.isNotEmpty()) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .horizontalScroll(rememberScrollState())
                    .padding(horizontal = 16.dp),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                FilterChip(
                    selected = state.categoryId == null,
                    onClick = { onCategoryChange(null) },
                    label = { Text("All") }
                )
                state.categories.filter { it.active }.forEach { category ->
                    FilterChip(
                        selected = state.categoryId == category.id,
                        onClick = { onCategoryChange(category.id) },
                        label = { Text(category.name, maxLines = 1) }
                    )
                }
            }
        }

        when {
            state.isLoading -> Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                CircularProgressIndicator()
            }
            state.loadError != null -> Column(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(24.dp),
                verticalArrangement = Arrangement.Center,
                horizontalAlignment = Alignment.CenterHorizontally
            ) {
                Text(
                    state.loadError!!,
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.error
                )
                Spacer(Modifier.height(12.dp))
                Button(onClick = onRetryLoad) { Text("Retry") }
            }
            state.filteredProducts.isEmpty() -> Box(
                Modifier.fillMaxSize(),
                contentAlignment = Alignment.Center
            ) {
                Text(
                    if (state.products.isEmpty()) "No products in the catalogue."
                    else "No products match this search.",
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
            else -> LazyColumn(
                modifier = Modifier.weight(1f),
                contentPadding = PaddingValues(16.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                items(state.filteredProducts, key = { it.id }) { product ->
                    ProductSelectCard(
                        product = product,
                        copies = state.selected[product.id],
                        onToggle = { onToggle(product.id) },
                        onIncrement = { onIncrement(product.id) },
                        onDecrement = { onDecrement(product.id) }
                    )
                }
            }
        }

        SelectionBottomBar(
            state = state,
            onOpenPrint = onOpenPrint
        )
    }
}

@Composable
private fun ProductSelectCard(
    product: Product,
    copies: Int?,
    onToggle: () -> Unit,
    onIncrement: () -> Unit,
    onDecrement: () -> Unit
) {
    val selected = copies != null
    Card(
        shape = RoundedCornerShape(14.dp),
        modifier = Modifier
            .fillMaxWidth()
            .clickable(onClick = onToggle)
            .semantics {
                contentDescription = if (selected) {
                    "${product.name}, selected, ${copies ?: 1} labels"
                } else {
                    "${product.name}, not selected"
                }
            }
    ) {
        Column(Modifier.padding(12.dp)) {
            Row(verticalAlignment = Alignment.Top) {
                Checkbox(
                    checked = selected,
                    onCheckedChange = { onToggle() },
                    modifier = Modifier.semantics { contentDescription = "Select ${product.name}" }
                )
                Column(Modifier.weight(1f)) {
                    Text(
                        product.name,
                        fontWeight = FontWeight.SemiBold,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis
                    )
                    val variant = product.variantLabel ?: product.packSizeLabel
                    Text(
                        listOfNotNull(variant, product.sku).joinToString(" · "),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    Row(
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(
                            formatPaise(product.pricePaise),
                            fontWeight = FontWeight.Bold,
                            color = MaterialTheme.appColors.accentText
                        )
                        if (product.mrpPaise != null && product.mrpPaise > product.pricePaise) {
                            Text(
                                "MRP ${formatPaise(product.mrpPaise)}",
                                style = MaterialTheme.typography.bodySmall.copy(
                                    textDecoration = TextDecoration.LineThrough
                                ),
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                    }
                    BarcodeStatus(product.barcode)
                }
            }
            if (selected) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(top = 8.dp),
                    horizontalArrangement = Arrangement.End,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        "Labels",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    Spacer(Modifier.width(8.dp))
                    QuantityStepper(
                        quantity = copies ?: 1,
                        onDecrement = onDecrement,
                        onIncrement = onIncrement
                    )
                }
            }
        }
    }
}

@Composable
private fun BarcodeStatus(barcode: String?) {
    if (BarcodeRules.isPrintable(barcode)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text(
                "Barcode",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
            Spacer(Modifier.width(6.dp))
            Text(
                BarcodeRules.formatForDisplay(barcode!!),
                style = MaterialTheme.typography.bodySmall,
                fontWeight = FontWeight.Medium
            )
        }
    } else {
        Surface(
            shape = RoundedCornerShape(50),
            color = MaterialTheme.appColors.warningContainer,
            modifier = Modifier.padding(top = 4.dp)
        ) {
            Text(
                "No barcode yet · assigned before printing",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.appColors.onWarningContainer,
                modifier = Modifier.padding(horizontal = 8.dp, vertical = 2.dp)
            )
        }
    }
}

@Composable
private fun SelectionBottomBar(state: BarcodeLabelUiState, onOpenPrint: () -> Unit) {
    Surface(shadowElevation = 8.dp) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 16.dp, vertical = 10.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Column(Modifier.weight(1f)) {
                Text(
                    if (state.selectedCount == 0) "No products selected"
                    else "${state.selectedCount} product${if (state.selectedCount == 1) "" else "s"}",
                    fontWeight = FontWeight.SemiBold
                )
                Text(
                    if (state.selectedCount == 0) "Tap products to add labels"
                    else "${state.totalLabels} label${if (state.totalLabels == 1) "" else "s"}",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
            Button(
                onClick = onOpenPrint,
                enabled = state.selectedCount > 0,
                modifier = Modifier.heightIn(min = 48.dp)
            ) {
                Icon(Icons.Outlined.Print, contentDescription = null)
                Spacer(Modifier.width(8.dp))
                Text("Preview & print")
            }
        }
    }
}

// ---------------------------------------------------------------------------------
// Print screen
// ---------------------------------------------------------------------------------

@Composable
private fun PrintContent(
    state: BarcodeLabelUiState,
    onBack: () -> Unit,
    onPreviewIndex: (Int) -> Unit,
    onNext: () -> Unit,
    onPrevious: () -> Unit,
    onOpenPrinter: () -> Unit,
    onOpenHistory: () -> Unit,
    onToggleStore: () -> Unit,
    onTogglePrice: () -> Unit,
    onToggleMrp: () -> Unit,
    onProtocol: (PrinterProtocol) -> Unit,
    onDensity: (Int) -> Unit,
    onOffset: (Float, Float) -> Unit,
    onLabelSize: (Float, Float) -> Unit,
    onGap: (Float) -> Unit,
    onTestPrint: () -> Unit,
    onPrint: () -> Unit,
    onRetry: () -> Unit,
    onConnect: () -> Unit,
    onRender: (LabelContent, PrinterSettings) -> com.balaji.provision.domain.label.MonoBitmap
) {
    val products = state.selectedProducts
    val product = products.getOrNull(state.previewIndex)
    val content = remember(product?.id, product?.barcode) {
        product?.let { item ->
            item.barcode?.takeIf { BarcodeRules.isPrintable(it) }?.let { barcode ->
                LabelContent(
                    productName = item.name,
                    variantLabel = item.variantLabel ?: item.packSizeLabel,
                    barcode = barcode,
                    priceText = com.balaji.provision.domain.model.formatPrice(
                        item.pricePaise,
                        item.priceBasisQty,
                        item.quantityType
                    ),
                    mrpText = item.mrpPaise
                        ?.takeIf { it > item.pricePaise }
                        ?.let { "MRP ${formatPaise(it)}" }
                )
            }
        }
    }
    val previewBitmap = remember(content, state.settings) {
        content?.let { onRender(it, state.settings) }
    }

    Column(Modifier.fillMaxSize()) {
        ModuleHeader(
            title = "Print labels",
            subtitle = "${products.size} products · ${state.totalLabels} labels",
            onBack = onBack,
            onHistory = onOpenHistory
        )
        Column(
            modifier = Modifier
                .weight(1f)
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            PreviewCard(
                state = state,
                preview = previewBitmap,
                product = product,
                onPrevious = onPrevious,
                onNext = onNext,
                onToggleStore = onToggleStore,
                onTogglePrice = onTogglePrice,
                onToggleMrp = onToggleMrp
            )
            PrinterCard(state = state, onConnect = onConnect)
            LabelSettingsCard(
                state = state,
                onProtocol = onProtocol,
                onDensity = onDensity,
                onOffset = onOffset,
                onLabelSize = onLabelSize,
                onGap = onGap,
                onTestPrint = onTestPrint
            )
            BatchCard(state = state, onRetry = onRetry)
            Spacer(Modifier.height(4.dp))
        }
        Surface(shadowElevation = 8.dp) {
            Column(
                Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 16.dp, vertical = 10.dp)
            ) {
                Text(
                    "Printing labels never changes stock or creates a sale.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                Spacer(Modifier.height(6.dp))
                Button(
                    onClick = onPrint,
                    enabled = state.canPrint && state.connection is PrinterConnectionState.Connected,
                    modifier = Modifier
                        .fillMaxWidth()
                        .heightIn(min = 52.dp)
                ) {
                    Icon(Icons.Outlined.Print, contentDescription = null)
                    Spacer(Modifier.width(10.dp))
                    Text(
                        when {
                            state.isPreparingBarcodes -> "Preparing barcodes…"
                            state.batch.status == LabelBatchStatus.Completed ->
                                "Print ${state.totalLabels} labels again"
                            else -> "Print ${state.totalLabels} labels"
                        }
                    )
                }
                if (state.connection !is PrinterConnectionState.Connected) {
                    Text(
                        "Connect a printer to start.",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.padding(top = 4.dp)
                    )
                }
            }
        }
    }
}

@Composable
private fun PreviewCard(
    state: BarcodeLabelUiState,
    preview: com.balaji.provision.domain.label.MonoBitmap?,
    product: Product?,
    onPrevious: () -> Unit,
    onNext: () -> Unit,
    onToggleStore: () -> Unit,
    onTogglePrice: () -> Unit,
    onToggleMrp: () -> Unit
) {
    Card(shape = RoundedCornerShape(16.dp), modifier = Modifier.fillMaxWidth()) {
        Column(Modifier.padding(14.dp)) {
            Text("Label preview", fontWeight = FontWeight.SemiBold)
            Text(
                "50 × 25 mm · Code 128 · 203 dpi",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
            Spacer(Modifier.height(10.dp))
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .background(Color.White, RoundedCornerShape(8.dp))
                    .border(1.dp, MaterialTheme.colorScheme.outlineVariant, RoundedCornerShape(8.dp))
                    .padding(8.dp),
                contentAlignment = Alignment.Center
            ) {
                if (preview != null) {
                    val bitmap = remember(preview) { preview.toAndroidBitmap().asImageBitmap() }
                    Image(
                        bitmap = bitmap,
                        contentDescription = "Label preview for ${product?.name ?: "product"}",
                        contentScale = ContentScale.Fit,
                        modifier = Modifier
                            .fillMaxWidth()
                            .aspectRatio(384f / 200f)
                    )
                } else if (state.isPreparingBarcodes) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        CircularProgressIndicator(Modifier.size(18.dp), strokeWidth = 2.dp)
                        Spacer(Modifier.width(8.dp))
                        Text("Assigning barcode…", style = MaterialTheme.typography.bodySmall)
                    }
                } else {
                    Text(
                        "Select a product with a printable barcode.",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }
            state.prepareError?.let {
                Text(
                    it,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.error,
                    modifier = Modifier.padding(top = 6.dp)
                )
            }
            if (state.selectedProducts.size > 1) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.Center
                ) {
                    TextButton(onClick = onPrevious) { Text("Previous") }
                    Text(
                        "${state.previewIndex + 1} of ${state.selectedProducts.size}",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    TextButton(onClick = onNext) { Text("Next") }
                }
            }
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .horizontalScroll(rememberScrollState()),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                FilterChip(
                    selected = state.settings.showStoreName,
                    onClick = onToggleStore,
                    label = { Text("Store name") }
                )
                FilterChip(
                    selected = state.settings.showPrice,
                    onClick = onTogglePrice,
                    label = { Text("Price") }
                )
                FilterChip(
                    selected = state.settings.showMrp,
                    onClick = onToggleMrp,
                    label = { Text("MRP") }
                )
            }
            var scanCheckOpen by rememberSaveable(product?.id) { mutableStateOf(false) }
            product?.barcode?.takeIf { BarcodeRules.isPrintable(it) }?.let { expected ->
                TextButton(
                    onClick = { scanCheckOpen = true },
                    modifier = Modifier.semantics { contentDescription = "Check a scanned label" }
                ) {
                    Text("Scan check")
                }
                if (scanCheckOpen) {
                    ScanCheckDialog(expected = expected, onDismiss = { scanCheckOpen = false })
                }
            }
        }
    }
}

/**
 * Manual verification with the shop's handheld scanner. Bluetooth scanners type like a
 * keyboard, so the field receives the digits; this never claims the barcode scanned when
 * it did not.
 */
@Composable
private fun ScanCheckDialog(expected: String, onDismiss: () -> Unit) {
    var scanned by rememberSaveable { mutableStateOf("") }
    val matched = BarcodeRules.isScanMatch(scanned, expected)
    val focusRequester = remember { FocusRequester() }
    LaunchedEffect(Unit) {
        runCatching { focusRequester.requestFocus() }
    }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Scan check") },
        text = {
            Column {
                Text(
                    "Scan the printed label with the handheld scanner. Compare what it " +
                        "typed with the value stored for this product.",
                    style = MaterialTheme.typography.bodySmall
                )
                Spacer(Modifier.height(8.dp))
                Text(
                    "Encoded: ${BarcodeRules.formatForDisplay(expected)}",
                    fontWeight = FontWeight.SemiBold
                )
                Spacer(Modifier.height(8.dp))
                OutlinedTextField(
                    value = scanned,
                    onValueChange = { scanned = it },
                    label = { Text("Scanned value") },
                    singleLine = true,
                    isError = scanned.isNotBlank() && !matched,
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Ascii),
                    modifier = Modifier
                        .fillMaxWidth()
                        .focusRequester(focusRequester)
                        .semantics { contentDescription = "Scanned barcode value" }
                )
                if (scanned.isNotBlank()) {
                    Spacer(Modifier.height(6.dp))
                    Text(
                        if (matched) {
                            "Matched. The label scans as the stored barcode."
                        } else {
                            "Mismatch. Check print quality or calibration before using these labels."
                        },
                        style = MaterialTheme.typography.bodySmall,
                        color = if (matched) MaterialTheme.appColors.success
                        else MaterialTheme.colorScheme.error
                    )
                }
            }
        },
        confirmButton = { TextButton(onClick = onDismiss) { Text("Done") } }
    )
}

@Composable
private fun PrinterCard(state: BarcodeLabelUiState, onConnect: () -> Unit) {
    val connection = state.connection
    val statusColor = when (connection) {
        is PrinterConnectionState.Connected -> BrandGreenDeep
        is PrinterConnectionState.Failed -> MaterialTheme.colorScheme.error
        PrinterConnectionState.Connecting -> MaterialTheme.appColors.warning
        PrinterConnectionState.Disconnected -> MaterialTheme.colorScheme.onSurfaceVariant
    }
    val statusText = when (connection) {
        is PrinterConnectionState.Connected -> connection.deviceName
        is PrinterConnectionState.Failed -> "Connection failed"
        PrinterConnectionState.Connecting -> "Connecting…"
        PrinterConnectionState.Disconnected ->
            state.settings.printerName?.let { "Saved: $it" } ?: "No printer connected"
    }
    Card(shape = RoundedCornerShape(16.dp), modifier = Modifier.fillMaxWidth()) {
        Row(
            modifier = Modifier.padding(14.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Box(
                Modifier
                    .size(10.dp)
                    .background(statusColor, RoundedCornerShape(50))
            )
            Spacer(Modifier.width(10.dp))
            Column(Modifier.weight(1f)) {
                Text("Bluetooth printer", fontWeight = FontWeight.SemiBold)
                Text(
                    statusText,
                    style = MaterialTheme.typography.bodySmall,
                    color = statusColor
                )
                (connection as? PrinterConnectionState.Failed)?.message?.let {
                    Text(
                        it,
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.error
                    )
                }
                if (state.permissionDenied) {
                    Text(
                        "Bluetooth permission denied. Allow Nearby devices to print.",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.error
                    )
                }
            }
            OutlinedButton(onClick = onConnect, modifier = Modifier.heightIn(min = 48.dp)) {
                Text(if (connection is PrinterConnectionState.Connected) "Change" else "Connect")
            }
        }
    }
}

@Composable
private fun LabelSettingsCard(
    state: BarcodeLabelUiState,
    onProtocol: (PrinterProtocol) -> Unit,
    onDensity: (Int) -> Unit,
    onOffset: (Float, Float) -> Unit,
    onLabelSize: (Float, Float) -> Unit,
    onGap: (Float) -> Unit,
    onTestPrint: () -> Unit
) {
    var expanded by rememberSaveable { mutableStateOf(false) }
    val settings = state.settings
    Card(shape = RoundedCornerShape(16.dp), modifier = Modifier.fillMaxWidth()) {
        Column(Modifier.padding(14.dp)) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .clickable { expanded = !expanded },
                verticalAlignment = Alignment.CenterVertically
            ) {
                Icon(Icons.Outlined.Settings, contentDescription = null)
                Spacer(Modifier.width(8.dp))
                Column(Modifier.weight(1f)) {
                    Text("Printer & label settings", fontWeight = FontWeight.SemiBold)
                    Text(
                        "${settings.protocol.label} · ${trimMm(settings.labelWidthMm)} × ${trimMm(settings.labelHeightMm)} mm",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
                TextButton(onClick = onTestPrint) { Text("Test label") }
            }
            if (expanded) {
                Spacer(Modifier.height(8.dp))
                Text("Protocol", style = MaterialTheme.typography.labelLarge)
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    PrinterProtocol.entries.forEach { protocol ->
                        FilterChip(
                            selected = settings.protocol == protocol,
                            onClick = { onProtocol(protocol) },
                            label = { Text(protocol.label) }
                        )
                    }
                }
                Text(
                    "Atpos E58 profiles are unverified until a test label is printed on the unit.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                Spacer(Modifier.height(8.dp))
                if (settings.protocol == PrinterProtocol.TSPL) {
                    StepperRow(
                        label = "Print density",
                        value = "${settings.density}",
                        onMinus = { onDensity(settings.density - 1) },
                        onPlus = { onDensity(settings.density + 1) }
                    )
                }
                StepperRow(
                    label = "Horizontal offset",
                    value = "${signed(settings.offsetXMm)} mm",
                    onMinus = { onOffset(settings.offsetXMm - 0.5f, settings.offsetYMm) },
                    onPlus = { onOffset(settings.offsetXMm + 0.5f, settings.offsetYMm) }
                )
                StepperRow(
                    label = "Vertical offset",
                    value = "${signed(settings.offsetYMm)} mm",
                    onMinus = { onOffset(settings.offsetXMm, settings.offsetYMm - 0.5f) },
                    onPlus = { onOffset(settings.offsetXMm, settings.offsetYMm + 0.5f) }
                )
                StepperRow(
                    label = "Label width",
                    value = "${trimMm(settings.labelWidthMm)} mm",
                    onMinus = { onLabelSize(settings.labelWidthMm - 1f, settings.labelHeightMm) },
                    onPlus = { onLabelSize(settings.labelWidthMm + 1f, settings.labelHeightMm) }
                )
                StepperRow(
                    label = "Label height",
                    value = "${trimMm(settings.labelHeightMm)} mm",
                    onMinus = { onLabelSize(settings.labelWidthMm, settings.labelHeightMm - 1f) },
                    onPlus = { onLabelSize(settings.labelWidthMm, settings.labelHeightMm + 1f) }
                )
                StepperRow(
                    label = "Gap between labels",
                    value = "${trimMm(settings.gapMm)} mm",
                    onMinus = { onGap(settings.gapMm - 0.5f) },
                    onPlus = { onGap(settings.gapMm + 0.5f) }
                )
                Text(
                    "Calibration: with TSPL, run the printer's GAPDETECT (feed button) after loading a roll. " +
                        "Offsets shift the artwork so a skewed printer still centres the barcode.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
        }
    }
}

@Composable
private fun BatchCard(state: BarcodeLabelUiState, onRetry: () -> Unit) {
    val batch = state.batch
    if (batch.status == LabelBatchStatus.Idle) return
    Card(shape = RoundedCornerShape(16.dp), modifier = Modifier.fillMaxWidth()) {
        Column(Modifier.padding(14.dp)) {
            Text(
                when (batch.status) {
                    LabelBatchStatus.Preparing -> "Preparing print job…"
                    LabelBatchStatus.Printing -> "Printing ${batch.printedLabels} of ${batch.totalLabels}"
                    LabelBatchStatus.Completed -> "Print completed"
                    LabelBatchStatus.Failed -> "Print stopped"
                    LabelBatchStatus.Idle -> ""
                },
                fontWeight = FontWeight.SemiBold
            )
            if (batch.status == LabelBatchStatus.Printing || batch.status == LabelBatchStatus.Preparing) {
                Spacer(Modifier.height(8.dp))
                LinearProgressIndicator(
                    progress = if (batch.totalLabels == 0) 0f
                    else batch.printedLabels.toFloat() / batch.totalLabels,
                    modifier = Modifier.fillMaxWidth()
                )
            }
            batch.error?.let {
                Text(
                    it,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.error,
                    modifier = Modifier.padding(top = 6.dp)
                )
            }
            if (batch.status == LabelBatchStatus.Failed) {
                Text(
                    "${batch.printedLabels} of ${batch.totalLabels} labels printed before the failure.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                Spacer(Modifier.height(6.dp))
                Button(onClick = onRetry) {
                    Icon(Icons.Outlined.Refresh, contentDescription = null)
                    Spacer(Modifier.width(8.dp))
                    Text("Retry remaining (${batch.totalLabels - batch.printedLabels})")
                }
            }
            if (batch.status == LabelBatchStatus.Completed) {
                Text(
                    "${batch.printedLabels} labels sent to the printer.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
        }
    }
}

// ---------------------------------------------------------------------------------
// Printer picker
// ---------------------------------------------------------------------------------

@Composable
private fun PrinterDialog(
    state: BarcodeLabelUiState,
    onDismiss: () -> Unit,
    onScan: () -> Unit,
    onStopScan: () -> Unit,
    onConnect: (PrinterDevice) -> Unit,
    onDisconnect: () -> Unit,
    onPairNew: () -> Unit,
    onDemo: () -> Unit,
    onDemoFail: () -> Unit
) {
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Choose a printer") },
        text = {
            Column {
                Text(
                    "Pair the label printer in Android settings first, then pick it here. " +
                        "Only classic Bluetooth (SPP) printers are supported.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                if (state.permissionDenied) {
                    Text(
                        "Bluetooth permission is required to list printers.",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.error,
                        modifier = Modifier.padding(top = 6.dp)
                    )
                }
                Spacer(Modifier.height(8.dp))
                if (state.devices.isEmpty()) {
                    Text(
                        "No printers found yet.",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                } else {
                    Column(
                        modifier = Modifier
                            .heightIn(max = 260.dp)
                            .verticalScroll(rememberScrollState())
                    ) {
                        state.devices.forEach { device ->
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .clickable { onConnect(device) }
                                    .padding(vertical = 8.dp),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Column(Modifier.weight(1f)) {
                                    Text(device.name, fontWeight = FontWeight.SemiBold)
                                    Text(
                                        device.address,
                                        style = MaterialTheme.typography.bodySmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant
                                    )
                                }
                                Text(
                                    if (device.bonded) "Paired" else "Tap to pair",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = if (device.bonded) BrandGreenDeep
                                    else MaterialTheme.appColors.accentText
                                )
                            }
                            Divider()
                        }
                    }
                }
                Spacer(Modifier.height(8.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedButton(onClick = if (state.isScanning) onStopScan else onScan) {
                        Text(if (state.isScanning) "Stop scan" else "Scan")
                    }
                    OutlinedButton(onClick = onPairNew) { Text("Pair new") }
                }
                if (BuildConfig.DEBUG) {
                    TextButton(onClick = onDemo) { Text("Use demo printer (debug)") }
                    TextButton(onClick = onDemoFail) { Text("Make the next label fail (debug)") }
                }
                if (state.connection is PrinterConnectionState.Connected) {
                    TextButton(onClick = onDisconnect) { Text("Disconnect") }
                }
            }
        },
        confirmButton = { TextButton(onClick = onDismiss) { Text("Close") } }
    )
}

// ---------------------------------------------------------------------------------
// History
// ---------------------------------------------------------------------------------

@Composable
private fun HistoryDialog(
    state: BarcodeLabelUiState,
    onDismiss: () -> Unit,
    onRetry: () -> Unit,
    onReprint: (LabelPrintJob) -> Unit
) {
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Print history") },
        text = {
            Column {
                when {
                    state.historyLoading -> Row(verticalAlignment = Alignment.CenterVertically) {
                        CircularProgressIndicator(Modifier.size(18.dp), strokeWidth = 2.dp)
                        Spacer(Modifier.width(8.dp))
                        Text("Loading…")
                    }
                    state.historyError != null -> Column {
                        Text(
                            state.historyError!!,
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.error
                        )
                        TextButton(onClick = onRetry) { Text("Retry") }
                    }
                    state.history.isEmpty() -> Text(
                        "No print jobs yet.",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    else -> Column(
                        modifier = Modifier
                            .heightIn(max = 380.dp)
                            .verticalScroll(rememberScrollState())
                    ) {
                        state.history.forEach { job ->
                            HistoryRow(job = job, onReprint = { onReprint(job) })
                            Divider()
                        }
                    }
                }
            }
        },
        confirmButton = { TextButton(onClick = onDismiss) { Text("Close") } }
    )
}

@Composable
private fun HistoryRow(job: LabelPrintJob, onReprint: () -> Unit) {
    val (label, color) = when (job.status) {
        "completed" -> "Completed" to BrandGreenDeep
        "failed" -> "Failed" to MaterialTheme.colorScheme.error
        "started" -> "Interrupted" to MaterialTheme.appColors.warning
        else -> job.status.replaceFirstChar { it.uppercase() } to MaterialTheme.colorScheme.onSurfaceVariant
    }
    Column(Modifier.padding(vertical = 8.dp)) {
        Text(
            "$label · ${job.printedCount}/${job.labelCount} labels",
            fontWeight = FontWeight.SemiBold
        )
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text(
                job.printerName.orEmpty(),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.weight(1f)
            )
            Text(
                formatTimestamp(job.createdAt),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 1
            )
        }
        job.error?.let {
            Text(it, style = MaterialTheme.typography.bodySmall, color = color)
        }
        if (job.items.isNotEmpty() && job.status != "completed") {
            TextButton(onClick = onReprint) { Text("Reprint ${job.items.sumOf { it.copies }} labels") }
        }
    }
}

// ---------------------------------------------------------------------------------
// Small pieces
// ---------------------------------------------------------------------------------

@Composable
private fun ModuleHeader(
    title: String,
    subtitle: String,
    onBack: () -> Unit,
    onHistory: () -> Unit
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(start = 4.dp, end = 8.dp, top = 6.dp, bottom = 4.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        IconButton(onClick = onBack, modifier = Modifier.semantics { contentDescription = "Back" }) {
            Icon(Icons.Filled.ArrowBack, contentDescription = null)
        }
        Column(Modifier.weight(1f)) {
            Text(title, style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold)
            Text(
                subtitle,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }
        IconButton(
            onClick = onHistory,
            modifier = Modifier.semantics { contentDescription = "Print history" }
        ) {
            Icon(Icons.Default.History, contentDescription = null)
        }
    }
}

@Composable
private fun QuantityStepper(quantity: Int, onDecrement: () -> Unit, onIncrement: () -> Unit) {
    Row(
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(2.dp)
    ) {
        IconButton(
            onClick = onDecrement,
            enabled = quantity > 1,
            modifier = Modifier.size(40.dp)
        ) {
            Icon(Icons.Default.Remove, contentDescription = "Fewer labels")
        }
        Text(
            "$quantity",
            fontWeight = FontWeight.Bold,
            modifier = Modifier.width(28.dp),
            textAlign = androidx.compose.ui.text.style.TextAlign.Center
        )
        IconButton(
            onClick = onIncrement,
            enabled = quantity < BarcodeLabelViewModel.MAX_COPIES_PER_PRODUCT,
            modifier = Modifier.size(40.dp)
        ) {
            Icon(Icons.Default.Add, contentDescription = "More labels")
        }
    }
}

@Composable
private fun StepperRow(
    label: String,
    value: String,
    onMinus: () -> Unit,
    onPlus: () -> Unit
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(vertical = 2.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Text(label, modifier = Modifier.weight(1f), style = MaterialTheme.typography.bodyMedium)
        Text(value, style = MaterialTheme.typography.bodySmall)
        IconButton(onClick = onMinus) { Icon(Icons.Default.Remove, contentDescription = "Decrease $label") }
        IconButton(onClick = onPlus) { Icon(Icons.Default.Add, contentDescription = "Increase $label") }
    }
}

private fun trimMm(value: Float): String =
    if (value % 1f == 0f) value.toInt().toString()
    else String.format(Locale.US, "%.1f", value)

private fun signed(value: Float): String =
    if (value > 0f) "+${trimMm(value)}" else trimMm(value)

private fun formatTimestamp(raw: String): String {
    if (raw.length >= 16 && raw[10] == 'T') {
        return raw.substring(0, 10) + " " + raw.substring(11, 16)
    }
    return raw.take(16)
}
