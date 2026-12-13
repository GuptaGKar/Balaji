package com.balaji.provision.data.repository

import com.balaji.provision.BuildConfig
import com.balaji.provision.data.network.SupabaseApi
import com.balaji.provision.data.network.toDomain
import com.balaji.provision.domain.model.Product
import dagger.Module
import dagger.Provides
import dagger.hilt.InstallIn
import dagger.hilt.components.SingletonComponent
import javax.inject.Inject
import javax.inject.Singleton

/**
 * Read-only catalogue access for a surface that only *displays* products and hands the chosen
 * one to the basket.
 *
 * The app already has a catalogue path (ProductViewModel -> SupabaseApi), and it is deliberately
 * not duplicated here as a second source of truth: this seam reuses the live cache the rest of
 * the app has already filled, and only reaches for the network when that cache is cold. It can
 * read and nothing else - no writes, no pricing, no stock changes.
 */
interface CatalogueSource {
    suspend fun load(): CatalogueResult
}

sealed interface CatalogueResult {
    data class Loaded(val products: List<Product>) : CatalogueResult
    data class Failed(val message: String) : CatalogueResult
}

@Module
@InstallIn(SingletonComponent::class)
object CatalogueSourceModule {
    @Provides
    @Singleton
    fun provideCatalogueSource(
        api: SupabaseApi,
        catalogRepository: CatalogRepository
    ): CatalogueSource = SupabaseCatalogueSource(api, catalogRepository)
}

@Singleton
class SupabaseCatalogueSource @Inject constructor(
    private val api: SupabaseApi,
    private val catalogRepository: CatalogRepository
) : CatalogueSource {

    override suspend fun load(): CatalogueResult {
        // The ordinary path costs no request at all: Home (and every listing screen) fills this
        // cache on launch through ProductViewModel, and it is the same data this feature needs.
        catalogRepository.liveProducts.takeIf { it.isNotEmpty() }?.let {
            return CatalogueResult.Loaded(it)
        }

        val anonKey = BuildConfig.SUPABASE_ANON_KEY
        return try {
            val response = fetchTiered(anonKey)
            val products = response.body()
            if (response.isSuccessful && products != null) {
                val mapped = products.filter { it.active && it.available }.map { it.toDomain() }
                // Only seed the shared cache when it is empty, so this narrower read can never
                // overwrite a richer one that another screen is already using.
                if (mapped.isNotEmpty() && catalogRepository.liveProducts.isEmpty()) {
                    catalogRepository.liveProducts = mapped
                }
                CatalogueResult.Loaded(mapped)
            } else {
                CatalogueResult.Failed(LOAD_FAILED)
            }
        } catch (e: Exception) {
            CatalogueResult.Failed(LOAD_FAILED)
        }
    }

    /**
     * Same contract as the catalogue tab: try the newest column set first and drop only what the
     * server actually refused, so a store whose migrations are behind still shows its products
     * instead of an empty deck. A relation that does not exist is rejected with 400, which is the
     * signal to fall through to the next tier.
     */
    private suspend fun fetchTiered(anonKey: String) = run {
        val withGallery = api.getProducts(
            apiKey = anonKey,
            auth = "Bearer $anonKey",
            select = SELECT_WITH_GALLERY,
            limit = LIMIT
        )
        if (withGallery.isSuccessful || withGallery.code() != 400) return@run withGallery

        val withMembership = api.getProducts(
            apiKey = anonKey,
            auth = "Bearer $anonKey",
            select = SELECT_WITH_MEMBERSHIP,
            limit = LIMIT
        )
        if (withMembership.isSuccessful || withMembership.code() != 400) return@run withMembership

        val withVariants = api.getProducts(apiKey = anonKey, auth = "Bearer $anonKey", limit = LIMIT)
        if (withVariants.isSuccessful || withVariants.code() != 400) return@run withVariants

        api.getProducts(
            apiKey = anonKey,
            auth = "Bearer $anonKey",
            select = SELECT_LEGACY,
            limit = LIMIT
        )
    }

    private companion object {
        const val LOAD_FAILED = "Could not load products. Check your connection and try again."

        /** Same ceiling the catalogue tab uses; see the note on ProductViewModel.CATALOGUE_LIMIT. */
        const val LIMIT = 1000

        /** Column list used before the product-gallery and category-membership migrations. */
        const val SELECT_LEGACY =
            "id,sku,name,description,category_id,image_path,quantity_type,price_paise,mrp_paise," +
                "price_basis_qty,unit_label,pack_size_label,step_qty,min_qty,max_qty," +
                "stock_qty,low_stock_threshold,active,available"

        const val SELECT_WITH_MEMBERSHIP =
            "id,sku,name,description,category_id,image_path,quantity_type,price_paise,mrp_paise," +
                "price_basis_qty,unit_label,pack_size_label,step_qty,min_qty,max_qty,stock_qty," +
                "low_stock_threshold,active,available,variant_group_id,variant_label," +
                "product_categories(category_id)"

        const val SELECT_WITH_GALLERY =
            "id,sku,name,description,category_id,image_path,quantity_type,price_paise,mrp_paise," +
                "price_basis_qty,unit_label,pack_size_label,step_qty,min_qty,max_qty,stock_qty," +
                "low_stock_threshold,active,available,variant_group_id,variant_label," +
                "product_categories(category_id),product_images(image_path,sort_order)"
    }
}
