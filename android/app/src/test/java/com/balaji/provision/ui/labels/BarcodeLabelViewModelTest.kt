package com.balaji.provision.ui.labels

import com.balaji.provision.data.network.LabelPrintItemRequest
import com.balaji.provision.data.printer.LabelPrinter
import com.balaji.provision.data.printer.LabelRasterizer
import com.balaji.provision.data.printer.PrinterConnectionManager
import com.balaji.provision.data.printer.PrinterException
import com.balaji.provision.data.printer.PrinterScanner
import com.balaji.provision.data.printer.PrinterSettingsRepository
import com.balaji.provision.data.repository.LabelPrintRepository
import com.balaji.provision.data.repository.LabelResult
import com.balaji.provision.domain.label.LabelCommandEncoder
import com.balaji.provision.domain.label.LabelContent
import com.balaji.provision.domain.label.LabelSpec
import com.balaji.provision.domain.label.MonoBitmap
import com.balaji.provision.domain.model.Category
import com.balaji.provision.domain.model.LabelPrintJob
import com.balaji.provision.domain.model.LabelPrintJobItem
import com.balaji.provision.domain.model.Product
import com.balaji.provision.domain.model.PrinterDevice
import com.balaji.provision.domain.model.PrinterSettings
import com.balaji.provision.domain.model.QuantityType
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.setMain
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test

/**
 * End-to-end workflow tests with fakes for every boundary: catalogue/RPC repository,
 * Bluetooth transport, rasterizer and settings. The batch arithmetic, retry position and
 * "never mark a failed print successful" rules are the important assertions.
 */
@OptIn(ExperimentalCoroutinesApi::class)
class BarcodeLabelViewModelTest {

    private val dispatcher = StandardTestDispatcher()
    private lateinit var repository: FakeLabelRepository
    private lateinit var printer: FakePrinter
    private lateinit var manager: PrinterConnectionManager

    @Before
    fun setup() {
        Dispatchers.setMain(dispatcher)
    }

    @After
    fun tearDown() {
        Dispatchers.resetMain()
    }

    private fun model(
        products: List<Product>,
        settings: PrinterSettings = PrinterSettings(
            printerName = "Atpos E58",
            printerAddress = "AA:BB:CC:DD:EE:FF"
        )
    ): BarcodeLabelViewModel {
        repository = FakeLabelRepository(products)
        printer = FakePrinter()
        manager = PrinterConnectionManager(printer)
        return BarcodeLabelViewModel(
            repository = repository,
            connectionManager = manager,
            settingsRepository = FakeSettingsStore(settings),
            rasterizer = FakeRasterizer(),
            scanner = FakeScanner(),
            encoder = LabelCommandEncoder(),
            ioDispatcher = dispatcher
        )
    }

    private fun product(
        id: String,
        name: String = "Amul Milk",
        sku: String = "SKU-$id",
        barcode: String? = "200000000001",
        categoryId: String = "c1",
        pricePaise: Long = 2800,
        mrpPaise: Long? = 3000
    ) = Product(
        id = id,
        sku = sku,
        name = name,
        description = null,
        categoryId = categoryId,
        categoryIds = setOf(categoryId),
        imagePath = null,
        quantityType = QuantityType.PACKED,
        pricePaise = pricePaise,
        mrpPaise = mrpPaise,
        priceBasisQty = 1,
        unitLabel = "pack",
        packSizeLabel = "500 ml",
        stepQty = 1,
        minQty = 1,
        maxQty = null,
        stockQty = 10,
        lowStockThreshold = 2,
        active = true,
        available = true,
        variantLabel = "500 ml",
        barcode = barcode
    )

    // ---- selection -------------------------------------------------------------------

    @Test
    fun `selecting products and quantities produces the batch total`() = runTest(dispatcher) {
        val model = model(listOf(product("p1"), product("p2")))
        advanceUntilIdle()

        model.toggleProduct("p1")
        model.setCopies("p1", 2)
        model.toggleProduct("p2")
        model.setCopies("p2", 3)

        assertEquals(2, model.state.value.selectedCount)
        assertEquals(5, model.state.value.totalLabels)
        assertTrue(model.state.value.canPrint)

        // Zero removes the line instead of leaving a zero-copy selection.
        model.setCopies("p1", 0)
        assertEquals(1, model.state.value.selectedCount)
        assertEquals(3, model.state.value.totalLabels)
    }

