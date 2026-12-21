package com.balaji.provision.data.repository

import com.balaji.provision.data.auth.AuthRepository
import com.balaji.provision.data.network.EnsureProductBarcodesRequest
import com.balaji.provision.data.network.FinishLabelPrintJobRequest
import com.balaji.provision.data.network.LabelPrintItemRequest
import com.balaji.provision.data.network.LabelPrintJobItemResponse
import com.balaji.provision.data.network.LabelPrintJobResponse
import com.balaji.provision.data.network.ProductBarcodeResponse
import com.balaji.provision.data.network.ProductResponse
import com.balaji.provision.data.network.StartLabelPrintJobRequest
import com.balaji.provision.data.network.SupabaseApi
import kotlinx.coroutines.test.runTest
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.ResponseBody.Companion.toResponseBody
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.mockito.kotlin.any
import org.mockito.kotlin.argumentCaptor
import org.mockito.kotlin.eq
import org.mockito.kotlin.mock
import org.mockito.kotlin.never
import org.mockito.kotlin.times
import org.mockito.kotlin.verify
import org.mockito.kotlin.verifyNoInteractions
import org.mockito.kotlin.whenever
import retrofit2.Response

/**
 * The label repository is the only bridge to Supabase. These tests pin the RPC payloads,
 * the unmigrated-database fallback, and the honest error messages; they never hit a
 * network or a real project.
 */
class LabelPrintRepositoryTest {

    private val api: SupabaseApi = mock()
    private val auth: AuthRepository = mock()
    private val repository = LabelPrintRepositoryImpl(api, auth)

    private suspend fun signIn() {
        whenever(auth.authorizedToken()).thenReturn("access")
    }

    private fun product(id: String = "p1", barcode: String? = null) = ProductResponse(
        id = id,
        sku = "SKU-$id",
        name = "Amul Milk",
        barcode = barcode,
        quantity_type = "PACKED",
        price_paise = 1200,
        mrp_paise = 1500,
        price_basis_qty = 1,
        unit_label = "pack",
        step_qty = 1,
        min_qty = 1,
        stock_qty = 10,
        low_stock_threshold = 2,
        active = true,
        available = true
    )

    // ---- barcode persistence ---------------------------------------------------------

    @Test
    fun `assigning barcodes sends every selected id and maps the result`() = runTest {
        signIn()
        whenever(api.ensureProductBarcodes(any(), any(), any(), any())).thenReturn(
            Response.success(
                listOf(
                    ProductBarcodeResponse("p1", "200000000001"),
                    ProductBarcodeResponse("p2", "200000000002")
                )
            )
        )

        val result = repository.ensureBarcodes(listOf("p1", "p2"))

        assertTrue(result is LabelResult.Success)
        assertEquals(
            mapOf("p1" to "200000000001", "p2" to "200000000002"),
            (result as LabelResult.Success).value
        )
        val captor = argumentCaptor<EnsureProductBarcodesRequest>()
        verify(api).ensureProductBarcodes(any(), eq("Bearer access"), any(), captor.capture())
        assertEquals(listOf("p1", "p2"), captor.firstValue.p_product_ids)
    }

    @Test
    fun `an empty selection never calls the server`() = runTest {
        signIn()

        val result = repository.ensureBarcodes(emptyList())

        assertTrue(result is LabelResult.Success)
        assertTrue((result as LabelResult.Success).value.isEmpty())
        verify(api, never()).ensureProductBarcodes(any(), any(), any(), any())
    }

    @Test
    fun `a barcode assignment failure does not invent values`() = runTest {
        signIn()
        whenever(api.ensureProductBarcodes(any(), any(), any(), any())).thenReturn(
            Response.error(400, "{}".toResponseBody("application/json".toMediaType()))
        )

        val result = repository.ensureBarcodes(listOf("p1"))

        assertTrue(result is LabelResult.Failure)
    }

    // ---- print job lifecycle ---------------------------------------------------------

    @Test
    fun `starting a job sends quantities, printer and protocol`() = runTest {
        signIn()
        whenever(api.startLabelPrintJob(any(), any(), any(), any()))
            .thenReturn(Response.success("\"job-1\""))

        val result = repository.startJob(
            items = listOf(LabelPrintItemRequest("p1", 2), LabelPrintItemRequest("p2", 3)),
            printerName = "Atpos E58",
            printerAddress = "AA:BB",
            protocol = "tspl"
        )

        assertTrue(result is LabelResult.Success)
        assertEquals("job-1", (result as LabelResult.Success).value)

        val captor = argumentCaptor<StartLabelPrintJobRequest>()
        verify(api).startLabelPrintJob(any(), eq("Bearer access"), any(), captor.capture())
        val request = captor.firstValue
        assertEquals("tspl", request.p_protocol)
        assertEquals("Atpos E58", request.p_printer_name)
        assertEquals("AA:BB", request.p_printer_address)
        assertEquals(listOf("p1", "p2"), request.p_items.map { it.product_id })
        assertEquals(listOf(2, 3), request.p_items.map { it.copies })
    }

