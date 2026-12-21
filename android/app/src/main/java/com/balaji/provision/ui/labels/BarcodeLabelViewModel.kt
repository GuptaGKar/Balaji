package com.balaji.provision.ui.labels

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.balaji.provision.BuildConfig
import com.balaji.provision.data.network.LabelPrintItemRequest
import com.balaji.provision.data.printer.LabelRasterizer
import com.balaji.provision.data.printer.PrinterConnectionManager
import com.balaji.provision.data.printer.PrinterScanner
import com.balaji.provision.data.printer.PrinterSettingsRepository
import com.balaji.provision.data.repository.LabelResult
import com.balaji.provision.data.repository.LabelPrintRepository
import com.balaji.provision.domain.label.BarcodeRules
import com.balaji.provision.domain.label.LabelCommandEncoder
import com.balaji.provision.domain.label.LabelContent
import com.balaji.provision.domain.label.MonoBitmap
import com.balaji.provision.domain.model.Category
import com.balaji.provision.domain.model.LabelPrintJob
import com.balaji.provision.domain.model.Product
import com.balaji.provision.domain.model.PrinterConnectionState
import com.balaji.provision.domain.model.PrinterDevice
import com.balaji.provision.domain.model.PrinterSettings
import com.balaji.provision.domain.model.formatPaise
import com.balaji.provision.domain.model.formatPrice
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import javax.inject.Inject
import javax.inject.Named

enum class LabelMode { Selection, Print }

enum class LabelBatchStatus { Idle, Preparing, Printing, Completed, Failed }

data class LabelBatchState(
    val jobId: String? = null,
    val status: LabelBatchStatus = LabelBatchStatus.Idle,
    val totalLabels: Int = 0,
    val printedLabels: Int = 0,
    val error: String? = null
) {
    val isBusy: Boolean get() = status == LabelBatchStatus.Preparing || status == LabelBatchStatus.Printing
}

data class BarcodeLabelUiState(
    val isLoading: Boolean = true,
    val loadError: String? = null,
    val products: List<Product> = emptyList(),
    val categories: List<Category> = emptyList(),
    val query: String = "",
    val categoryId: String? = null,
    val selected: Map<String, Int> = emptyMap(),
    val settings: PrinterSettings = PrinterSettings(),
    val connection: PrinterConnectionState = PrinterConnectionState.Disconnected,
    val devices: List<PrinterDevice> = emptyList(),
    val isScanning: Boolean = false,
    val mode: LabelMode = LabelMode.Selection,
    val previewIndex: Int = 0,
    val isPreparingBarcodes: Boolean = false,
    val prepareError: String? = null,
    val batch: LabelBatchState = LabelBatchState(),
    val message: String? = null,
    val permissionDenied: Boolean = false,
    val history: List<LabelPrintJob> = emptyList(),
    val historyLoading: Boolean = false,
    val historyError: String? = null,
    val showHistory: Boolean = false
) {
    val filteredProducts: List<Product>
        get() {
            val needle = query.trim().lowercase()
            return products.filter { product ->
                val inCategory = categoryId == null ||
                    product.categoryId == categoryId ||
                    categoryId in product.categoryIds
                if (!inCategory) return@filter false
                if (needle.isEmpty()) return@filter true
                product.name.lowercase().contains(needle) ||
                    product.sku.lowercase().contains(needle) ||
                    product.barcode?.contains(needle) == true
            }
        }

    val selectedProducts: List<Product>
        get() = selected.keys.mapNotNull { id -> products.firstOrNull { it.id == id } }

    val selectedCount: Int get() = selected.size

    val totalLabels: Int get() = selected.values.sum()

    val canPrint: Boolean
        get() = selected.isNotEmpty() && !isPreparingBarcodes && !batch.isBusy
}

private data class QueueItem(
    val productId: String,
    val productName: String,
    val variantLabel: String?,
    val barcode: String,
    val priceText: String,
    val mrpText: String?,
    val copies: Int
)