    @Test
    fun `quantities are clamped to the per-product maximum`() = runTest(dispatcher) {
        val model = model(listOf(product("p1")))
        advanceUntilIdle()

        model.toggleProduct("p1")
        model.setCopies("p1", 1000)

        assertEquals(
            BarcodeLabelViewModel.MAX_COPIES_PER_PRODUCT,
            model.state.value.selected["p1"]
        )
    }

    @Test
    fun `search matches name sku and barcode, and category filters the list`() = runTest(dispatcher) {
        val model = model(
            listOf(
                product("p1", name = "Amul Milk", sku = "MILK-1", barcode = "200000000001"),
                product("p2", name = "Tata Salt", sku = "SALT-1", barcode = "200000000002", categoryId = "c2")
            )
        )
        advanceUntilIdle()

        model.setQuery("salt")
        assertEquals(listOf("p2"), model.state.value.filteredProducts.map { it.id })

        model.setQuery("MILK-1")
        assertEquals(listOf("p1"), model.state.value.filteredProducts.map { it.id })

        model.setQuery("200000000002")
        assertEquals(listOf("p2"), model.state.value.filteredProducts.map { it.id })

        model.setQuery("")
        model.setCategory("c1")
        assertEquals(listOf("p1"), model.state.value.filteredProducts.map { it.id })
    }

    // ---- barcode preparation ---------------------------------------------------------

    @Test
    fun `opening print assigns barcodes only to products that need one`() = runTest(dispatcher) {
        val model = model(
            listOf(
                product("p1", barcode = null),
                product("p2", barcode = "200000000009")
            )
        )
        advanceUntilIdle()

        model.toggleProduct("p1")
        model.toggleProduct("p2")
        model.openPrint()
        advanceUntilIdle()

        assertEquals(listOf(listOf("p1")), repository.ensureCalls)
        assertEquals("200000000009", model.state.value.products.first { it.id == "p2" }.barcode)
        assertNotNull(model.state.value.products.first { it.id == "p1" }.barcode)
        assertEquals(LabelMode.Print, model.state.value.mode)
        assertFalse(model.state.value.isPreparingBarcodes)
        assertNotNull(model.previewContent())
    }

    @Test
    fun `a barcode assignment failure blocks the preview instead of printing blank`() = runTest(dispatcher) {
        val model = model(listOf(product("p1", barcode = null)))
        advanceUntilIdle()
        repository.failEnsure = "Could not assign barcodes."

        model.toggleProduct("p1")
        model.openPrint()
        advanceUntilIdle()

        assertEquals("Could not assign barcodes.", model.state.value.prepareError)
        assertFalse(model.state.value.isPreparingBarcodes)
        assertEquals(null, model.previewContent())
    }

    // ---- printing --------------------------------------------------------------------

    @Test
    fun `printing without a connected printer creates no job`() = runTest(dispatcher) {
        val model = model(listOf(product("p1")))
        advanceUntilIdle()
        model.toggleProduct("p1")
        model.openPrint()
        advanceUntilIdle()

        model.startPrint()
        advanceUntilIdle()

        assertEquals(0, repository.startCalls)
        assertEquals("Connect a printer before printing.", model.state.value.message)
    }

    @Test
    fun `multiple quantities write one label per copy and complete the job`() = runTest(dispatcher) {
        val model = model(listOf(product("p1"), product("p2")))
        advanceUntilIdle()
        model.toggleProduct("p1")
        model.setCopies("p1", 2)
        model.toggleProduct("p2")
        model.setCopies("p2", 3)
        model.openPrint()
        advanceUntilIdle()
        assertTrue(manager.connect(PrinterDevice("Atpos E58", "AA:BB", bonded = true)).isSuccess)
        advanceUntilIdle()

        model.startPrint()
        advanceUntilIdle()

        assertEquals(5, printer.successfulWrites)
        assertEquals(
            Finish("job-1", "completed", 5, null),
            repository.finishes.single()
        )
        assertEquals(LabelBatchStatus.Completed, model.state.value.batch.status)
        assertEquals(5, model.state.value.batch.printedLabels)
        assertEquals(5, model.state.value.batch.totalLabels)
    }

