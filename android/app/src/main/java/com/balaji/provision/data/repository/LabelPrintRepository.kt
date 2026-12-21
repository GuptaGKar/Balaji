package com.balaji.provision.data.repository

import com.balaji.provision.BuildConfig
import com.balaji.provision.data.auth.AuthRepository
import com.balaji.provision.data.network.EnsureProductBarcodesRequest
import com.balaji.provision.data.network.FinishLabelPrintJobRequest
import com.balaji.provision.data.network.LabelPrintItemRequest
import com.balaji.provision.data.network.LabelPrintJobResponse
import com.balaji.provision.data.network.StartLabelPrintJobRequest
import com.balaji.provision.data.network.SupabaseApi
import com.balaji.provision.data.network.toDomain
import com.balaji.provision.domain.model.Category
import com.balaji.provision.domain.model.LabelPrintJob
import com.balaji.provision.domain.model.LabelPrintJobItem
import com.balaji.provision.domain.model.Product
import dagger.Module
import dagger.Provides
import dagger.hilt.InstallIn
import dagger.hilt.components.SingletonComponent
import kotlinx.coroutines.CancellationException
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import retrofit2.Response
import javax.inject.Inject
import javax.inject.Singleton

sealed interface LabelResult<out T> {
    data class Success<T>(val value: T) : LabelResult<T>
    data class Failure(val message: String) : LabelResult<Nothing>
}

interface LabelPrintRepository {
    suspend fun loadCatalogue(): LabelResult<List<Product>>
    suspend fun loadCategories(): LabelResult<List<Category>>
    suspend fun ensureBarcodes(productIds: List<String>): LabelResult<Map<String, String>>
    suspend fun startJob(
        items: List<LabelPrintItemRequest>,
        printerName: String?,
        printerAddress: String?,
        protocol: String
    ): LabelResult<String>

    suspend fun finishJob(
        jobId: String,
        status: String,
        printedCount: Int,
        error: String?
    ): LabelResult<Unit>

    suspend fun loadHistory(): LabelResult<List<LabelPrintJob>>
}

@Module
@InstallIn(SingletonComponent::class)
object LabelPrintModule {
    @Provides
    @Singleton
    fun provideLabelPrintRepository(
        api: SupabaseApi,
        authRepository: AuthRepository
    ): LabelPrintRepository = LabelPrintRepositoryImpl(api, authRepository)
}