/**
 * Barcode label workflow: select products, assign persistent barcodes, preview, then
 * print a batch. Printing never writes stock or sales; the only server writes are the
 * barcode assignment and the print-job metadata.
 */
@HiltViewModel
class BarcodeLabelViewModel @Inject constructor(
    private val repository: LabelPrintRepository,
    private val connectionManager: PrinterConnectionManager,
    private val settingsRepository: PrinterSettingsRepository,
    private val rasterizer: LabelRasterizer,
    private val scanner: PrinterScanner,
    private val encoder: LabelCommandEncoder,
    @Named("io") private val ioDispatcher: CoroutineDispatcher
) : ViewModel() {

    private val _state = MutableStateFlow(BarcodeLabelUiState())
    val state: StateFlow<BarcodeLabelUiState> = _state.asStateFlow()

    private var scanJob: Job? = null
    private var queue: List<QueueItem> = emptyList()
    private var pendingJobId: String? = null
    private var printJob: Job? = null

    init {
        viewModelScope.launch {
            settingsRepository.settings.collect { settings ->
                _state.update { it.copy(settings = settings) }
            }
        }
        viewModelScope.launch {
            connectionManager.state.collect { connection ->
                _state.update { it.copy(connection = connection) }
            }
        }
        loadCatalogue()
    }

    // ---- catalogue -----------------------------------------------------------------

    fun loadCatalogue() {
        _state.update { it.copy(isLoading = true, loadError = null) }
        viewModelScope.launch {
            when (val result = repository.loadCatalogue()) {
                is LabelResult.Success -> _state.update {
                    it.copy(products = result.value, isLoading = false, loadError = null)
                }
                is LabelResult.Failure -> _state.update {
                    it.copy(isLoading = false, loadError = result.message)
                }
            }
            when (val categories = repository.loadCategories()) {
                is LabelResult.Success -> _state.update { it.copy(categories = categories.value) }
                is LabelResult.Failure -> Unit // filtering is optional; the catalogue still works
            }
        }
    }

    fun setQuery(query: String) = _state.update { it.copy(query = query) }

    fun setCategory(categoryId: String?) = _state.update { it.copy(categoryId = categoryId) }

    // ---- selection -----------------------------------------------------------------

    fun toggleProduct(productId: String) {
        _state.update { current ->
            val selected = current.selected.toMutableMap()
            if (selected.containsKey(productId)) selected.remove(productId) else selected[productId] = 1
            current.copy(selected = selected)
        }
    }

    fun setCopies(productId: String, copies: Int) {
        if (copies <= 0) {
            toggleProductIfSelected(productId)
            return
        }
        val clamped = copies.coerceIn(1, MAX_COPIES_PER_PRODUCT)
        _state.update { current ->
            if (!current.selected.containsKey(productId)) current
            else current.copy(selected = current.selected + (productId to clamped))
        }
    }

    fun incrementCopies(productId: String) {
        val current = _state.value.selected[productId] ?: return
        setCopies(productId, current + 1)
    }

    fun decrementCopies(productId: String) {
        val current = _state.value.selected[productId] ?: return
        setCopies(productId, current - 1)
    }

    private fun toggleProductIfSelected(productId: String) {
        if (_state.value.selected.containsKey(productId)) toggleProduct(productId)
    }

    // ---- print screen --------------------------------------------------------------

    fun openPrint() {
        val selected = _state.value.selectedProducts
        if (selected.isEmpty()) {
            _state.update { it.copy(message = "Select at least one product.") }
            return
        }
        _state.update {
            it.copy(
                mode = LabelMode.Print,
                previewIndex = 0,
                batch = LabelBatchState(),
                prepareError = null,
                message = null
            )
        }
        ensureBarcodes(selected)
    }

    fun backToSelection() {
        if (_state.value.batch.isBusy) {
            _state.update { it.copy(message = "Wait for the current print run to finish.") }
            return
        }
        _state.update { it.copy(mode = LabelMode.Selection, prepareError = null) }
    }

    fun selectPreview(index: Int) {
        _state.update {
            val count = it.selectedProducts.size
            if (count == 0) it else it.copy(previewIndex = index.coerceIn(0, count - 1))
        }
    }

    fun nextPreview() {
        val count = _state.value.selectedProducts.size
        if (count > 1) selectPreview((_state.value.previewIndex + 1) % count)
    }

    fun previousPreview() {
        val count = _state.value.selectedProducts.size
        if (count > 1) selectPreview((_state.value.previewIndex - 1 + count) % count)
    }

    private fun ensureBarcodes(selected: List<Product>) {
        val missing = selected.filter { !BarcodeRules.isPrintable(it.barcode) }
        if (missing.isEmpty()) {
            _state.update { it.copy(isPreparingBarcodes = false, prepareError = null) }
            return
        }
        _state.update { it.copy(isPreparingBarcodes = true, prepareError = null) }
        viewModelScope.launch {
            when (val result = repository.ensureBarcodes(missing.map { it.id })) {
                is LabelResult.Success -> _state.update { current ->
                    val assigned = result.value
                    current.copy(
                        products = current.products.map { product ->
                            val barcode = assigned[product.id] ?: product.barcode
                            if (barcode == null) product else product.copy(barcode = barcode)
                        },
                        isPreparingBarcodes = false,
                        prepareError = null
                    )
                }
                is LabelResult.Failure -> _state.update {
                    it.copy(isPreparingBarcodes = false, prepareError = result.message)
                }
            }
        }
    }

    // ---- label content -------------------------------------------------------------

    fun previewContent(): LabelContent? {
        val current = _state.value
        val product = current.selectedProducts.getOrNull(current.previewIndex) ?: return null
        val barcode = product.barcode?.takeIf { BarcodeRules.isPrintable(it) } ?: return null
        return product.toLabelContent(barcode)
    }

    /** Preview bitmap for Compose. The same renderer feeds the printer path. */
    fun renderLabel(content: LabelContent, settings: PrinterSettings): MonoBitmap =
        rasterizer.render(content, settings.toLabelSpec())

    private fun Product.toLabelContent(barcode: String): LabelContent = LabelContent(
        productName = name,
        variantLabel = variantLabel ?: packSizeLabel,
        barcode = barcode,
        priceText = formatPrice(pricePaise, priceBasisQty, quantityType),
        mrpText = mrpPaise?.takeIf { it > pricePaise }?.let { "MRP ${formatPaise(it)}" }
    )

    // ---- printer -------------------------------------------------------------------

    fun updateSettings(transform: (PrinterSettings) -> PrinterSettings) {
        viewModelScope.launch { settingsRepository.update(transform) }
    }

    fun refreshDevices() {
        viewModelScope.launch {
            try {
                val devices = withContext(ioDispatcher) { scanner.bondedDevices() }
                _state.update { it.copy(devices = devices, permissionDenied = false) }
            } catch (e: Exception) {
                _state.update { it.copy(message = e.message ?: "Could not list paired printers.") }
            }
        }
    }

    fun startScan() {
        if (_state.value.isScanning) return
        scanJob?.cancel()
        scanJob = viewModelScope.launch {
            _state.update { it.copy(isScanning = true) }
            try {
                scanner.discover().collect { devices ->
                    _state.update { it.copy(devices = devices, permissionDenied = false) }
                }
            } catch (e: Exception) {
                _state.update { it.copy(message = e.message ?: "Could not scan for printers.") }
            } finally {
                _state.update { it.copy(isScanning = false) }
            }
        }
    }

    fun stopScan() {
        scanJob?.cancel()
        scanJob = null
        _state.update { it.copy(isScanning = false) }
    }

    fun pair(device: PrinterDevice) {
        viewModelScope.launch {
            try {
                withContext(ioDispatcher) { scanner.pair(device) }
                _state.update { it.copy(message = "Confirm pairing in the system dialog.") }
            } catch (e: Exception) {
                _state.update { it.copy(message = e.message ?: "Could not start pairing.") }
            }
        }
    }

    fun connect(device: PrinterDevice) {
        viewModelScope.launch {
            _state.update { it.copy(permissionDenied = false) }
            val result = withContext(ioDispatcher) { connectionManager.connect(device) }
            if (result.isSuccess) {
                settingsRepository.update {
                    it.copy(printerName = device.name, printerAddress = device.address)
                }
                _state.update { it.copy(message = "Connected to ${device.name}.") }
            } else {
                _state.update { it.copy(message = result.exceptionOrNull()?.message ?: "Could not connect.") }
            }
        }
    }

    fun connectDemo() {
        if (!BuildConfig.DEBUG) return
        viewModelScope.launch {
            val result = withContext(ioDispatcher) { connectionManager.connectDemo() }
            _state.update {
                it.copy(
                    message = if (result.isSuccess) {
                        "Demo printer connected. Nothing will be printed."
                    } else {
                        result.exceptionOrNull()?.message ?: "Could not open the demo printer."
                    }
                )
            }
        }
    }

    fun failNextDemoWrite() {
        if (!BuildConfig.DEBUG) return
        connectionManager.failNextDemoWrite("Simulated printer failure.")
        _state.update { it.copy(message = "The next demo label will fail.") }
    }

    fun disconnect() {
        viewModelScope.launch {
            withContext(ioDispatcher) { connectionManager.disconnect() }
            _state.update { it.copy(message = "Printer disconnected.") }
        }
    }

    fun onBluetoothPermissionDenied() {
        _state.update {
            it.copy(
                permissionDenied = true,
                message = "Bluetooth permission is required to connect a label printer."
            )
        }
    }

    // ---- printing ------------------------------------------------------------------

    fun testPrint() {
        val current = _state.value
        if (current.connection !is PrinterConnectionState.Connected) {
            _state.update { it.copy(message = "Connect a printer before sending a test label.") }
            return
        }
        viewModelScope.launch {
            val content = LabelContent(
                productName = "Test label",
                variantLabel = "50 × 25 mm",
                barcode = "200000000001",
                priceText = "₹22.00 / kg",
                mrpText = "MRP ₹25.00",
                storeName = STORE_NAME
            )
            val result = printContent(content, current.settings)
            _state.update {
                it.copy(
                    message = if (result.isSuccess) {
                        "Test label sent. Check alignment and scan the barcode."
                    } else {
                        result.exceptionOrNull()?.message ?: "The test label could not be printed."
                    }
                )
            }
        }
    }

    fun startPrint() {
        val current = _state.value
        if (current.batch.isBusy) return
        if (current.connection !is PrinterConnectionState.Connected) {
            _state.update { it.copy(message = "Connect a printer before printing.") }
            return
        }
        val selected = current.selectedProducts
        if (selected.isEmpty()) {
            _state.update { it.copy(message = "Select at least one product.") }
            return
        }
        val missing = selected.filter { !BarcodeRules.isPrintable(it.barcode) }
        if (missing.isNotEmpty()) {
            _state.update {
                it.copy(message = "Barcodes are still being assigned. Try again in a moment.")
            }
            return
        }
        if (_state.value.totalLabels > MAX_BATCH_LABELS) {
            _state.update {
                it.copy(message = "A single batch is limited to $MAX_BATCH_LABELS labels.")
            }
            return
        }

        val items = selected.map { product ->
            QueueItem(
                productId = product.id,
                productName = product.name,
                variantLabel = product.variantLabel ?: product.packSizeLabel,
                barcode = product.barcode!!,
                priceText = formatPrice(product.pricePaise, product.priceBasisQty, product.quantityType),
                mrpText = product.mrpPaise
                    ?.takeIf { it > product.pricePaise }
                    ?.let { "MRP ${formatPaise(it)}" },
                copies = current.selected[product.id] ?: 1
            )
        }

        printJob?.cancel()
        printJob = viewModelScope.launch {
            val settings = _state.value.settings
            _state.update {
                it.copy(
                    batch = LabelBatchState(
                        status = LabelBatchStatus.Preparing,
                        totalLabels = items.sumOf { item -> item.copies }
                    )
                )
            }
            val requests = items.map { LabelPrintItemRequest(product_id = it.productId, copies = it.copies) }
            when (val started = repository.startJob(
                items = requests,
                printerName = connectionManager.printerName ?: settings.printerName,
                printerAddress = connectionManager.printerAddress ?: settings.printerAddress,
                protocol = settings.protocol.wireName
            )) {
                is LabelResult.Failure -> {
                    _state.update {
                        it.copy(
                            batch = LabelBatchState(
                                status = LabelBatchStatus.Failed,
                                totalLabels = items.sumOf { item -> item.copies },
                                error = started.message
                            )
                        )
                    }
                }
                is LabelResult.Success -> {
                    queue = items
                    pendingJobId = started.value
                    runBatch(started.value, items, startIndex = 0, settings)
                }
            }
        }
    }

    fun retryFailedBatch() {
        val current = _state.value
        val jobId = current.batch.jobId ?: pendingJobId ?: return
        if (current.batch.status != LabelBatchStatus.Failed || queue.isEmpty()) return
        if (current.connection !is PrinterConnectionState.Connected) {
            viewModelScope.launch {
                if (!ensureConnected()) {
                    _state.update { it.copy(message = "Reconnect the printer, then retry.") }
                    return@launch
                }
                resumeBatch(jobId)
            }
            return
        }
        viewModelScope.launch { resumeBatch(jobId) }
    }

    private suspend fun resumeBatch(jobId: String) {
        val printed = _state.value.batch.printedLabels
        _state.update {
            it.copy(batch = it.batch.copy(status = LabelBatchStatus.Printing, error = null))
        }
        runBatch(jobId, queue, printed, _state.value.settings)
    }

    private suspend fun ensureConnected(): Boolean {
        if (connectionManager.state.value is PrinterConnectionState.Connected) return true
        val settings = _state.value.settings
        val address = settings.printerAddress ?: return false
        val device = PrinterDevice(settings.printerName ?: "Saved printer", address, bonded = true)
        return withContext(ioDispatcher) { connectionManager.connect(device) }.isSuccess
    }

    private suspend fun runBatch(
        jobId: String,
        items: List<QueueItem>,
        startIndex: Int,
        settings: PrinterSettings
    ) {
        val labels = items.flatMap { item -> List(item.copies) { item } }
        _state.update {
            it.copy(
                batch = it.batch.copy(
                    jobId = jobId,
                    totalLabels = labels.size,
                    printedLabels = startIndex,
                    status = LabelBatchStatus.Printing,
                    error = null
                )
            )
        }

        for (index in startIndex until labels.size) {
            val item = labels[index]
            val content = LabelContent(
                productName = item.productName,
                variantLabel = item.variantLabel,
                barcode = item.barcode,
                priceText = item.priceText,
                mrpText = item.mrpText,
                storeName = STORE_NAME
            )
            val result = printContent(content, settings)
            if (result.isFailure) {
                val printed = index
                val error = result.exceptionOrNull()?.message ?: "The printer did not accept the label."
                val saved = repository.finishJob(jobId, "failed", printed, error)
                _state.update {
                    it.copy(
                        batch = it.batch.copy(
                            status = LabelBatchStatus.Failed,
                            printedLabels = printed,
                            error = error
                        ),
                        message = when (saved) {
                            is LabelResult.Failure ->
                                "$error The print history could not be updated: ${saved.message}"
                            is LabelResult.Success ->
                                "Printing stopped at ${printed + 1} of ${labels.size}: $error"
                        }
                    )
                }
                return
            }
            _state.update {
                it.copy(batch = it.batch.copy(printedLabels = index + 1))
            }
        }

        val total = labels.size
        when (val saved = repository.finishJob(jobId, "completed", total, null)) {
            is LabelResult.Success -> _state.update {
                it.copy(
                    batch = it.batch.copy(status = LabelBatchStatus.Completed, printedLabels = total),
                    message = "Printed $total labels."
                )
            }
            is LabelResult.Failure -> _state.update {
                it.copy(
                    batch = it.batch.copy(status = LabelBatchStatus.Completed, printedLabels = total),
                    message = "All $total labels printed, but the job history could not be updated: ${saved.message}"
                )
            }
        }
    }

    private suspend fun printContent(content: LabelContent, settings: PrinterSettings): Result<Unit> {
        val bitmap = withContext(ioDispatcher) {
            rasterizer.render(content, settings.toLabelSpec())
        }
        val commands = withContext(ioDispatcher) {
            encoder.encode(bitmap, settings)
        }
        return withContext(ioDispatcher) { connectionManager.print(commands) }
    }

    // ---- history -------------------------------------------------------------------

    fun openHistory() {
        _state.update { it.copy(showHistory = true, historyLoading = true, historyError = null) }
        viewModelScope.launch {
            when (val result = repository.loadHistory()) {
                is LabelResult.Success -> _state.update {
                    it.copy(history = result.value, historyLoading = false, historyError = null)
                }
                is LabelResult.Failure -> _state.update {
                    it.copy(historyLoading = false, historyError = result.message)
                }
            }
        }
    }

    fun refreshHistory() = openHistory()

    fun closeHistory() = _state.update { it.copy(showHistory = false) }

    /**
     * History retry starts a new job with the stored quantities. It is deliberately
     * labelled "Reprint" in the UI: the app cannot know how many labels came out of an
     * interrupted job, so claiming to resume exactly would be dishonest.
     */
    fun reprintJob(job: LabelPrintJob) {
        val items = job.items.mapNotNull { item ->
            if (!BarcodeRules.isPrintable(item.barcode)) return@mapNotNull null
            QueueItem(
                productId = item.productId ?: return@mapNotNull null,
                productName = item.productName,
                variantLabel = item.variantLabel,
                barcode = item.barcode,
                priceText = formatPaise(item.unitPricePaise),
                mrpText = item.mrpPaise?.takeIf { it > item.unitPricePaise }
                    ?.let { "MRP ${formatPaise(it)}" },
                copies = item.copies
            )
        }
        if (items.isEmpty()) {
            _state.update { it.copy(message = "This job has no printable items.") }
            return
        }
        viewModelScope.launch {
            if (!ensureConnected()) {
                _state.update { it.copy(message = "Connect a printer before reprinting.") }
                return@launch
            }
            val settings = _state.value.settings
            _state.update {
                it.copy(
                    showHistory = false,
                    mode = LabelMode.Print,
                    batch = LabelBatchState(
                        status = LabelBatchStatus.Preparing,
                        totalLabels = items.sumOf { item -> item.copies }
                    )
                )
            }
            when (val started = repository.startJob(
                items = items.map { LabelPrintItemRequest(product_id = it.productId, copies = it.copies) },
                printerName = connectionManager.printerName ?: settings.printerName,
                printerAddress = connectionManager.printerAddress ?: settings.printerAddress,
                protocol = settings.protocol.wireName
            )) {
                is LabelResult.Failure -> _state.update {
                    it.copy(
                        batch = it.batch.copy(status = LabelBatchStatus.Failed, error = started.message)
                    )
                }
                is LabelResult.Success -> {
                    queue = items
                    pendingJobId = started.value
                    runBatch(started.value, items, startIndex = 0, settings)
                }
            }
        }
    }

    fun consumeMessage() = _state.update { it.copy(message = null) }

    fun clearPrepareError() = _state.update { it.copy(prepareError = null) }

    override fun onCleared() {
        scanJob?.cancel()
        super.onCleared()
    }

    companion object {
        const val STORE_NAME = "Balaji Provision Store"
        const val MAX_COPIES_PER_PRODUCT = 99
        const val MAX_BATCH_LABELS = 500
    }
}