    @Test
    fun `finishing a job records the honest printed count`() = runTest {
        signIn()
        whenever(api.finishLabelPrintJob(any(), any(), any(), any()))
            .thenReturn(Response.success(Unit))

        val result = repository.finishJob("job-1", "failed", 2, "Paper out")

        assertTrue(result is LabelResult.Success)
        val captor = argumentCaptor<FinishLabelPrintJobRequest>()
        verify(api).finishLabelPrintJob(any(), eq("Bearer access"), any(), captor.capture())
        assertEquals("job-1", captor.firstValue.p_job_id)
        assertEquals("failed", captor.firstValue.p_status)
        assertEquals(2, captor.firstValue.p_printed_count)
        assertEquals("Paper out", captor.firstValue.p_error)
    }

    @Test
    fun `an incomplete print is not silently accepted`() = runTest {
        signIn()
        whenever(api.finishLabelPrintJob(any(), any(), any(), any())).thenReturn(
            Response.error(
                400,
                """{"message":"INCOMPLETE_PRINT"}""".toResponseBody("application/json".toMediaType())
            )
        )

        val result = repository.finishJob("job-1", "completed", 2, null)

        assertTrue(result is LabelResult.Failure)
        assertEquals(
            "The print run did not finish, so it was not marked complete.",
            (result as LabelResult.Failure).message
        )
    }

    @Test
    fun `a missing barcode gets a friendly, actionable error`() = runTest {
        signIn()
        whenever(api.startLabelPrintJob(any(), any(), any(), any())).thenReturn(
            Response.error(
                400,
                """{"message":"BARCODE_MISSING"}""".toResponseBody("application/json".toMediaType())
            )
        )

        val result = repository.startJob(emptyList(), null, null, "escpos")

        assertEquals(
            "A selected product has no barcode yet. Refresh and try again.",
            (result as LabelResult.Failure).message
        )
    }

    // ---- history ---------------------------------------------------------------------

    @Test
    fun `history maps status, counts and items in sort order`() = runTest {
        signIn()
        whenever(api.getLabelPrintJobs(any(), any(), any(), any(), any())).thenReturn(
            Response.success(
                listOf(
                    LabelPrintJobResponse(
                        id = "job-1",
                        status = "started",
                        protocol = "escpos",
                        label_count = 5,
                        printed_count = 2,
                        printer_name = "Atpos E58",
                        created_at = "2026-12-14T10:00:00Z",
                        label_print_job_items = listOf(
                            LabelPrintJobItemResponse(
                                product_id = "p2",
                                product_name = "Sugar",
                                barcode = "200000000002",
                                unit_price_paise = 5000,
                                copies = 2,
                                sort_order = 1
                            ),
                            LabelPrintJobItemResponse(
                                product_id = "p1",
                                product_name = "Milk",
                                barcode = "200000000001",
                                unit_price_paise = 2800,
                                copies = 3,
                                sort_order = 0
                            )
                        )
                    )
                )
            )
        )

        val result = repository.loadHistory()

        assertTrue(result is LabelResult.Success)
        val job = (result as LabelResult.Success).value.single()
        assertEquals("started", job.status)
        assertTrue(job.isInterrupted)
        assertEquals(5, job.labelCount)
        assertEquals(2, job.printedCount)
        assertEquals(listOf("Milk", "Sugar"), job.items.map { it.productName })
        assertEquals(3, job.items.first().copies)
    }

    // ---- catalogue + fallback --------------------------------------------------------

    @Test
    fun `catalogue includes the barcode column on a migrated database`() = runTest {
        signIn()
        whenever(api.getProducts(any(), any(), any(), any(), any()))
            .thenReturn(Response.success(listOf(product(barcode = "200000000001"))))

        val result = repository.loadCatalogue()

        assertTrue(result is LabelResult.Success)
        assertEquals("200000000001", (result as LabelResult.Success).value.single().barcode)
    }

    @Test
    fun `an unmigrated database falls back to a select without barcode`() = runTest {
        signIn()
        whenever(api.getProducts(any(), any(), any(), any(), any()))
            .thenReturn(
                Response.error(400, "{}".toResponseBody("application/json".toMediaType())),
                Response.success(listOf(product(barcode = null)))
            )

        val result = repository.loadCatalogue()

        assertTrue(result is LabelResult.Success)
        assertNull((result as LabelResult.Success).value.single().barcode)
        verify(api, times(2)).getProducts(any(), any(), any(), any(), any())
    }

    @Test
    fun `a database that cannot answer at all keeps the real error`() = runTest {
        signIn()
        whenever(api.getProducts(any(), any(), any(), any(), any()))
            .thenReturn(Response.error(500, "".toResponseBody("application/json".toMediaType())))

        val result = repository.loadCatalogue()

        assertEquals(
            "Could not load the product catalogue.",
            (result as LabelResult.Failure).message
        )
    }

    @Test
    fun `an expired session asks for a fresh sign in`() = runTest {
        whenever(auth.authorizedToken()).thenReturn(null)

        val result = repository.loadHistory()

        assertEquals("Your session expired. Sign in again.", (result as LabelResult.Failure).message)
        verifyNoInteractions(api)
    }

    @Test
    fun `a network exception becomes a retryable message`() = runTest {
        signIn()
        whenever(api.getLabelPrintJobs(any(), any(), any(), any(), any()))
            .thenThrow(RuntimeException("offline"))

        val result = repository.loadHistory()

        assertEquals(
            "Could not reach the store. Check your connection and try again.",
            (result as LabelResult.Failure).message
        )
    }
}