    @Test
    fun `a failed label stops at the honest count and retry resumes the rest`() = runTest(dispatcher) {
        val model = model(listOf(product("p1")))
        advanceUntilIdle()
        model.toggleProduct("p1")
        model.setCopies("p1", 3)
        model.openPrint()
        advanceUntilIdle()
        assertTrue(manager.connect(PrinterDevice("Atpos E58", "AA:BB", bonded = true)).isSuccess)
        advanceUntilIdle()

        // First label prints. The second label's write and its one reconnect retry both fail.
        printer.failingWriteCalls += 2
        printer.failingWriteCalls += 3

        model.startPrint()
        advanceUntilIdle()

        assertEquals(1, printer.successfulWrites)
        assertEquals(Finish("job-1", "failed", 1, "The printer stopped responding."), repository.finishes.single())
        assertEquals(LabelBatchStatus.Failed, model.state.value.batch.status)
        assertEquals(1, model.state.value.batch.printedLabels)
        assertEquals(3, model.state.value.batch.totalLabels)

        printer.failingWriteCalls.clear()
        model.retryFailedBatch()
        advanceUntilIdle()

        assertEquals(3, printer.successfulWrites)
        assertEquals(2, repository.finishes.size)
        assertEquals(Finish("job-1", "completed", 3, null), repository.finishes.last())
        assertEquals(LabelBatchStatus.Completed, model.state.value.batch.status)
        assertEquals(3, model.state.value.batch.printedLabels)
    }

    @Test
    fun `a server start failure is shown and prints nothing`() = runTest(dispatcher) {
        val model = model(listOf(product("p1")))
        advanceUntilIdle()
        repository.failStart = "Could not start the print job."
        model.toggleProduct("p1")
        model.openPrint()
        advanceUntilIdle()
        assertTrue(manager.connect(PrinterDevice("Atpos E58", "AA:BB", bonded = true)).isSuccess)
        advanceUntilIdle()

        model.startPrint()
        advanceUntilIdle()

        assertEquals(0, printer.successfulWrites)
        assertEquals(LabelBatchStatus.Failed, model.state.value.batch.status)
        assertEquals("Could not start the print job.", model.state.value.batch.error)
    }

    @Test
    fun `a test label is one write and is not recorded as a sales or stock event`() = runTest(dispatcher) {
        val model = model(listOf(product("p1")))
        advanceUntilIdle()
        assertTrue(manager.connect(PrinterDevice("Atpos E58", "AA:BB", bonded = true)).isSuccess)
        advanceUntilIdle()

        model.testPrint()
        advanceUntilIdle()

        assertEquals(1, printer.successfulWrites)
        assertEquals(0, repository.startCalls)
        assertTrue(repository.finishes.isEmpty())
    }

    @Test
    fun `permission denial is surfaced on the print screen`() = runTest(dispatcher) {
        val model = model(listOf(product("p1")))
        advanceUntilIdle()

        model.onBluetoothPermissionDenied()

        assertTrue(model.state.value.permissionDenied)
        assertTrue(model.state.value.message!!.contains("Bluetooth permission"))
    }

    // ---- history ---------------------------------------------------------------------

    @Test
    fun `an interrupted job is reported as interrupted and can be reprinted`() = runTest(dispatcher) {
        val job = LabelPrintJob(
            id = "old-job",
            status = "started",
            protocol = "escpos",
            labelCount = 2,
            printedCount = 1,
            printerName = "Atpos E58",
            error = null,
            createdAt = "2026-12-14T10:00:00Z",
            finishedAt = null,
            items = listOf(
                LabelPrintJobItem(
                    productId = "p1",
                    productName = "Amul Milk",
                    variantLabel = "500 ml",
                    barcode = "200000000001",
                    unitPricePaise = 2800,
                    mrpPaise = 3000,
                    copies = 2
                )
            )
        )
        val model = model(listOf(product("p1")))
        advanceUntilIdle()
        repository.history = listOf(job)
        assertTrue(manager.connect(PrinterDevice("Atpos E58", "AA:BB", bonded = true)).isSuccess)
        advanceUntilIdle()

        model.openHistory()
        advanceUntilIdle()
        assertTrue(model.state.value.history.single().isInterrupted)

        model.reprintJob(job)
        advanceUntilIdle()

        assertEquals(1, repository.startCalls)
        assertEquals(2, printer.successfulWrites)
        assertEquals(Finish("job-1", "completed", 2, null), repository.finishes.single())
    }
}