@Singleton
class LabelPrintRepositoryImpl @Inject constructor(
    private val api: SupabaseApi,
    private val authRepository: AuthRepository
) : LabelPrintRepository {

    private val json = Json { ignoreUnknownKeys = true }

    override suspend fun loadCatalogue(): LabelResult<List<Product>> = call { token ->
        val withBarcode = api.getProducts(
            apiKey = BuildConfig.SUPABASE_ANON_KEY,
            auth = "Bearer $token",
            select = CATALOGUE_SELECT,
            order = "name.asc",
            limit = 500
        )
        val response = if (withBarcode.isSuccessful) {
            withBarcode
        } else if (withBarcode.code() == 400) {
            // Database without migration 20261214000001: keep the screen usable and
            // report every product as "barcode not assigned yet".
            api.getProducts(
                apiKey = BuildConfig.SUPABASE_ANON_KEY,
                auth = "Bearer $token",
                select = CATALOGUE_SELECT_WITHOUT_BARCODE,
                order = "name.asc",
                limit = 500
            )
        } else {
            withBarcode
        }
        if (!response.isSuccessful) {
            return@call response.failure("Could not load the product catalogue.")
        }
        val body = response.body() ?: return@call LabelResult.Failure("Could not load the product catalogue.")
        LabelResult.Success(body.map { it.toDomain() })
    }

    override suspend fun loadCategories(): LabelResult<List<Category>> = call { token ->
        val response = api.getCategories(
            apiKey = BuildConfig.SUPABASE_ANON_KEY,
            auth = "Bearer $token"
        )
        if (!response.isSuccessful) {
            return@call response.failure("Could not load categories.")
        }
        val body = response.body() ?: return@call LabelResult.Failure("Could not load categories.")
        LabelResult.Success(body.map { it.toDomain() })
    }

    override suspend fun ensureBarcodes(productIds: List<String>): LabelResult<Map<String, String>> =
        call { token ->
            if (productIds.isEmpty()) return@call LabelResult.Success(emptyMap())
            val response = api.ensureProductBarcodes(
                apiKey = BuildConfig.SUPABASE_ANON_KEY,
                auth = "Bearer $token",
                body = EnsureProductBarcodesRequest(p_product_ids = productIds)
            )
            if (!response.isSuccessful) {
                return@call response.failure("Could not assign barcodes. Check the server update.")
            }
            val rows = response.body()
                ?: return@call LabelResult.Failure("Could not assign barcodes.")
            LabelResult.Success(rows.associate { it.product_id to it.barcode })
        }

    override suspend fun startJob(
        items: List<LabelPrintItemRequest>,
        printerName: String?,
        printerAddress: String?,
        protocol: String
    ): LabelResult<String> = call { token ->
        val response = api.startLabelPrintJob(
            apiKey = BuildConfig.SUPABASE_ANON_KEY,
            auth = "Bearer $token",
            body = StartLabelPrintJobRequest(
                p_items = items,
                p_printer_name = printerName,
                p_printer_address = printerAddress,
                p_protocol = protocol
            )
        )
        if (!response.isSuccessful) {
            return@call response.failure("Could not start the print job.")
        }
        val jobId = response.body()?.trim()?.trim('"').orEmpty()
        if (jobId.isBlank()) {
            return@call LabelResult.Failure("The server did not return a print job id.")
        }
        LabelResult.Success(jobId)
    }

    override suspend fun finishJob(
        jobId: String,
        status: String,
        printedCount: Int,
        error: String?
    ): LabelResult<Unit> = call { token ->
        val response = api.finishLabelPrintJob(
            apiKey = BuildConfig.SUPABASE_ANON_KEY,
            auth = "Bearer $token",
            body = FinishLabelPrintJobRequest(
                p_job_id = jobId,
                p_status = status,
                p_printed_count = printedCount,
                p_error = error?.take(500)
            )
        )
        if (!response.isSuccessful) {
            return@call response.failure("The print result could not be saved.")
        }
        LabelResult.Success(Unit)
    }

    override suspend fun loadHistory(): LabelResult<List<LabelPrintJob>> = call { token ->
        val response = api.getLabelPrintJobs(
            apiKey = BuildConfig.SUPABASE_ANON_KEY,
            auth = "Bearer $token"
        )
        if (!response.isSuccessful) {
            return@call response.failure("Could not load print history.")
        }
        val body = response.body() ?: return@call LabelResult.Failure("Could not load print history.")
        LabelResult.Success(body.map { it.toDomain() })
    }

    private suspend fun <T> call(block: suspend (String) -> LabelResult<T>): LabelResult<T> {
        val token = authRepository.authorizedToken()
            ?: return LabelResult.Failure("Your session expired. Sign in again.")
        return try {
            block(token)
        } catch (e: CancellationException) {
            throw e
        } catch (_: Exception) {
            LabelResult.Failure("Could not reach the store. Check your connection and try again.")
        }
    }

    private fun Response<*>.failure(fallback: String): LabelResult.Failure =
        LabelResult.Failure(friendlyError(errorBody()?.string().orEmpty(), fallback))

    private fun friendlyError(raw: String, fallback: String): String {
        val parsed = runCatching { json.decodeFromString<LabelApiError>(raw) }.getOrNull()
        val message = parsed?.message ?: parsed?.msg ?: parsed?.error ?: parsed?.details
        val text = message ?: raw
        val known = when {
            "NOT_AUTHORIZED" in text -> "Your account does not have permission to print labels."
            "PRODUCT_NOT_FOUND" in text -> "A selected product no longer exists. Refresh the catalogue."
            "BARCODE_MISSING" in text -> "A selected product has no barcode yet. Refresh and try again."
            "INVALID_COPIES" in text -> "Label quantity must be between 1 and 200."
            "TOO_MANY_LABELS" in text -> "A single batch is limited to 500 labels."
            "INCOMPLETE_PRINT" in text -> "The print run did not finish, so it was not marked complete."
            "JOB_ALREADY_COMPLETED" in text -> "This print job is already complete."
            "NOT_JOB_OWNER" in text -> "Only the staff member who started this job can finish it."
            "UNKNOWN_PROTOCOL" in text -> "The selected printer protocol is not supported by this server."
            "42703" in text || "PGRST204" in text || "does not exist" in text ->
                "Barcode labels need the latest server update. Ask the manager to apply it."
            else -> null
        }
        return known ?: parsed?.message ?: fallback
    }

    @Serializable
    private data class LabelApiError(
        val error: String? = null,
        val message: String? = null,
        val msg: String? = null,
        val details: String? = null
    )

    private companion object {
        const val CATALOGUE_COLUMNS =
            "id,sku,name,description,category_id,image_path,quantity_type,price_paise,mrp_paise," +
                "price_basis_qty,unit_label,pack_size_label,step_qty,min_qty,max_qty,stock_qty," +
                "low_stock_threshold,active,available,variant_group_id,variant_label"
        const val CATALOGUE_SELECT = "$CATALOGUE_COLUMNS,barcode"
        const val CATALOGUE_SELECT_WITHOUT_BARCODE = CATALOGUE_COLUMNS
    }
}

private fun LabelPrintJobResponse.toDomain(): LabelPrintJob = LabelPrintJob(
    id = id,
    status = status,
    protocol = protocol,
    labelCount = label_count,
    printedCount = printed_count,
    printerName = printer_name,
    error = error,
    createdAt = created_at,
    finishedAt = finished_at,
    items = label_print_job_items
        .sortedBy { it.sort_order }
        .map { it.toDomain() }
)

private fun com.balaji.provision.data.network.LabelPrintJobItemResponse.toDomain(): LabelPrintJobItem =
    LabelPrintJobItem(
        productId = product_id,
        productName = product_name,
        variantLabel = variant_label,
        barcode = barcode,
        unitPricePaise = unit_price_paise,
        mrpPaise = mrp_paise,
        copies = copies
    )