// ---------------------------------------------------------------------------------
// Fakes
// ---------------------------------------------------------------------------------

private class FakeLabelRepository(products: List<Product>) : LabelPrintRepository {
    var products: List<Product> = products
    var categories: List<Category> = emptyList()
    var history: List<LabelPrintJob> = emptyList()
    var failEnsure: String? = null
    var failStart: String? = null
    var failFinish: String? = null
    var startCalls = 0
    var ensureCalls = mutableListOf<List<String>>()
    val finishes = mutableListOf<Finish>()
    private var nextBarcode = 1
    private var nextJob = 1

    override suspend fun loadCatalogue(): LabelResult<List<Product>> = LabelResult.Success(products)

    override suspend fun loadCategories(): LabelResult<List<Category>> = LabelResult.Success(categories)

    override suspend fun ensureBarcodes(productIds: List<String>): LabelResult<Map<String, String>> {
        ensureCalls += listOf(productIds)
        failEnsure?.let { return LabelResult.Failure(it) }
        val assigned = productIds.associateWith { id ->
            products.firstOrNull { it.id == id }?.barcode
                ?: "20000000${(nextBarcode++).toString().padStart(4, '0')}"
        }
        products = products.map { product ->
            assigned[product.id]?.let { product.copy(barcode = it) } ?: product
        }
        return LabelResult.Success(assigned)
    }

    override suspend fun startJob(
        items: List<LabelPrintItemRequest>,
        printerName: String?,
        printerAddress: String?,
        protocol: String
    ): LabelResult<String> {
        startCalls += 1
        failStart?.let { return LabelResult.Failure(it) }
        return LabelResult.Success("job-${nextJob++}")
    }

    override suspend fun finishJob(
        jobId: String,
        status: String,
        printedCount: Int,
        error: String?
    ): LabelResult<Unit> {
        finishes += Finish(jobId, status, printedCount, error)
        failFinish?.let { return LabelResult.Failure(it) }
        return LabelResult.Success(Unit)
    }

    override suspend fun loadHistory(): LabelResult<List<LabelPrintJob>> =
        LabelResult.Success(history)
}

data class Finish(
    val jobId: String,
    val status: String,
    val printedCount: Int,
    val error: String?
)

private class FakePrinter : LabelPrinter {
    override var isConnected: Boolean = false
        private set
    var successfulWrites = 0
    var writeCalls = 0
    val failingWriteCalls = mutableSetOf<Int>()

    override fun connect(device: PrinterDevice) {
        isConnected = true
    }

    override fun disconnect() {
        isConnected = false
    }

    override fun write(commands: ByteArray) {
        if (!isConnected) throw PrinterException("Printer is not connected.")
        writeCalls += 1
        if (writeCalls in failingWriteCalls) {
            isConnected = false
            throw PrinterException("The printer stopped responding.")
        }
        successfulWrites += 1
    }
}

private class FakeSettingsStore(initial: PrinterSettings) : PrinterSettingsRepository {
    val flow = MutableStateFlow(initial)
    override val settings: Flow<PrinterSettings> = flow

    override suspend fun save(settings: PrinterSettings) {
        flow.value = settings
    }

    override suspend fun update(transform: (PrinterSettings) -> PrinterSettings) {
        flow.value = transform(flow.value)
    }
}

private class FakeRasterizer : LabelRasterizer {
    override fun render(content: LabelContent, spec: LabelSpec): MonoBitmap =
        MonoBitmap(384, 200)
}

private class FakeScanner : PrinterScanner {
    override fun bondedDevices(): List<PrinterDevice> = emptyList()
    override fun discover(): Flow<List<PrinterDevice>> = flowOf(emptyList())
    override fun pair(device: PrinterDevice): Boolean = true
}
